package com.shadowbrine.shadowgodbow;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SlaveListener implements Listener {

    private static final long SUPER_BOOM_COOLDOWN_MS = 5L * 60L * 1000L; // 5 minutes
    private static final long ABILITY_COOLDOWN_MS = 10_000L;

    private final Main plugin;
    private final Map<UUID, Long> abilityCooldown = new HashMap<>();
    private final Map<UUID, Long> superBoomCooldown = new HashMap<>();

    public SlaveListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onSneakLeftClick(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (!player.isSneaking()) return;

        ItemStack item = player.getInventory().getItemInMainHand();
        // STRICT: Only Ultimate God Bow can switch mode
        if (!plugin.isUltimateBow(item)) return;

        String current = plugin.getUltimateMode(item);
        String next = "SUPER_BOOM".equals(current) ? "AUTO_BOW" : "SUPER_BOOM";
        plugin.setUltimateMode(item, next);
        player.sendActionBar(ChatColor.LIGHT_PURPLE + "Ultimate Mode: " + ChatColor.WHITE + next);
    }

    @EventHandler
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (!player.isSneaking()) return;

        ItemStack main = player.getInventory().getItemInMainHand();
        String type = plugin.getBowType(main);
        if (type == null) return;

        // Ultimate uses Sneak+F for Auto Bow toggle (handled in AutoBowListener)
        if (Main.TYPE_ULTIMATE.equals(type)) return;

        event.setCancelled(true);
        long now = System.currentTimeMillis();
        long cdLeft = (abilityCooldown.getOrDefault(player.getUniqueId(), 0L) + ABILITY_COOLDOWN_MS) - now;
        if (cdLeft > 0L) {
            player.sendActionBar(ChatColor.YELLOW + "Cooldown: " + (cdLeft / 1000L + 1) + "s");
            return;
        }
        abilityCooldown.put(player.getUniqueId(), now);

        World world = player.getWorld();
        Location loc = player.getLocation();

        if (Main.TYPE_BOMBER.equals(type)) {
            // Bomber Ability 2: Cluster Barrage
            Location target = loc.clone().add(loc.getDirection().normalize().multiply(8));
            for (int i = -1; i <= 1; i++) {
                TNTPrimed tnt = (TNTPrimed) world.spawnEntity(target.clone().add(i * 1.5, 1.5, 0), EntityType.TNT);
                tnt.setFuseTicks(30);
            }
            player.sendActionBar(ChatColor.RED + "Bomber Ability 2: Cluster Barrage!");
        } else if (Main.TYPE_GOD.equals(type)) {
            // God Ability 2: Aegis Blessing
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 200, 1));
            player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 200, 1));
            player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 2));
            player.sendActionBar(ChatColor.GOLD + "God Ability 2: Aegis Blessing!");
        }
    }

    @EventHandler
    public void onArrowHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Arrow arrow)) return;
        if (!(arrow.getShooter() instanceof Player shooter)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;

        ItemStack bow = shooter.getInventory().getItemInMainHand();
        String type = plugin.getBowType(bow);
        if (type == null) return;

        Location targetLoc = target.getLocation();
        World world = target.getWorld();

        switch (type) {
            case Main.TYPE_BOMBER -> {
                // Bomber Ability 1: Creeper explosion + TNT summon ON THE TARGET (not shooter)
                Creeper creeper = (Creeper) world.spawnEntity(targetLoc, EntityType.CREEPER);
                creeper.setPowered(true);
                world.createExplosion(targetLoc, 2.5f, false, true, shooter);
                creeper.remove();

                TNTPrimed tnt = (TNTPrimed) world.spawnEntity(targetLoc.clone().add(0, 0.5, 0), EntityType.TNT);
                tnt.setFuseTicks(35);
            }
            case Main.TYPE_SHADOW -> {
                // Shadow Ability 1: Wither Strike
                target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
                // Shadow Ability 2: Slave Wither Skeletons
                for (int i = 0; i < 2; i++) {
                    WitherSkeleton ws = (WitherSkeleton) world.spawnEntity(targetLoc.clone().add(i, 0, 0), EntityType.WITHER_SKELETON);
                    ws.setTarget(target);
                }
            }
            case Main.TYPE_GOD -> {
                // God Ability 1: Divine Lightning
                world.strikeLightning(targetLoc);
                target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 120, 0));
            }
            case Main.TYPE_ULTIMATE -> {
                boolean isAutoArrow = arrow.getPersistentDataContainer()
                        .has(plugin.getAutoBowArrowKey(), PersistentDataType.BYTE);

                // Super Boom ONLY on normal single shot (not Auto Bow), with 5-minute cooldown
                if (!isAutoArrow && "SUPER_BOOM".equals(plugin.getUltimateMode(bow))) {
                    long now = System.currentTimeMillis();
                    UUID shooterId = shooter.getUniqueId();
                    long remainingMs = (superBoomCooldown.getOrDefault(shooterId, 0L) + SUPER_BOOM_COOLDOWN_MS) - now;

                    if (remainingMs > 0L) {
                        long totalSec = (remainingMs + 999L) / 1000L;
                        long mins = totalSec / 60L;
                        long secs = totalSec % 60L;
                        shooter.sendActionBar(ChatColor.YELLOW + "Super Boom Cooldown: " + mins + "m " + secs + "s");
                        return;
                    }

                    superBoomCooldown.put(shooterId, now);
                    world.createExplosion(targetLoc, 4.0f, false, true, shooter);
                }
            }
            default -> {
            }
        }
    }
}
