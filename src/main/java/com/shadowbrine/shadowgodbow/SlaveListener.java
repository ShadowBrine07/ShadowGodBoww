package com.shadowbrine.shadowgodbow;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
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
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class SlaveListener implements Listener {

    private static final long SUPER_BOOM_COOLDOWN_MS = 5L * 60L * 1000L;
    private static final long ABILITY_COOLDOWN_MS = 8_000L;
    private static final long DOMAIN_COOLDOWN_MS = 20_000L;
    private static final int DOMAIN_RADIUS = 25; // ~50x50 sphere

    private static final class DomainSphere {
        final UUID ownerId;
        final World world;
        final Location center;
        final Set<Long> shellBlocks = new HashSet<>();
        final long expiresAt;

        DomainSphere(UUID ownerId, World world, Location center, long expiresAt) {
            this.ownerId = ownerId;
            this.world = world;
            this.center = center;
            this.expiresAt = expiresAt;
        }
    }

    private final Main plugin;
    private final Map<UUID, Long> abilityCooldown = new HashMap<>();
    private final Map<UUID, Long> domainCooldown = new HashMap<>();
    private final Map<UUID, Long> superBoomCooldown = new HashMap<>();
    private final List<DomainSphere> activeDomains = new ArrayList<>();
    private final BukkitTask domainTask;

    public SlaveListener(Main plugin) {
        this.plugin = plugin;
        this.domainTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickDomains, 10L, 10L);
    }

    public void cleanupDomains() {
        if (domainTask != null) domainTask.cancel();
        for (DomainSphere d : activeDomains) {
            removeSphereBlocks(d);
        }
        activeDomains.clear();
    }

    private static long packBlock(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
    }

    private Attribute getMaxHealthAttribute() {
        Attribute attr = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("max_health"));
        if (attr != null) {
            return attr;
        }
        return Registry.ATTRIBUTE.get(NamespacedKey.minecraft("generic.max_health"));
    }

    @EventHandler
    public void onSneakLeftClick(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (!player.isSneaking()) return;

        ItemStack item = player.getInventory().getItemInMainHand();
        if (plugin.isUltimateBow(item)) {
            String next = Main.ULTIMATE_MODE_SUPER_BOOM.equals(plugin.getUltimateMode(item))
                    ? Main.ULTIMATE_MODE_AUTO_BOW
                    : Main.ULTIMATE_MODE_SUPER_BOOM;
            plugin.setUltimateMode(item, next);
            player.sendActionBar(ChatColor.LIGHT_PURPLE + "Ultimate Mode: " + ChatColor.WHITE + next);
        } else if (plugin.isCosmicBow(item)) {
            String next = Main.COSMIC_MODE_DOMAIN.equals(plugin.getCosmicMode(item))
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
        if (type == null || Main.TYPE_ULTIMATE.equals(type)) return;

        event.setCancelled(true);
        long now = System.currentTimeMillis();

        if (Main.TYPE_COSMIC.equals(type)) {
            long left = (domainCooldown.getOrDefault(player.getUniqueId(), 0L) + DOMAIN_COOLDOWN_MS) - now;
            if (left > 0L) {
                player.sendActionBar(ChatColor.AQUA + "Domain CD: " + (left / 1000L + 1) + "s");
                return;
            }
            domainCooldown.put(player.getUniqueId(), now);
            spawnCosmicDomain(player, player.getLocation());
            return;
        }

        long left = (abilityCooldown.getOrDefault(player.getUniqueId(), 0L) + ABILITY_COOLDOWN_MS) - now;
        if (left > 0L) {
            player.sendActionBar(ChatColor.YELLOW + "Ability CD: " + (left / 1000L + 1) + "s");
            return;
        }
        abilityCooldown.put(player.getUniqueId(), now);

        if (Main.TYPE_GOD.equals(type)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 240, 2));
            player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 240, 2));
            player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 240, 3));
            player.sendActionBar(ChatColor.GOLD + "Aegis Blessing Active!");
        }
    }

    private void spawnCosmicDomain(Player owner, Location center) {
        World world = center.getWorld();
        if (world == null) return;

        DomainSphere sphere = new DomainSphere(owner.getUniqueId(), world, center.clone(), System.currentTimeMillis() + 18_000L);
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();

        int rOuterSq = DOMAIN_RADIUS * DOMAIN_RADIUS;
        int rInnerSq = (DOMAIN_RADIUS - 1) * (DOMAIN_RADIUS - 1);

        for (int dx = -DOMAIN_RADIUS; dx <= DOMAIN_RADIUS; dx++) {
            for (int dy = -DOMAIN_RADIUS; dy <= DOMAIN_RADIUS; dy++) {
                for (int dz = -DOMAIN_RADIUS; dz <= DOMAIN_RADIUS; dz++) {
                    int distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq <= rOuterSq && distSq >= rInnerSq) {
                        Block b = world.getBlockAt(cx + dx, cy + dy, cz + dz);
                        if (b.getType() == Material.AIR) {
                            b.setType(Material.BLACK_CONCRETE, false);
                            sphere.shellBlocks.add(packBlock(b.getX(), b.getY(), b.getZ()));
                        }
                    }
                }
            }
        }

        activeDomains.add(sphere);
        applyOwnerGhostPass(owner, sphere);
        damageInsideDomain(owner, sphere);
        owner.sendActionBar(ChatColor.AQUA + "COSMIC 50x50 DOMAIN EXPANDED!");
    }

    private void damageInsideDomain(Player owner, DomainSphere sphere) {
        for (Entity entity : sphere.world.getNearbyEntities(sphere.center, DOMAIN_RADIUS, DOMAIN_RADIUS, DOMAIN_RADIUS)) {
            if (!(entity instanceof LivingEntity living)) continue;
            if (living.getUniqueId().equals(owner.getUniqueId())) continue;
            living.damage(45.0, owner);
            living.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 140, 3));
            living.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2));
        }
    }

    private void applyOwnerGhostPass(Player owner, DomainSphere sphere) {
        if (!owner.getWorld().equals(sphere.world)) return;
        Location pLoc = owner.getLocation();
        int px = pLoc.getBlockX();
        int py = pLoc.getBlockY();
        int pz = pLoc.getBlockZ();

        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    long key = packBlock(px + dx, py + dy, pz + dz);
                    if (sphere.shellBlocks.contains(key)) {
                        Block b = sphere.world.getBlockAt(px + dx, py + dy, pz + dz);
                        owner.sendBlockChange(b.getLocation(), Material.AIR.createBlockData());
                    }
                }
            }
        }
    }

    private void removeSphereBlocks(DomainSphere sphere) {
        int cx = sphere.center.getBlockX();
        int cy = sphere.center.getBlockY();
        int cz = sphere.center.getBlockZ();
        for (int dx = -DOMAIN_RADIUS; dx <= DOMAIN_RADIUS; dx++) {
            for (int dy = -DOMAIN_RADIUS; dy <= DOMAIN_RADIUS; dy++) {
                for (int dz = -DOMAIN_RADIUS; dz <= DOMAIN_RADIUS; dz++) {
                    if (sphere.shellBlocks.contains(packBlock(cx + dx, cy + dy, cz + dz))) {
                        Block b = sphere.world.getBlockAt(cx + dx, cy + dy, cz + dz);
                        if (b.getType() == Material.BLACK_CONCRETE) {
                            b.setType(Material.AIR, false);
                        }
                    }
                }
            }
        }
    }

    private void tickDomains() {
        long now = System.currentTimeMillis();
        Iterator<DomainSphere> it = activeDomains.iterator();
        while (it.hasNext()) {
            DomainSphere d = it.next();
            if (now >= d.expiresAt) {
                removeSphereBlocks(d);
                it.remove();
                continue;
            }
            Player owner = Bukkit.getPlayer(d.ownerId);
            if (owner != null && owner.isOnline()) {
                applyOwnerGhostPass(owner, d);
                damageInsideDomain(owner, d);
            }
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        for (DomainSphere d : activeDomains) {
            if (d.ownerId.equals(p.getUniqueId())) {
                applyOwnerGhostPass(p, d);
            }
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Block b = event.getBlock();
        if (b.getType() != Material.BLACK_CONCRETE) return;
        long key = packBlock(b.getX(), b.getY(), b.getZ());
        for (DomainSphere d : activeDomains) {
            if (d.world.equals(b.getWorld()) && d.shellBlocks.contains(key)) {
                event.setCancelled(true);
                event.getPlayer().sendActionBar(ChatColor.AQUA + "Cosmic Domain blocks cannot be broken!");
                return;
            }
        }
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> {
            if (b.getType() != Material.BLACK_CONCRETE) return false;
            long key = packBlock(b.getX(), b.getY(), b.getZ());
            for (DomainSphere d : activeDomains) {
                if (d.world.equals(b.getWorld()) && d.shellBlocks.contains(key)) return true;
            }
            return false;
        });
    }

    @EventHandler
    public void onArrowHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Arrow arrow)) return;
        if (!(arrow.getShooter() instanceof Player shooter)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;

        ItemStack bow = shooter.getInventory().getItemInMainHand();
        String type = plugin.getBowType(bow);
        if (type == null) return;

        Location loc = target.getLocation();
        World world = target.getWorld();

        switch (type) {
            case Main.TYPE_BOMBER -> applyBomberHit(world, shooter, loc);
            case Main.TYPE_SHADOW -> applyShadowHit(world, target, loc);
            case Main.TYPE_GOD -> applyGodHit(world, target, loc);
            case Main.TYPE_ULTIMATE -> {
                if (Main.ULTIMATE_MODE_SUPER_BOOM.equals(plugin.getUltimateMode(bow))) {
                    trySuperBoom(world, shooter, arrow, loc);
                }
            }
            case Main.TYPE_COSMIC -> {
                Vector pull = loc.toVector().subtract(shooter.getLocation().toVector()).normalize().multiply(-0.7);
                target.setVelocity(pull.setY(0.45));
                world.createExplosion(loc, 5.0f, false, true, shooter);
                target.damage(25.0, shooter);

                if (Main.COSMIC_MODE_UNIVERSAL.equals(plugin.getCosmicMode(bow))) {
                    applyBomberHit(world, shooter, loc);
                    applyShadowHit(world, target, loc);
                    applyGodHit(world, target, loc);
                    trySuperBoom(world, shooter, arrow, loc);
                }
            }
            default -> {
            }
        }
    }

    private void applyBomberHit(World world, Player shooter, Location loc) {
        Creeper creeper = (Creeper) world.spawnEntity(loc, EntityType.CREEPER);
        creeper.setPowered(true);
        world.createExplosion(loc, 4.0f, false, true, shooter);
        creeper.remove();

        for (int i = 0; i < 50; i++) {
            double ox = ((i % 7) - 3) * 0.6;
            double oz = ((i / 7) % 7 - 3) * 0.6;
            TNTPrimed tnt = (TNTPrimed) world.spawnEntity(loc.clone().add(ox, 1.5 + (i % 4) * 0.4, oz), EntityType.TNT);
            tnt.setFuseTicks(35 + (i % 10));
            tnt.setSource(shooter);
        }
    }

    private void applyShadowHit(World world, LivingEntity target, Location loc) {
        target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 140, 2));
        Attribute maxHealthAttr = getMaxHealthAttribute();

        for (int i = 0; i < 3; i++) {
            WitherSkeleton ws = (WitherSkeleton) world.spawnEntity(loc.clone().add(i - 1, 0, 0), EntityType.WITHER_SKELETON);
            ws.setCustomName(ChatColor.DARK_PURPLE + "Shadow Slave");
            ws.setCustomNameVisible(true);
            ws.setTarget(target);

            if (maxHealthAttr != null) {
                AttributeInstance maxHp = ws.getAttribute(maxHealthAttr);
                if (maxHp != null) {
                    maxHp.setBaseValue(100.0); // 50 hearts
                    ws.setHealth(100.0);
                }
            }

            EntityEquipment eq = ws.getEquipment();
            if (eq != null) {
                eq.setHelmet(new ItemStack(Material.NETHERITE_HELMET));
                eq.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
                eq.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS));
                eq.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
                eq.setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
            }
        }
    }

    private void applyGodHit(World world, LivingEntity target, Location loc) {
        world.strikeLightning(loc);
        target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 140, 0));
    }

    private void trySuperBoom(World world, Player shooter, Arrow arrow, Location loc) {
        if (arrow.getPersistentDataContainer().has(plugin.getAutoBowArrowKey(), PersistentDataType.BYTE)) return;

        long now = System.currentTimeMillis();
        UUID id = shooter.getUniqueId();
        long left = (superBoomCooldown.getOrDefault(id, 0L) + SUPER_BOOM_COOLDOWN_MS) - now;
        if (left > 0L) {
            long sec = (left + 999L) / 1000L;
            shooter.sendActionBar(ChatColor.YELLOW + "Super Boom CD: " + (sec / 60L) + "m " + (sec % 60L) + "s");
            return;
        }
        superBoomCooldown.put(id, now);
        world.createExplosion(loc, 6.0f, false, true, shooter);
    }
}
