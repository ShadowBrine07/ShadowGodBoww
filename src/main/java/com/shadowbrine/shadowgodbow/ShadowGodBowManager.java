package com.shadowbrine07.shadowgodbow;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class ShadowGodBowManager implements Listener, CommandExecutor, TabCompleter {

    private final JavaPlugin plugin;
    private final NamespacedKey bowTypeKey;
    private final NamespacedKey arrowBowTypeKey;
    private final NamespacedKey bookOneShotKey;
    private final NamespacedKey ownerKey;
    private final NamespacedKey leaderKey;
    private final NamespacedKey slaveKey;

    private final Map<UUID, UUID> ownerToLeader = new HashMap<>();
    private final Map<UUID, UUID> ownerCurrentTarget = new HashMap<>();
    private BukkitTask followTask;

    public ShadowGodBowManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.bowTypeKey = new NamespacedKey(plugin, "bow_type");
        this.arrowBowTypeKey = new NamespacedKey(plugin, "arrow_bow_type");
        this.bookOneShotKey = new NamespacedKey(plugin, "god_book_oneshot");
        this.ownerKey = new NamespacedKey(plugin, "slave_owner");
        this.leaderKey = new NamespacedKey(plugin, "is_leader_slave");
        this.slaveKey = new NamespacedKey(plugin, "is_shadow_slave");
    }

    public void registerAll() {
        registerRecipes();

        PluginCommand cmd = plugin.getCommand("godbow");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }

        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void shutdown() {
        if (followTask != null) {
            followTask.cancel();
            followTask = null;
        }
    }

    public String getBowType(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        return item.getItemMeta().getPersistentDataContainer().get(bowTypeKey, PersistentDataType.STRING);
    }

    public void tagArrow(Arrow arrow, String bowType) {
        arrow.getPersistentDataContainer().set(arrowBowTypeKey, PersistentDataType.STRING, bowType);
    }

    public ItemStack createBow(String type) {
        String norm = type.toLowerCase(Locale.ROOT);
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }

        switch (norm) {
            case "bomber" -> meta.setDisplayName(ChatColor.RED + "Bomber Bow");
            case "shadow" -> meta.setDisplayName(ChatColor.DARK_PURPLE + "Shadow Bow");
            case "cosmic" -> meta.setDisplayName(ChatColor.DARK_GRAY + "Cosmic Bow");
            case "ultimate" -> meta.setDisplayName(ChatColor.GOLD + "Ultimate God Bow");
            default -> {
                norm = "god";
                meta.setDisplayName(ChatColor.AQUA + "God Bow");
            }
        }

        meta.setLore(buildBowLore(norm));
        meta.getPersistentDataContainer().set(bowTypeKey, PersistentDataType.STRING, norm);
        item.setItemMeta(meta);
        return item;
    }

    private List<String> buildBowLore(String type) {
        return switch (type) {
            case "bomber" -> List.of(
                    ChatColor.GRAY + "Abilities: " + ChatColor.RED + "Summons 50 TNT 10 blocks above hit target",
                    ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Draw & release arrow at target"
            );
            case "shadow" -> List.of(
                    ChatColor.GRAY + "Abilities: " + ChatColor.DARK_PURPLE + "Spawns gold Leader Slave + synced squad",
                    ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Hit enemy to retask; slave hits ignored"
            );
            case "cosmic" -> List.of(
                    ChatColor.GRAY + "Abilities: " + ChatColor.DARK_GRAY + "Black/dark sphere burst around impact",
                    ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Draw & release arrow at target"
            );
            case "ultimate" -> List.of(
                    ChatColor.GRAY + "Abilities: " + ChatColor.GOLD + "50 TNT (+10Y) + Leader Slave + Black Sphere",
                    ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Release to shoot; Sneak + Right-Click for Auto Bow"
            );
            default -> List.of(
                    ChatColor.GRAY + "Abilities: " + ChatColor.AQUA + "High-tier God Bow strike",
                    ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Draw & release arrow"
            );
        };
    }

    public ItemStack createGodBook() {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        if (meta == null) {
            return book;
        }
        meta.setDisplayName(ChatColor.LIGHT_PURPLE + "God Book (One-Shot)");
        meta.setLore(List.of(
                ChatColor.GRAY + "Abilities: " + ChatColor.LIGHT_PURPLE + "Instant One-Shot on hit",
                ChatColor.YELLOW + "Controls: " + ChatColor.WHITE + "Hold in main/off hand & attack"
        ));
        meta.getPersistentDataContainer().set(bookOneShotKey, PersistentDataType.BYTE, (byte) 1);
        book.setItemMeta(meta);
        return book;
    }

    private void registerRecipes() {
        // Replace ingredients/shapes below with your exact recipe screenshot layout
        registerCustomRecipe("god_bow_recipe", "god",
                new String[]{" S ", "SBS", " S "},
                Map.of('S', Material.STRING, 'B', Material.DIAMOND_BLOCK));

        registerCustomRecipe("bomber_bow_recipe", "bomber",
                new String[]{" S ", "SBS", " S "},
                Map.of('S', Material.STRING, 'B', Material.TNT));

        registerCustomRecipe("shadow_bow_recipe", "shadow",
                new String[]{" S ", "SBS", " S "},
                Map.of('S', Material.STRING, 'B', Material.ECHO_SHARD));

        registerCustomRecipe("cosmic_bow_recipe", "cosmic",
                new String[]{" S ", "SBS", " S "},
                Map.of('S', Material.STRING, 'B', Material.NETHER_STAR));

        registerCustomRecipe("ultimate_bow_recipe", "ultimate",
                new String[]{" S ", "SBS", " S "},
                Map.of('S', Material.STRING, 'B', Material.DRAGON_EGG));
    }

    private void registerCustomRecipe(String keyName, String type, String[] shape, Map<Character, Material> ingredients) {
        NamespacedKey key = new NamespacedKey(plugin, keyName);
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe = new ShapedRecipe(key, createBow(type));
        recipe.shape(shape);
        for (Map.Entry<Character, Material> entry : ingredients.entrySet()) {
            if (entry.getValue() != Material.AIR) {
                recipe.setIngredient(entry.getKey(), entry.getValue());
            }
        }
        Bukkit.addRecipe(recipe);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(ChatColor.YELLOW + "Usage: /godbow <player> <god|bomber|shadow|cosmic|ultimate|book>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Player not found.");
            return true;
        }
        String tier = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "ultimate";
        if (tier.equals("book")) {
            target.getInventory().addItem(createGodBook());
        } else {
            target.getInventory().addItem(createBow(tier));
        }
        sender.sendMessage(ChatColor.GREEN + "Gave " + tier + " to " + target.getName());
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }
            return filterPrefix(names, args[0]);
        }
        if (args.length == 2) {
            return filterPrefix(List.of("god", "bomber", "shadow", "cosmic", "ultimate", "book"), args[1]);
        }
        return Collections.emptyList();
    }

    private List<String> filterPrefix(List<String> list, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String s : list) {
            if (s.toLowerCase(Locale.ROOT).startsWith(p)) {
                out.add(s);
            }
        }
        return out;
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Arrow arrow)) {
            return;
        }
        if (!(arrow.getShooter() instanceof Player shooter)) {
            return;
        }

        String type = arrow.getPersistentDataContainer().get(arrowBowTypeKey, PersistentDataType.STRING);
        if (type == null) {
            type = getBowType(shooter.getInventory().getItemInMainHand());
        }
        if (type == null) {
            return;
        }

        Location hitLoc = event.getHitEntity() != null
                ? event.getHitEntity().getLocation()
                : arrow.getLocation();

        LivingEntity enemy = (event.getHitEntity() instanceof LivingEntity le && !le.equals(shooter)) ? le : null;

        if (type.equals("bomber") || type.equals("ultimate")) {
            summon50TntAbove(hitLoc);
        }
        if ((type.equals("shadow") || type.equals("ultimate")) && enemy != null) {
            spawnShadowSquad(shooter, enemy);
        }
        if (type.equals("cosmic") || type.equals("ultimate")) {
            spawnBlackSphere(hitLoc);
        }
    }

    private void summon50TntAbove(Location base) {
        World world = base.getWorld();
        if (world == null) {
            return;
        }
        Location spawnCenter = base.clone().add(0, 10, 0);
        Random rnd = new Random();
        for (int i = 0; i < 50; i++) {
            double ox = (rnd.nextDouble() - 0.5) * 3.0;
            double oz = (rnd.nextDouble() - 0.5) * 3.0;
            TNTPrimed tnt = world.spawn(spawnCenter.clone().add(ox, 0, oz), TNTPrimed.class);
            tnt.setFuseTicks(40);
        }
    }

    private void spawnBlackSphere(Location center) {
        World world = center.getWorld();
        if (world == null) {
            return;
        }
        Particle.DustOptions blackDust = new Particle.DustOptions(Color.fromRGB(10, 10, 10), 2.2f);
        double radius = 3.5;
        for (double phi = 0; phi <= Math.PI; phi += Math.PI / 10) {
            double y = radius * Math.cos(phi);
            double r = radius * Math.sin(phi);
            for (double theta = 0; theta < Math.PI * 2; theta += Math.PI / 10) {
                double x = r * Math.cos(theta);
                double z = r * Math.sin(theta);
                Location p = center.clone().add(x, y + 1.0, z);
                world.spawnParticle(Particle.DUST, p, 1, 0, 0, 0, 0, blackDust);
                world.spawnParticle(Particle.SMOKE, p, 1, 0, 0, 0, 0);
            }
        }
    }

    private void spawnShadowSquad(Player owner, LivingEntity enemy) {
        World world = enemy.getWorld();
        UUID ownerId = owner.getUniqueId();
        ownerCurrentTarget.put(ownerId, enemy.getUniqueId());

        Zombie leader = ownerToLeader.containsKey(ownerId)
                ? (Zombie) Bukkit.getEntity(ownerToLeader.get(ownerId))
                : null;

        if (leader == null || !leader.isValid() || leader.isDead()) {
            leader = world.spawn(owner.getLocation().add(1, 0, 1), Zombie.class, z -> {
                z.setCustomName(ChatColor.GOLD + "Leader Slave");
                z.setCustomNameVisible(true);
                z.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, ownerId.toString());
                z.getPersistentDataContainer().set(leaderKey, PersistentDataType.BYTE, (byte) 1);
            });
            ownerToLeader.put(ownerId, leader.getUniqueId());

            for (int i = 0; i < 4; i++) {
                double offset = i - 1.5;
                world.spawn(owner.getLocation().add(offset, 0, -1), Zombie.class, z -> {
                    z.setCustomName(ChatColor.DARK_GRAY + "Shadow Slave");
                    z.setCustomNameVisible(false);
                    z.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, ownerId.toString());
                    z.getPersistentDataContainer().set(slaveKey, PersistentDataType.BYTE, (byte) 1);
                });
            }
        }

        leader.setTarget(enemy);
        syncSlavesToTarget(ownerId, enemy);
    }

    private void syncSlavesToTarget(UUID ownerId, LivingEntity target) {
        for (World w : Bukkit.getWorlds()) {
            for (Zombie z : w.getEntitiesByClass(Zombie.class)) {
                String ownerStr = z.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
                if (ownerId.toString().equals(ownerStr) && !target.getUniqueId().equals(z.getUniqueId())) {
                    z.setTarget(target);
                }
            }
        }
    }

    public void handleSlaveTarget(EntityTargetLivingEntityEvent event) {
        if (!(event.getEntity() instanceof Zombie z)) {
            return;
        }
        String ownerStr = z.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
        if (ownerStr == null) {
            return;
        }

        UUID ownerId = UUID.fromString(ownerStr);
        if (event.getTarget() != null && event.getTarget().getUniqueId().equals(ownerId)) {
            event.setCancelled(true);
            return;
        }

        UUID forcedTargetId = ownerCurrentTarget.get(ownerId);
        if (forcedTargetId != null) {
            Entity target = Bukkit.getEntity(forcedTargetId);
            if (target instanceof LivingEntity le && le.isValid() && !le.isDead()) {
                event.setTarget(le);
            }
        }
    }

    public void handleDamageAndOneShot(EntityDamageByEntityEvent event) {
        // God Book One-Shot
        if (event.getDamager() instanceof Player attacker && event.getEntity() instanceof LivingEntity target) {
            if (isGodBook(attacker.getInventory().getItemInMainHand())
                    || isGodBook(attacker.getInventory().getItemInOffHand())) {
                event.setDamage(target.getHealth() + 9999.0);
                return;
            }
        }

        // Prevent owner from accidentally redirecting slaves by hitting them
        if (event.getDamager() instanceof Player attacker && event.getEntity() instanceof Zombie hitZombie) {
            String ownerStr = hitZombie.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
            if (ownerStr != null && ownerStr.equals(attacker.getUniqueId().toString())) {
                event.setCancelled(true);
                UUID targetId = ownerCurrentTarget.get(attacker.getUniqueId());
                if (targetId != null && Bukkit.getEntity(targetId) instanceof LivingEntity enemy) {
                    syncSlavesToTarget(attacker.getUniqueId(), enemy);
                }
                return;
            }
        }

        // Leader Slave sets the target for all slaves
        if (event.getDamager() instanceof Zombie leader && event.getEntity() instanceof LivingEntity enemy) {
            Byte isLeader = leader.getPersistentDataContainer().get(leaderKey, PersistentDataType.BYTE);
            String ownerStr = leader.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
            if (isLeader != null && isLeader == 1 && ownerStr != null) {
                UUID ownerId = UUID.fromString(ownerStr);
                if (!enemy.getUniqueId().equals(ownerId)) {
                    ownerCurrentTarget.put(ownerId, enemy.getUniqueId());
                    syncSlavesToTarget(ownerId, enemy);
                }
            }
        }
    }

    private boolean isGodBook(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        Byte flag = item.getItemMeta().getPersistentDataContainer().get(bookOneShotKey, PersistentDataType.BYTE);
        return flag != null && flag == 1;
    }

    public void startFollowTask() {
        if (followTask != null) {
            followTask.cancel();
        }
        followTask = new BukkitRunnable() {
            @Override
            public void run() {
                for (Map.Entry<UUID, UUID> entry : ownerCurrentTarget.entrySet()) {
                    Entity ent = Bukkit.getEntity(entry.getValue());
                    if (ent instanceof LivingEntity le && le.isValid() && !le.isDead()) {
                        syncSlavesToTarget(entry.getKey(), le);
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }
}
