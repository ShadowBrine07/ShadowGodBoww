package com.shadowbrine.shadowgodbow;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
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
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SlaveListener implements Listener {

    private static final long SUPER_BOOM_COOLDOWN_MS = 5L * 60L * 1000L;
    private static final long ABILITY_COOLDOWN_MS = 10_000L;
    private static final long DOMAIN_COOLDOWN_MS = 25_000L;
    private static final double DOMAIN_HALF_SIZE = 25.0; // 50x50 blocks

    private final Main plugin;
    private final Map<UUID, Long> abilityCooldown = new HashMap<>();
    private final Map<UUID, Long> domainCooldown = new HashMap<>();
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

        if (plugin.isUltimateBow(item)) {
            String current = plugin.getUltimateMode(item);
            String next = Main.ULTIMATE_MODE_SUPER_BOOM.equals(current)
                    ? Main.ULTIMATE_MODE_AUTO_BOW
                    : Main.ULTIMATE_MODE_SUPER_BOOM;
            plugin.setUltimateMode(item, next);
            player.sendActionBar(ChatColor.LIGHT_PURPLE + "Ultimate Mode: " + ChatColor.WHITE + next);
            return;
        }

        if (plugin.isCosmicBow(item)) {
            String current = plugin.getCosmicMode(item);
            String next = Main.COSMIC_MODE_DOMAIN.equals(current)
                    ? Main.COSMIC_MODE_UNIVERSAL
                    : Main.COSMIC_MODE_DOMAIN;
            plugin.setCosmicMode(item, next);
            player.sendActionBar(ChatColor.AQUA + "Cosmic Cycle: " + ChatColor.WHITE + next);
        }
    }

    @EventHandler
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (!player.isSneaking()) return;

        ItemStack main = player.getInventory().getItemInMainHand();
        String type = plugin.getBowType(main);
        if (type == null) return;

        if (Main.TYPE_ULTIMATE.equals(type)) return;

        event.setCancelled(true);
        long now = System.currentTimeMillis();

        if (Main.TYPE_COSMIC.equals(type)) {
            long cdLeft = (domainCooldown.getOrDefault(player.getUniqueId(), 0L) + DOMAIN_COOLDOWN_MS) - now;
            if (cdLeft > 0L) {
                player.sendActionBar(ChatColor.AQUA + "Domain Cooldown: " + (cdLeft / 1000L + 1) + "s");
                return;
            }
            domainCooldown.put(player.getUniqueId(), now);
            triggerCosmicDomain(player, player.getLocation());
            return;
        }

        long cdLeft = (abilityCooldown.getOrDefault(player.getUniqueId(), 0L) + ABILITY_COOLDOWN_MS) - now;
        if (cdLeft > 0L) {
            player.sendActionBar(ChatColor.YELLOW + "Cooldown: " + (cdLeft / 1000L + 1) + "s");
            return;
        }
        abilityCooldown.put(player.getUniqueId(), now);

        World world = player.getWorld();
        Location loc = player.getLocation();

        if (Main.TYPE_BOMBER.equals(type)) {
            Location target = loc.clone().add(loc.getDirection().normalize().multiply(8));
            for (int i = -1; i <= 1; i++) {
                TNTPrimed tnt = (TNTPrimed) world.spawnEntity(target.clone().add(i * 1.5, 1.5, 0), EntityType.TNT);
                tnt.setFuseTicks(30);
            }
            player.sendActionBar(ChatColor.RED + "Bomber Ability 2: Cluster Barrage!");
        } else if (Main.TYPE_GOD.equals(type)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 200, 1));
            player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 200, 1));
            player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 2));
            player.sendActionBar(ChatColor.GOLD + "God Ability 2: Aegis Blessing!");
        }
    }

    private void triggerCosmicDomain(Player owner, Location center) {
        World world = center.getWorld();
        if (world == null) return;

        for (double i = -DOMAIN_HALF_SIZE; i <= DOMAIN_HALF_SIZE; i += 2.5) {
            world.spawnParticle(Particle.END_ROD, center.clone().add(i, 1.0, -DOMAIN_HALF_SIZE), 1, 0, 0, 0, 0);
            world.spawnParticle(Particle.END_ROD, center.clone().add(i, 1.0, DOMAIN_HALF_SIZE), 1, 0, 0, 0, 0);
            world.spawnParticle(Particle.END_ROD, center.clone().add(-DOMAIN_HALF_SIZE, 1.0, i), 1, 0, 0, 0, 0);
            world.spawnParticle(Particle.END_ROD, center.clone().add(DOMAIN_HALF_SIZE, 1.0, i), 1, 0, 0, 0, 0);
        }

        int hitCount = 0;
        for (Entity entity : world.getNearbyEntities(center, DOMAIN_HALF_SIZE, 32.0, DOMAIN_HALF_SIZE)) {
            if (!(entity instanceof LivingEntity living)) continue;
            if (living.getUniqueId().equals(owner.getUniqueId())) continue;

            living.damage(24.0, owner);
            living.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 2));
            living.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 140, 0));
            hitCount++;
        }

        owner.sendActionBar(ChatColor.AQUA + "COSMIC DOMAIN (50x50): " + ChatColor.WHITE + hitCount + " targets hit!");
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
            case Main.TYPE_BOMBER -> applyBomberHit(world, shooter, targetLoc);
            case Main.TYPE_SHADOW -> applyShadowHit(world, target, targetLoc);
            case Main.TYPE_GOD -> applyGodHit(world, target, targetLoc);
            case Main.TYPE_ULTIMATE -> applyUltimateHit(world, shooter, bow, arrow, targetLoc);
            case Main.TYPE_COSMIC -> {
                Vector pull = targetLoc.toVector().subtract(shooter.getLocation().toVector()).normalize().multiply(-0.6);
                target.setVelocity(pull.setY(0.35));
                world.createExplosion(targetLoc, 3.0f, false, true, shooter);

                if (Main.COSMIC_MODE_UNIVERSAL.equals(plugin.getCosmicMode(bow))) {
                    applyBomberHit(world, shooter, targetLoc);
                    applyShadowHit(world, target, targetLoc);
                    applyGodHit(world, target, targetLoc);
                    trySuperBoomWithCooldown(world, shooter, arrow, targetLoc);
                }
            }
            default -> {
            }
        }
    }

    private void applyBomberHit(World world, Player shooter, Location targetLoc) {
        Creeper creeper = (Creeper) world.spawnEntity(targetLoc, EntityType.CREEPER);
        creeper.setPowered(true);
        world.createExplosion(targetLoc, 2.5f, false, true, shooter);
        creeper.remove();

        TNTPrimed tnt = (TNTPrimed) world.spawnEntity(targetLoc.clone().add(0, 0.5, 0), EntityType.TNT);
        tnt.setFuseTicks(35);
    }

    private void applyShadowHit(World world, LivingEntity target, Location targetLoc) {
        target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
        for (int i = 0; i < 2; i++) {
            WitherSkeleton ws = (WitherSkeleton) world.spawnEntity(targetLoc.clone().add(i, 0, 0), EntityType.WITHER_SKELETON);
            ws.setTarget(target);
        }
    }

    private void applyGodHit(World world, LivingEntity target, Location targetLoc) {
        world.strikeLightning(targetLoc);
        target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 120, 0));
    }

    private void applyUltimateHit(World world, Player shooter, ItemStack bow, Arrow arrow, Location targetLoc) {
        if (Main.ULTIMATE_MODE_SUPER_BOOM.equals(plugin.getUltimateMode(bow))) {
            trySuperBoomWithCooldown(world, shooter, arrow, targetLoc);
        }
    }

    private void trySuperBoomWithCooldown(World world, Player shooter, Arrow arrow, Location targetLoc) {
        boolean isAutoArrow = arrow.getPersistentDataContainer()
                .has(plugin.getAutoBowArrowKey(), PersistentDataType.BYTE);
        if (isAutoArrow) return;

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
