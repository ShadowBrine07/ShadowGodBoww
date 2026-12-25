package com.shadowbrine.shadowgodbow;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Main extends JavaPlugin implements Listener, TabCompleter {

    public static final String TYPE_GOD = "god";
    public static final String TYPE_BOMBER = "bomber";
    public static final String TYPE_SHADOW = "shadow";
    public static final String TYPE_COSMIC = "cosmic";
    public static final String TYPE_ULTIMATE = "ultimate";

    public static final String ULTIMATE_MODE_AUTO_BOW = "AUTO_BOW";
    public static final String ULTIMATE_MODE_SUPER_BOOM = "SUPER_BOOM";

    public static final String COSMIC_MODE_DOMAIN = "DOMAIN";
    public static final String COSMIC_MODE_UNIVERSAL = "UNIVERSAL";

    private static final int DOMAIN_RADIUS = 25;

    private static final class DomainSphere {
        final UUID ownerId;
        final World world;
        final Location center;
        final Set<Long> shell = new HashSet<>();
        final long expiresAt;

        DomainSphere(UUID o, World w, Location c, long e) {
            ownerId = o;
            world = w;
            center = c;
            expiresAt = e;
        }
    }

    private NamespacedKey bowTypeKey;
    private NamespacedKey ultimateModeKey;
    private NamespacedKey cosmicModeKey;
    private NamespacedKey autoBowArrowKey;
    private NamespacedKey godBookKey;

    private SlaveListener slaveListener;
    private AutoBowListener autoBowListener;
    private final List<DomainSphere> domains = new ArrayList<>();

    @Override
    public void onEnable() {
        this.bowTypeKey = new NamespacedKey(this, "bow_type");
        this.ultimateModeKey = new NamespacedKey(this, "ultimate_mode");
        this.cosmicModeKey = new NamespacedKey(this, "cosmic_mode");
        this.autoBowArrowKey = new NamespacedKey(this, "auto_bow_arrow");
        this.godBookKey = new NamespacedKey(this, "god_book_oneshot");

        registerRecipes();

        if (getCommand("godbow") != null) {
            getCommand("godbow").setExecutor(this);
            getCommand("godbow").setTabCompleter(this);
        }

        this.slaveListener = new SlaveListener(this);
        this.autoBowListener = new AutoBowListener(this);

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(this.slaveListener, this);
        Bukkit.getPluginManager().registerEvents(this.autoBowListener, this);
    }

    @Override
    public void onDisable() {
        if (this.autoBowListener != null) {
            this.autoBowListener.cleanup();
        }
        if (this.slaveListener != null) {
            this.slaveListener.cleanupDomains();
        }
    }

    private static long pack(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
    }

    public void spawnCosmicDomain(Player owner, Location center) {
        World w = center.getWorld();
        if (w == null) return;
        DomainSphere d = new DomainSphere(owner.getUniqueId(), w, center.clone(), System.currentTimeMillis() + 18_000L);
        int cx = center.getBlockX(), cy = center.getBlockY(), cz = center.getBlockZ();
        int rOut = DOMAIN_RADIUS * DOMAIN_RADIUS, rIn = (DOMAIN_RADIUS - 1) * (DOMAIN_RADIUS - 1);
        for (int dx = -DOMAIN_RADIUS; dx <= DOMAIN_RADIUS; dx++) {
            for (int dy = -DOMAIN_RADIUS; dy <= DOMAIN_RADIUS; dy++) {
                for (int dz = -DOMAIN_RADIUS; dz <= DOMAIN_RADIUS; dz++) {
                    int dist = dx * dx + dy * dy + dz * dz;
                    if (dist <= rOut && dist >= rIn) {
                        Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
                        if (b.getType() == Material.AIR) {
                            b.setType(Material.BLACK_CONCRETE, false);
                            d.shell.add(pack(b.getX(), b.getY(), b.getZ()));
                        }
                    }
                }
            }
        }
        domains.add(d);
        spawnBlackSphereParticles(w, center, 4.0);
        ghostPass(owner, d);
        owner.sendActionBar(ChatColor.AQUA + "COSMIC 50x50 DOMAIN EXPANDED!");
    }

    public void spawnBlackSphereParticles(World w, Location c, double rMax) {
        Particle.DustOptions black = new Particle.DustOptions(Color.fromRGB(10, 10, 10), 2.4f);
        for (double phi = 0; phi <= Math.PI; phi += Math.PI / 10) {
            double y = rMax * Math.cos(phi), r = rMax * Math.sin(phi);
            for (double th = 0; th < Math.PI * 2; th += Math.PI / 10) {
                Location p = c.clone().add(r * Math.cos(th), y + 1.0, r * Math.sin(th));
                w.spawnParticle(Particle.DUST, p, 1, 0, 0, 0, 0, black);
                w.spawnParticle(Particle.SMOKE, p, 1, 0, 0, 0, 0);
            }
        }
    }

    public void tickDomains() {
        long now = System.currentTimeMillis();
        Iterator<DomainSphere> it = domains.iterator();
        while (it.hasNext()) {
            DomainSphere d = it.next();
            if (now >= d.expiresAt) {
                removeSphere(d);
                it.remove();
                continue;
            }
            Player owner = Bukkit.getPlayer(d.ownerId);
            if (owner != null && owner.isOnline()) {
                ghostPass(owner, d);
                for (Entity e : d.world.getNearbyEntities(d.center, DOMAIN_RADIUS, DOMAIN_RADIUS, DOMAIN_RADIUS)) {
                    if (e instanceof LivingEntity le && !le.getUniqueId().equals(owner.getUniqueId())) {
                        le.damage(45.0, owner);
                        le.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 140, 3));
                    }
                }
            }
        }
    }

    private void ghostPass(Player owner, DomainSphere d) {
        if (!owner.getWorld().equals(d.world)) return;
        Location p = owner.getLocation();
        int px = p.getBlockX(), py = p.getBlockY(), pz = p.getBlockZ();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (d.shell.contains(pack(px + dx, py + dy, pz + dz))) {
                        owner.sendBlockChange(d.world.getBlockAt(px + dx, py + dy, pz + dz).getLocation(),
                                Material.AIR.createBlockData());
                    }
                }
            }
        }
    }

    private void removeSphere(DomainSphere d) {
        int cx = d.center.getBlockX(), cy = d.center.getBlockY(), cz = d.center.getBlockZ();
        for (int dx = -DOMAIN_RADIUS; dx <= DOMAIN_RADIUS; dx++) {
            for (int dy = -DOMAIN_RADIUS; dy <= DOMAIN_RADIUS; dy++) {
                for (int dz = -DOMAIN_RADIUS; dz <= DOMAIN_RADIUS; dz++) {
                    if (d.shell.contains(pack(cx + dx, cy + dy, cz + dz))) {
                        Block b = d.world.getBlockAt(cx + dx, cy + dy, cz + dz);
                        if (b.getType() == Material.BLACK_CONCRETE) b.setType(Material.AIR, false);
                    }
                }
            }
        }
    }

    public void cleanupDomains() {
        for (DomainSphere d : domains) removeSphere(d);
        domains.clear();
    }

    public NamespacedKey getAutoBowArrowKey() {
        return autoBowArrowKey;
    }

    public String getBowType(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(bowTypeKey, PersistentDataType.STRING);
    }

    public boolean isUltimateBow(ItemStack item) {
        return TYPE_ULTIMATE.equals(getBowType(item));
    }

    public boolean isCosmicBow(ItemStack item) {
        return TYPE_COSMIC.equals(getBowType(item));
    }

    public String getUltimateMode(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return ULTIMATE_MODE_AUTO_BOW;
        String v = item.getItemMeta().getPersistentDataContainer().get(ultimateModeKey, PersistentDataType.STRING);
        return v != null ? v : ULTIMATE_MODE_AUTO_BOW;
    }

    public void setUltimateMode(ItemStack item, String mode) {
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ultimateModeKey, PersistentDataType.STRING, mode);
        item.setItemMeta(meta);
    }

    public String getCosmicMode(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return COSMIC_MODE_DOMAIN;
        String v = item.getItemMeta().getPersistentDataContainer().get(cosmicModeKey, PersistentDataType.STRING);
        return v != null ? v : COSMIC_MODE_DOMAIN;
    }

    public void setCosmicMode(ItemStack item, String mode) {
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(cosmicModeKey, PersistentDataType.STRING, mode);
        item.setItemMeta(meta);
    }

    public boolean isGodBook(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        Byte b = item.getItemMeta().getPersistentDataContainer().get(godBookKey, PersistentDataType.BYTE);
        return b != null && b == 1;
    }

    public ItemStack createBow(String type) {
        String norm = type.toLowerCase(Locale.ROOT);
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();
        if (meta == null) return bow;

        switch (norm) {
            case TYPE_BOMBER -> meta.setDisplayName(ChatColor.RED + "" + ChatColor.BOLD + "Bomber Bow");
            case TYPE_SHADOW -> meta.setDisplayName(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "Shadow Bow");
            case TYPE_COSMIC -> meta.setDisplayName(ChatColor.DARK_GRAY + "" + ChatColor.BOLD + "Cosmic Bow");
            case TYPE_ULTIMATE -> meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Ultimate God Bow");
            default -> {
                norm = TYPE_GOD;
                meta.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "God Bow");
            }
        }

        meta.setLore(buildBowLore(norm));
        meta.addEnchant(Enchantment.POWER, 5, true);
        meta.addEnchant(Enchantment.INFINITY, 1, true);
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE);
        meta.getPersistentDataContainer().set(bowTypeKey, PersistentDataType.STRING, norm);
        meta.getPersistentDataContainer().set(ultimateModeKey, PersistentDataType.STRING, ULTIMATE_MODE_AUTO_BOW);
        meta.getPersistentDataContainer().set(cosmicModeKey, PersistentDataType.STRING, COSMIC_MODE_DOMAIN);
        bow.setItemMeta(meta);
        return bow;
    }

    private List<String> buildBowLore(String type) {
        return switch (type) {
            case TYPE_BOMBER -> List.of(
                    ChatColor.GRAY + "Ability: " + ChatColor.RED + "50 TNT 10 blocks above hit target",
                    ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Draw & release arrow"
            );
            case TYPE_SHADOW -> List.of(
                    ChatColor.GRAY + "Ability: " + ChatColor.DARK_PURPLE + "Gold Leader Slave + synced Wither squad",
                    ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Shoot enemy; slave hits ignored"
            );
            case TYPE_COSMIC -> List.of(
                    ChatColor.GRAY + "Ability: " + ChatColor.DARK_GRAY + "50x50 Black Domain + ghost pass + Universal",
                    ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Sneak+Swap Domain | Sneak+Left cycle"
            );
            case TYPE_ULTIMATE -> List.of(
                    ChatColor.GRAY + "Ability: " + ChatColor.GOLD + "Auto Bow + Super Boom + Bomber/Shadow/Cosmic",
                    ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Sneak+Left mode | Sneak+Right Auto toggle"
            );
            default -> List.of(
                    ChatColor.GRAY + "Ability: " + ChatColor.AQUA + "Aegis Blessing + lightning strike",
                    ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Sneak+Swap Aegis | Shoot arrow"
            );
        };
    }

    public ItemStack createGodBook() {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        if (meta == null) return book;
        meta.setDisplayName(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "God Book");
        meta.setLore(List.of(
                ChatColor.GRAY + "Ability: " + ChatColor.LIGHT_PURPLE + "Instant One-Shot on hit",
                ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Hold in main/off hand & hit"
        ));
        meta.getPersistentDataContainer().set(godBookKey, PersistentDataType.BYTE, (byte) 1);
        book.setItemMeta(meta);
        return book;
    }

    private void registerRecipes() {
        addRecipe("god_bow_recipe", TYPE_GOD, Map.of('S', Material.STRING, 'B', Material.DIAMOND_BLOCK));
        addRecipe("bomber_bow_recipe", TYPE_BOMBER, Map.of('S', Material.STRING, 'B', Material.TNT));
        addRecipe("shadow_bow_recipe", TYPE_SHADOW, Map.of('S', Material.STRING, 'B', Material.ECHO_SHARD));
        addRecipe("cosmic_bow_recipe", TYPE_COSMIC, Map.of('S', Material.STRING, 'B', Material.NETHER_STAR));
        addRecipe("ultimate_bow_recipe", TYPE_ULTIMATE, Map.of('S', Material.STRING, 'B', Material.DRAGON_EGG));
    }

    private void addRecipe(String id, String type, Map<Character, Material> ingredients) {
        NamespacedKey key = new NamespacedKey(this, id);
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe = new ShapedRecipe(key, createBow(type));
        recipe.shape(" S ", "SBS", " S ");
        for (Map.Entry<Character, Material> e : ingredients.entrySet()) {
            recipe.setIngredient(e.getKey(), e.getValue());
        }
        Bukkit.addRecipe(recipe);
    }

    @EventHandler
    public void onGodBookHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;
        if (isGodBook(attacker.getInventory().getItemInMainHand())
                || isGodBook(attacker.getInventory().getItemInOffHand())) {
            event.setDamage(target.getHealth() + 9999.0);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(ChatColor.YELLOW + "Usage: /godbow <player> [god|bomber|shadow|cosmic|ultimate|book]");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Player not found.");
            return true;
        }
        String tier = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : TYPE_ULTIMATE;
        if ("book".equals(tier)) {
            target.getInventory().addItem(createGodBook());
        } else {
            target.getInventory().addItem(createBow(tier));
            unlockRecipes(target);
        }
        sender.sendMessage(ChatColor.GREEN + "Given " + tier + " to " + target.getName());
        return true;
    }

    private void unlockRecipes(Player player) {
        for (String id : List.of("god_bow_recipe", "bomber_bow_recipe", "shadow_bow_recipe",
                "cosmic_bow_recipe", "ultimate_bow_recipe")) {
            player.discoverRecipe(new NamespacedKey(this, id));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
            return filter(names, args[0]);
        }
        if (args.length == 2) {
            return filter(List.of("god", "bomber", "shadow", "cosmic", "ultimate", "book"), args[1]);
        }
        return Collections.emptyList();
    }

    private List<String> filter(List<String> list, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String s : list) if (s.toLowerCase(Locale.ROOT).startsWith(p)) out.add(s);
        return out;
    }
}
