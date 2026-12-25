package com.shadowbrine.shadowgodbow;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;

public class SlaveListener implements Listener {

    private static final long SUPER_BOOM_CD = 5L * 60L * 1000L;
    private static final long ABILITY_CD = 8_000L;
    private static final long DOMAIN_CD = 20_000L;

    private final Main plugin;
    private final NamespacedKey ownerKey, leaderKey;
    private final Map<UUID, Long> abilityCd = new HashMap<>(), domainCd = new HashMap<>(), boomCd = new HashMap<>();
    private final Map<UUID, UUID> ownerToLeader = new HashMap<>(), ownerTarget = new HashMap<>();
    private final BukkitTask syncTask;

    public SlaveListener(Main plugin) {
        this.plugin = plugin;
        this.ownerKey = new NamespacedKey(plugin, "slave_owner");
        this.leaderKey = new NamespacedKey(plugin, "is_leader_slave");
        this.syncTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSync, 10L, 10L);
    }

    public void cleanupDomains() {
        if (syncTask != null) syncTask.cancel();
        plugin.cleanupDomains();
        ownerToLeader.clear();
        ownerTarget.clear();
    }

    private Attribute maxHpAttr() {
        Attribute a = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("max_health"));
        return a != null ? a : Registry.ATTRIBUTE.get(NamespacedKey.minecraft("generic.max_health"));
    }

    @EventHandler
    public void onSneakLeft(PlayerInteractEvent e) {
        Action a = e.getAction();
        if (a != Action.LEFT_CLICK_AIR && a != Action.LEFT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!p.isSneaking()) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        if (plugin.isUltimateBow(item)) {
            String next = Main.ULTIMATE_MODE_SUPER_BOOM.equals(plugin.getUltimateMode(item))
                    ? Main.ULTIMATE_MODE_AUTO_BOW : Main.ULTIMATE_MODE_SUPER_BOOM;
            plugin.setUltimateMode(item, next);
            p.sendActionBar(ChatColor.LIGHT_PURPLE + "Ultimate Mode: " + ChatColor.WHITE + next);
        } else if (plugin.isCosmicBow(item)) {
            String next = Main.COSMIC_MODE_DOMAIN.equals(plugin.getCosmicMode(item))
                    ? Main.COSMIC_MODE_UNIVERSAL : Main.COSMIC_MODE_DOMAIN;
            plugin.setCosmicMode(item, next);
            p.sendActionBar(ChatColor.AQUA + "Cosmic Cycle: " + ChatColor.WHITE + next);
        }
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!p.isSneaking()) return;
        ItemStack main = p.getInventory().getItemInMainHand();
        String type = plugin.getBowType(main);
        if (type == null || Main.TYPE_ULTIMATE.equals(type)) return;
        e.setCancelled(true);
        long now = System.currentTimeMillis();

        if (Main.TYPE_COSMIC.equals(type)) {
            long left = (domainCd.getOrDefault(p.getUniqueId(), 0L) + DOMAIN_CD) - now;
            if (left > 0L) { p.sendActionBar(ChatColor.AQUA + "Domain CD: " + (left / 1000L + 1) + "s"); return; }
            domainCd.put(p.getUniqueId(), now);
            plugin.spawnCosmicDomain(p, p.getLocation());
            return;
        }
        long left = (abilityCd.getOrDefault(p.getUniqueId(), 0L) + ABILITY_CD) - now;
        if (left > 0L) { p.sendActionBar(ChatColor.YELLOW + "Ability CD: " + (left / 1000L + 1) + "s"); return; }
        abilityCd.put(p.getUniqueId(), now);
        if (Main.TYPE_GOD.equals(type)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 240, 2));
            p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 240, 2));
            p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 240, 3));
            p.sendActionBar(ChatColor.GOLD + "Aegis Blessing Active!");
        }
    }

    private void tickSync() {
        plugin.tickDomains();
        for (Map.Entry<UUID, UUID> e : ownerTarget.entrySet()) {
            Entity ent = Bukkit.getEntity(e.getValue());
            if (ent instanceof LivingEntity t && t.isValid() && !t.isDead()) syncSlaves(e.getKey(), t);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (!(e.getEntity() instanceof WitherSkeleton ws)) return;
        String o = ws.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
        if (o == null) return;
        UUID ownerId = UUID.fromString(o);
        if (e.getTarget() != null && e.getTarget().getUniqueId().equals(ownerId)) { e.setCancelled(true); return; }
        UUID tid = ownerTarget.get(ownerId);
        if (tid != null && Bukkit.getEntity(tid) instanceof LivingEntity le && le.isValid() && !le.isDead()) e.setTarget(le);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof WitherSkeleton ws)) return;
        String o = ws.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
        Byte l = ws.getPersistentDataContainer().get(leaderKey, PersistentDataType.BYTE);
        if (o != null && l != null && l == 1) ownerToLeader.remove(UUID.fromString(o));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player atk && e.getEntity() instanceof WitherSkeleton hit) {
            String o = hit.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
            if (o != null && o.equals(atk.getUniqueId().toString())) {
                e.setCancelled(true);
                UUID tid = ownerTarget.get(atk.getUniqueId());
                if (tid != null && Bukkit.getEntity(tid) instanceof LivingEntity enemy) syncSlaves(atk.getUniqueId(), enemy);
                return;
            }
        }
        if (e.getDamager() instanceof WitherSkeleton leader && e.getEntity() instanceof LivingEntity enemy) {
            Byte l = leader.getPersistentDataContainer().get(leaderKey, PersistentDataType.BYTE);
            String o = leader.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
            if (l != null && l == 1 && o != null) {
                UUID ownerId = UUID.fromString(o);
                if (!enemy.getUniqueId().equals(ownerId)) { ownerTarget.put(ownerId, enemy.getUniqueId()); syncSlaves(ownerId, enemy); }
            }
        }
        if (!(e.getDamager() instanceof Arrow arrow) || !(arrow.getShooter() instanceof Player shooter)
                || !(e.getEntity() instanceof LivingEntity target)) return;

        ItemStack bow = shooter.getInventory().getItemInMainHand();
        String type = plugin.getBowType(bow);
        if (type == null) return;
        Location loc = target.getLocation();
        World w = target.getWorld();

        switch (type) {
            case Main.TYPE_BOMBER -> applyBomber(w, shooter, loc);
            case Main.TYPE_SHADOW -> applyShadow(w, shooter, target, loc);
            case Main.TYPE_GOD -> { w.strikeLightning(loc); target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 140, 0)); }
            case Main.TYPE_ULTIMATE -> { if (Main.ULTIMATE_MODE_SUPER_BOOM.equals(plugin.getUltimateMode(bow))) tryBoom(w, shooter, arrow, loc); }
            case Main.TYPE_COSMIC -> {
                Vector pull = loc.toVector().subtract(shooter.getLocation().toVector()).normalize().multiply(-0.7);
                target.setVelocity(pull.setY(0.45));
                w.createExplosion(loc, 5.0f, false, true, shooter);
                target.damage(25.0, shooter);
                plugin.spawnBlackSphereParticles(w, loc, 3.5);
                if (Main.COSMIC_MODE_UNIVERSAL.equals(plugin.getCosmicMode(bow))) {
                    applyBomber(w, shooter, loc); applyShadow(w, shooter, target, loc);
                    w.strikeLightning(loc); target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 140, 0));
                    tryBoom(w, shooter, arrow, loc);
                }
            }
            default -> { }
        }
    }

    private void applyBomber(World w, Player shooter, Location loc) {
        Creeper c = (Creeper) w.spawnEntity(loc, EntityType.CREEPER);
        c.setPowered(true); w.createExplosion(loc, 4.0f, false, true, shooter); c.remove();
        for (int i = 0; i < 50; i++) {
            double ox = ((i % 7) - 3) * 0.6, oz = ((i / 7) % 7 - 3) * 0.6;
            TNTPrimed tnt = (TNTPrimed) w.spawnEntity(loc.clone().add(ox, 10.0 + (i % 4) * 0.4, oz), EntityType.TNT);
            tnt.setFuseTicks(35 + (i % 10)); tnt.setSource(shooter);
        }
    }

    private void applyShadow(World w, Player owner, LivingEntity target, Location loc) {
        target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 140, 2));
        UUID ownerId = owner.getUniqueId();
        ownerTarget.put(ownerId, target.getUniqueId());
        WitherSkeleton leader = null;
        UUID lid = ownerToLeader.get(ownerId);
        if (lid != null && Bukkit.getEntity(lid) instanceof WitherSkeleton ws && ws.isValid() && !ws.isDead()) leader = ws;
        if (leader == null) {
            Attribute maxAttr = maxHpAttr();
            leader = spawnSkeleton(w, ownerId, loc.clone().add(0, 0, 1), true, maxAttr);
            ownerToLeader.put(ownerId, leader.getUniqueId());
            for (int i = 0; i < 3; i++) spawnSkeleton(w, ownerId, loc.clone().add(i - 1, 0, 0), false, maxAttr);
        }
        leader.setTarget(target);
        syncSlaves(ownerId, target);
    }

    private WitherSkeleton spawnSkeleton(World w, UUID ownerId, Location loc, boolean isLeader, Attribute maxAttr) {
        WitherSkeleton ws = (WitherSkeleton) w.spawnEntity(loc, EntityType.WITHER_SKELETON);
        ws.setCustomName(isLeader ? ChatColor.GOLD + "Leader Slave" : ChatColor.DARK_PURPLE + "Shadow Slave");
        ws.setCustomNameVisible(true);
        ws.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, ownerId.toString());
        if (isLeader) ws.getPersistentDataContainer().set(leaderKey, PersistentDataType.BYTE, (byte) 1);
        if (maxAttr != null) {
            AttributeInstance hp = ws.getAttribute(maxAttr);
            if (hp != null) { double v = isLeader ? 160.0 : 100.0; hp.setBaseValue(v); ws.setHealth(v); }
        }
        EntityEquipment eq = ws.getEquipment();
        if (eq != null) {
            eq.setHelmet(new ItemStack(Material.NETHERITE_HELMET)); eq.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
            eq.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS)); eq.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
            eq.setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
        }
        return ws;
    }

    private void syncSlaves(UUID ownerId, LivingEntity target) {
        String o = ownerId.toString();
        for (World w : Bukkit.getWorlds()) {
            for (WitherSkeleton ws : w.getEntitiesByClass(WitherSkeleton.class)) {
                if (o.equals(ws.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING))
                        && !ws.getUniqueId().equals(target.getUniqueId())) ws.setTarget(target);
            }
        }
    }

    private void tryBoom(World w, Player shooter, Arrow arrow, Location loc) {
        if (arrow.getPersistentDataContainer().has(plugin.getAutoBowArrowKey(), PersistentDataType.BYTE)) return;
        long now = System.currentTimeMillis(), id = shooter.getUniqueId().getMostSignificantBits();
        UUID uid = shooter.getUniqueId();
        long left = (boomCd.getOrDefault(uid, 0L) + SUPER_BOOM_CD) - now;
        if (left > 0L) {
            long sec = (left + 999L) / 1000L;
            shooter.sendActionBar(ChatColor.YELLOW + "Super Boom CD: " + (sec / 60L) + "m " + (sec % 60L) + "s");
            return;
        }
        boomCd.put(uid, now);
        w.createExplosion(loc, 6.0f, false, true, shooter);
    }
}
