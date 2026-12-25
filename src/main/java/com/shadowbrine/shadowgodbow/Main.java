package com.shadowbrine.shadowgodbow;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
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

    public static final String TYPE_BOMBER = "bomber";
    public static final String TYPE_SHADOW = "shadow";
    public static final String TYPE_GOD = "god";
    public static final String TYPE_ULTIMATE = "ultimate";
    public static final String TYPE_COSMIC = "cosmic";

    public static final String MODE_BOMBER = "BOMBER";
    public static final String MODE_SHADOW = "SHADOW";
    public static final String MODE_GOD = "GOD";
    public static final String COSMIC_UNIVERSAL = "UNIVERSAL";
    public static final String COSMIC_DOMAIN = "DOMAIN";

    private static final int DOMAIN_RADIUS = 25;

    private static final class Domain {
        final UUID ownerId;
        final World world;
        final Location center;
        final Set<Long> shell = new HashSet<>();
        final long expiresAt;

        Domain(UUID o, World w, Location c, long e) {
            ownerId = o;
            world = w;
            center = c;
            expiresAt = e;
        }
    }

    private NamespacedKey bowKey, ultModeKey, cosmicModeKey, autoKey;
    private SlaveListener slaveListener;
    private AutoBowListener autoBowListener;
    private final List<Domain> domains = new ArrayList<>();

    @Override
    public void onEnable() {
        bowKey = new NamespacedKey(this, "bow_type");
        ultModeKey = new NamespacedKey(this, "ult_mode");
        cosmicModeKey = new NamespacedKey(this, "cosmic_mode");
        autoKey = new NamespacedKey(this, "auto_arrow");
        registerRecipes();

        PluginCommand cmd = getCommand("godbow");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }

        slaveListener = new SlaveListener(this);
        autoBowListener = new AutoBowListener(this);
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(slaveListener, this);
        Bukkit.getPluginManager().registerEvents(autoBowListener, this);
    }

    @Override
    public void onDisable() {
        if (autoBowListener != null) autoBowListener.cleanup();
        if (slaveListener != null) slaveListener.cleanup();
        cleanupDomains();
    }

    private static long pack(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
    }

    public void spawnCosmicDomain(Player owner, Location center) {
        World w = center.getWorld();
        if (w == null) return;
        Domain d = new Domain(owner.getUniqueId(), w, center.clone(), System.currentTimeMillis() + 18_000L);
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
        ghostPass(owner, d);
        owner.sendActionBar(ChatColor.DARK_PURPLE + "COSMIC 50x50 DOMAIN ACTIVE!");
    }

    public void tickDomains() {
        long now = System.currentTimeMillis();
        Iterator<Domain> it = domains.iterator();
        while (it.hasNext()) {
            Domain d = it.next();
            if (now >= d.expiresAt) {
                removeSphere(d);
                it.remove();
                continue;
            }
            Player owner = Bukkit.getPlayer(d.ownerId);
            if (owner != null && owner.isOnline()) {
                ghostPass(owner, d);
                for (Entity e : d.world.getNearbyEntities(d.center, DOMAIN_RADIUS, DOMAIN_RADIUS, DOMAIN_RADIUS)) {
                    if (e instanceof LivingEntity le
                            && !le.getUniqueId().equals(owner.getUniqueId())
                            && (slaveListener == null || !slaveListener.isOwnedSlave(le, owner.getUniqueId()))) {
                        le.damage(9999.0, owner);
                        le.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 140, 3));
                    }
                }
            }
        }
    }

    private void ghostPass(Player owner, Domain d) {
        if (!owner.getWorld().equals(d.world)) return;
        Location p = owner.getLocation();
        int px = p.getBlockX(), py = p.getBlockY(), pz = p.getBlockZ();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (d.shell.contains(pack(px + dx, py + dy, pz + dz))) {
                        owner.sendBlockChange(
                                d.world.getBlockAt(px + dx, py + dy, pz + dz).getLocation(),
                                Material.AIR.createBlockData()
                        );
                    }
                }
            }
        }
    }

    private void removeSphere(Domain d) {
        int cx = d.center.getBlockX(), cy = d.center.getBlockY(), cz = d.center.getBlockZ();
        for (int dx = -DOMAIN_RADIUS; dx <= DOMAIN_RADIUS; dx++) {
            for (int dy = -DOMAIN_RADIUS; dy <= DOMAIN_RADIUS; dy++) {
                for (int dz = -DOMAIN_RADIUS; dz <= DOMAIN_RADIUS; dz++) {
                    if (d.shell.contains(pack(cx + dx, cy + dy, cz + dz))) {
                        Block b = d.world.getBlockAt(cx + dx, cy + dy, cz + dz);
                        if (b.getType() == Material.BLACK_CONCRETE) {
                            b.setType(Material.AIR, false);
                        }
                    }
                }
            }
        }
    }

    public void cleanupDomains() {
        for (Domain d : domains) removeSphere(d);
        domains.clear();
    }

    public NamespacedKey getAutoKey() {
        return autoKey;
    }

    public String getBowType(ItemStack i) {
        if (i == null || !i.hasItemMeta()) return null;
        return i.getItemMeta().getPersistentDataContainer().get(bowKey, PersistentDataType.STRING);
    }

    public boolean isUltimate(ItemStack i) {
        return TYPE_ULTIMATE.equals(getBowType(i));
    }

    public boolean isCosmic(ItemStack i) {
        return TYPE_COSMIC.equals(getBowType(i));
    }

    public boolean isCosmicBow(ItemStack i) {
        return isCosmic(i);
    }

    public String getUltMode(ItemStack i) {
        if (i == null || !i.hasItemMeta()) return MODE_BOMBER;
        String v = i.getItemMeta().getPersistentDataContainer().get(ultModeKey, PersistentDataType.STRING);
        return v != null ? v : MODE_BOMBER;
    }

    public void setUltMode(ItemStack i, String m) {
        if (i != null && i.hasItemMeta()) {
            ItemMeta meta = i.getItemMeta();
            meta.getPersistentDataContainer().set(ultModeKey, PersistentDataType.STRING, m);
            i.setItemMeta(meta);
        }
    }

    public String getCosmicMode(ItemStack i) {
        if (i == null || !i.hasItemMeta()) return COSMIC_UNIVERSAL;
        String v = i.getItemMeta().getPersistentDataContainer().get(cosmicModeKey, PersistentDataType.STRING);
        return v != null ? v : COSMIC_UNIVERSAL;
    }

    public void setCosmicMode(ItemStack i, String m) {
        if (i != null && i.hasItemMeta()) {
            ItemMeta meta = i.getItemMeta();
            meta.getPersistentDataContainer().set(cosmicModeKey, PersistentDataType.STRING, m);
            i.setItemMeta(meta);
        }
    }

    public ItemStack createBow(String type) {
        String norm = type.toLowerCase(Locale.ROOT);
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();
        if (meta == null) return bow;
        switch (norm) {
            case TYPE_BOMBER -> meta.setDisplayName(ChatColor.RED + "Bomber Bow");
            case TYPE_SHADOW -> meta.setDisplayName(ChatColor.DARK_PURPLE + "Shadow Bow");
            case TYPE_GOD -> meta.setDisplayName(ChatColor.GOLD + "God Bow");
            case TYPE_COSMIC -> meta.setDisplayName(ChatColor.DARK_GRAY + "Cosmic Bow");
            default -> {
                norm = TYPE_ULTIMATE;
                meta.setDisplayName(ChatColor.LIGHT_PURPLE + "Ultimate God Bow");
            }
        }
        meta.setLore(List.of(
                ChatColor.GRAY + "Tier: " + ChatColor.WHITE + norm.toUpperCase(Locale.ROOT),
                ChatColor.YELLOW + "Sneak+Left: Switch Mode"
        ));
        meta.addEnchant(Enchantment.POWER, 5, true);
        meta.addEnchant(Enchantment.INFINITY, 1, true);
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE);
        meta.getPersistentDataContainer().set(bowKey, PersistentDataType.STRING, norm);
        meta.getPersistentDataContainer().set(ultModeKey, PersistentDataType.STRING, MODE_BOMBER);
        meta.getPersistentDataContainer().set(cosmicModeKey, PersistentDataType.STRING, COSMIC_UNIVERSAL);
        bow.setItemMeta(meta);
        return bow;
    }

    private void registerRecipes() {
        addRecipe("bomber_bow", TYPE_BOMBER, Map.of('S', Material.STRING, 'B', Material.TNT));
        addRecipe("shadow_bow", TYPE_SHADOW, Map.of('S', Material.STRING, 'B', Material.ECHO_SHARD));
        addRecipe("god_bow", TYPE_GOD, Map.of('S', Material.STRING, 'B', Material.DIAMOND_BLOCK));
        addRecipe("ultimate_bow", TYPE_ULTIMATE, Map.of('S', Material.STRING, 'B', Material.DRAGON_EGG));
        addRecipe("cosmic_bow", TYPE_COSMIC, Map.of('S', Material.STRING, 'B', Material.NETHER_STAR));
    }

    private void addRecipe(String id, String type, Map<Character, Material> ing) {
        NamespacedKey key = new NamespacedKey(this, id);
        Bukkit.removeRecipe(key);
        ShapedRecipe r = new ShapedRecipe(key, createBow(type));
        r.shape(" S ", "SBS", " S ");
        ing.forEach(r::setIngredient);
        Bukkit.addRecipe(r);
    }

    @EventHandler
    public void onOneShot(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity t)) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (TYPE_ULTIMATE.equals(getBowType(hand)) && p.isSneaking() && hand.getType() == Material.BOW) {
            t.setHealth(0.0);
        }
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length < 1) {
            s.sendMessage(ChatColor.YELLOW + "Usage: /godbow <player> <bomber|shadow|god|ultimate|cosmic>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(a[0]);
        if (target == null) {
            s.sendMessage(ChatColor.RED + "Player not found.");
            return true;
        }
        String tier = a.length >= 2 ? a[1].toLowerCase(Locale.ROOT) : TYPE_ULTIMATE;
        target.getInventory().addItem(createBow(tier));
        s.sendMessage(ChatColor.GREEN + "Gave " + tier + " bow to " + target.getName());
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String alias, String[] a) {
        if (a.length == 1) {
            List<String> out = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
            return filter(out, a[0]);
        }
        if (a.length == 2) return filter(List.of("bomber", "shadow", "god", "ultimate", "cosmic"), a[1]);
        return Collections.emptyList();
    }

    private List<String> filter(List<String> list, String p) {
        String low = p.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String s : list) if (s.toLowerCase(Locale.ROOT).startsWith(low)) out.add(s);
        return out;
    }
}
