package com.shadowbrine.shadowgodbow;

import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class SlaveListener implements Listener {

    private static final List<PotionEffectType> NEGATIVE_EFFECTS = List.of(
            PotionEffectType.BLINDNESS, PotionEffectType.SLOWNESS, PotionEffectType.WEAKNESS,
            PotionEffectType.POISON, PotionEffectType.NAUSEA, PotionEffectType.HUNGER
    );

    private final Main plugin;
    private final NamespacedKey ownerKey, leaderKey;
    private final Map<UUID, UUID> ownerToLeader = new HashMap<>(), ownerTarget = new HashMap<>();
    private final Random rnd = new Random();
    private final BukkitTask task;

    public SlaveListener(Main plugin) {
        this.plugin = plugin;
        this.ownerKey = new NamespacedKey(plugin, "slave_owner");
        this.leaderKey = new NamespacedKey(plugin, "is_leader_slave");
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);
    }

    public void cleanup() { if (task != null) task.cancel(); ownerToLeader.clear(); ownerTarget.clear(); }

    public boolean isOwnedSlave(LivingEntity e, UUID ownerId) {
        return e instanceof WitherSkeleton ws && ownerId.toString().equals(ws.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING));
    }

    private Attribute attr(String name) {
        Attribute a = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(name));
        return a != null ? a : Registry.ATTRIBUTE.get(NamespacedKey.minecraft("generic." + name));
    }

    private void tick() {
        plugin.tickDomains();
        for (Map.Entry<UUID, UUID> e : ownerTarget.entrySet()) {
            Entity ent = Bukkit.getEntity(e.getValue());
            if (ent instanceof LivingEntity t && t.isValid() && !t.isDead()) syncSlaves(e.getKey(), t);
        }
    }

    @EventHandler
    public void onSneakLeft(PlayerInteractEvent e) {
        Action act = e.getAction();
        if (act != Action.LEFT_CLICK_AIR && act != Action.LEFT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!p.isSneaking()) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        if (plugin.isUltimate(item)) {
            String next = switch (plugin.getUltMode(item)) {
                case Main.MODE_BOMBER -> Main.MODE_SHADOW;
                case Main.MODE_SHADOW -> Main.MODE_GOD;
                default -> Main.MODE_BOMBER;
            };
            plugin.setUltMode(item, next);
            p.sendActionBar(ChatColor.LIGHT_PURPLE + "Ultimate Mode: " + next);
        } else if (plugin.isCosmic(item)) {
            String next = Main.COSMIC_UNIVERSAL.equals(plugin.getCosmicMode(item)) ? Main.COSMIC_DOMAIN : Main.COSMIC_UNIVERSAL;
            plugin.setCosmicMode(item, next);
            p.sendActionBar(ChatColor.AQUA + "Cosmic Mode: " + next);
        }
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!p.isSneaking()) return;
        String type = plugin.getBowType(p.getInventory().getItemInMainHand());
        if (!Main.TYPE_COSMIC.equals(type)) return;
        e.setCancelled(true);
        plugin.spawnCosmicDomain(p, p.getLocation());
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

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player atk && e.getEntity() instanceof WitherSkeleton hit) {
            String o = hit.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
            if (o != null && o.equals(atk.getUniqueId().toString())) { e.setCancelled(true); return; }
        }
        if (e.getDamager() instanceof WitherSkeleton leader && e.getEntity() instanceof LivingEntity enemy) {
            Byte l = leader.getPersistentDataContainer().get(leaderKey, PersistentDataType.BYTE);
            String o = leader.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
            if (l != null && l == 1 && o != null) {
                UUID ownerId = UUID.fromString(o);
                if (!enemy.getUniqueId().equals(ownerId)) {
                    ownerTarget.put(ownerId, enemy.getUniqueId());
                    syncSlaves(ownerId, enemy);
                    enemy.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 160, 2));
                    if (enemy instanceof Player tp) { tp.setFoodLevel(Math.max(0, tp.getFoodLevel() - 4)); tp.setSaturation(0f); }
                }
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
            case Main.TYPE_GOD -> applyGod(w, shooter, target, loc);
            case Main.TYPE_ULTIMATE -> {
                String mode = plugin.getUltMode(bow);
                if (Main.MODE_BOMBER.equals(mode)) applyBomber(w, shooter, loc);
                else if (Main.MODE_SHADOW.equals(mode)) applyShadow(w, shooter, target, loc);
                else applyGod(w, shooter, target, loc);
            }
            case Main.TYPE_COSMIC -> {
                if (Main.COSMIC_UNIVERSAL.equals(plugin.getCosmicMode(bow))) {
                    applyBomber(w, shooter, loc); applyShadow(w, shooter, target, loc); applyGod(w, shooter, target, loc);
                } else {
                    plugin.spawnCosmicDomain(shooter, loc);
                }
            }
        }
    }

    private void applyBomber(World w, Player shooter, Location loc) {
        Creeper c = (Creeper) w.spawnEntity(loc, EntityType.CREEPER);
        c.setPowered(true); w.createExplosion(loc, 5.0f, false, true, shooter); c.remove();
        for (int i = 0; i < 10; i++) {
            TNTPrimed tnt = (TNTPrimed) w.spawnEntity(loc.clone().add((rnd.nextDouble() - 0.5) * 3, 10.0, (rnd.nextDouble() - 0.5) * 3), EntityType.TNT);
            tnt.setFuseTicks(35); tnt.setSource(shooter);
        }
        w.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.8f);
        shooter.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 120, 1));
    }

    private void applyShadow(World w, Player owner, LivingEntity target, Location loc) {
        UUID ownerId = owner.getUniqueId();
        ownerTarget.put(ownerId, target.getUniqueId());
        Attribute hpAttr = attr("max_health"), atkAttr = attr("attack_damage");
        for (int i = 0; i < 4; i++) {
            boolean leader = (i == 0);
            WitherSkeleton ws = (WitherSkeleton) w.spawnEntity(loc.clone().add(i - 1.5, 0, 1), EntityType.WITHER_SKELETON);
            ws.setCustomName(leader ? ChatColor.GOLD + "Leader Slave" : ChatColor.DARK_PURPLE + "Shadow Slave");
            ws.setCustomNameVisible(true);
            ws.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, ownerId.toString());
            if (leader) { ws.getPersistentDataContainer().set(leaderKey, PersistentDataType.BYTE, (byte) 1); ownerToLeader.put(ownerId, ws.getUniqueId()); }
            if (hpAttr != null && ws.getAttribute(hpAttr) != null) { ws.getAttribute(hpAttr).setBaseValue(50.0); ws.setHealth(50.0); }
            if (atkAttr != null && ws.getAttribute(atkAttr) != null) ws.getAttribute(atkAttr).setBaseValue(50.0);
            EntityEquipment eq = ws.getEquipment();
            if (eq != null) {
                eq.setHelmet(new ItemStack(Material.NETHERITE_HELMET)); eq.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
                eq.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS)); eq.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
                eq.setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
            }
            ws.setTarget(target);
        }
        owner.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 100, 0));
    }

    private void applyGod(World w, Player shooter, LivingEntity target, Location loc) {
        PotionEffectType neg = NEGATIVE_EFFECTS.get(rnd.nextInt(NEGATIVE_EFFECTS.size()));
        target.addPotionEffect(new PotionEffect(neg, 160, 1));
        target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 50 * 20, 0));
        target.damage(target.getHealth() * 0.5, shooter);
        w.strikeLightning(loc);
        shooter.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 160, 2));
        shooter.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 160, 2));
    }

    private void syncSlaves(UUID ownerId, LivingEntity target) {
        String o = ownerId.toString();
        for (World w : Bukkit.getWorlds())
            for (WitherSkeleton ws : w.getEntitiesByClass(WitherSkeleton.class))
                if (o.equals(ws.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING))) ws.setTarget(target);
    }
}
