package com.shadowbrine.shadowgodbow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.EntityEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SlaveListener implements Listener {

    private static final long SUPER_BOOM_COOLDOWN_MS = 30000L;

    private final Main plugin;
    private final NamespacedKey bowKey;
    private final NamespacedKey bowTypeKey;
    private final NamespacedKey slaveOwnerKey;
    private final NamespacedKey slaveTargetKey;
    private final Map<UUID, Long> markedUntil;
    private final Map<UUID, Long> superBoomCooldown = new HashMap<>();

    public SlaveListener(
            Main plugin,
            NamespacedKey bowKey,
            NamespacedKey bowTypeKey,
            NamespacedKey slaveOwnerKey,
            NamespacedKey slaveTargetKey,
            Map<UUID, Long> markedUntil
    ) {
        this.plugin = plugin;
        this.bowKey = bowKey;
        this.bowTypeKey = bowTypeKey;
        this.slaveOwnerKey = slaveOwnerKey;
        this.slaveTargetKey = slaveTargetKey;
        this.markedUntil = markedUntil;
    }

    public long getRemainingCooldownSeconds(UUID playerId, long now) {
        long left = superBoomCooldown.getOrDefault(playerId, 0L);
        return left > now ? (left - now) / 1000 : 0;
    }

    public void applyGodBlessing(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 1));
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 120, 1));
        player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 1));
        player.getWorld().spawnParticle(Particle.END_ROD, player.getLocation().add(0, 1, 0), 25, 0.6, 0.8, 0.6, 0.05);
    }

    public void triggerSuperBoom(Player shooter, Location center) {
        long now = System.currentTimeMillis();
        if (now < superBoomCooldown.getOrDefault(shooter.getUniqueId(), 0L)) {
            long left = (superBoomCooldown.get(shooter.getUniqueId()) - now) / 1000;
            shooter.sendActionBar(Component.text("Super Boom on cooldown: " + left + "s", NamedTextColor.RED));
            return;
        }
        superBoomCooldown.put(shooter.getUniqueId(), now + SUPER_BOOM_COOLDOWN_MS);

        World world = center.getWorld();
        if (world == null) return;

        world.strikeLightningEffect(center);
        world.createExplosion(center, 12.0F, true, true);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 12, 12, 6, 12, 0.2);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 4.0F, 0.6F);

        for (Player target : world.getPlayers()) {
            Location tLoc = target.getLocation();
            double dx = Math.abs(tLoc.getX() - center.getX());
            double dz = Math.abs(tLoc.getZ() - center.getZ());
            double dy = center.getY() - tLoc.getY();
            if (dx <= 50.0 && dz <= 50.0 && dy >= -10.0 && dy <= 50.0) {
                breakPlayerArmor(target);
                popTotemOrKill(target, shooter);
            }
        }

        final int minX = center.getBlockX() - 50;
        final int maxX = center.getBlockX() + 50;
        final int minZ = center.getBlockZ() - 50;
        final int maxZ = center.getBlockZ() + 50;
        final int surfaceY = world.getHighestBlockYAt(center.getBlockX(), center.getBlockZ());
        final int topY = Math.max(center.getBlockY(), surfaceY);

        new BukkitRunnable() {
            int x = minX;

            @Override
            public void run() {
                int slices = 0;
                while (x <= maxX && slices < 4) {
                    for (int z = minZ; z <= maxZ; z++) {
                        int columnTop = Math.max(topY, world.getHighestBlockYAt(x, z));
                        int columnBottom = Math.max(world.getMinHeight(), columnTop - 50);
                        for (int y = columnTop; y >= columnBottom; y--) {
                            Block b = world.getBlockAt(x, y, z);
                            Material mat = b.getType();
                            if (mat != Material.AIR && mat != Material.BEDROCK && mat != Material.BARRIER) {
                                b.setType(Material.AIR, false);
                            }
                        }
                    }
                    x++;
                    slices++;
                }
                if (x > maxX) cancel();
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void breakPlayerArmor(Player player) {
        ItemStack[] armor = player.getInventory().getArmorContents();
        for (int i = 0; i < armor.length; i++) {
            ItemStack piece = armor[i];
            if (piece != null && piece.getType() != Material.AIR) {
                ItemMeta meta = piece.getItemMeta();
                if (meta instanceof Damageable damageable) {
                    damageable.setDamage(piece.getType().getMaxDurability());
                    piece.setItemMeta(meta);
                }
                armor[i] = null;
            }
        }
        player.getInventory().setArmorContents(armor);
    }

    private void popTotemOrKill(Player target, Player damager) {
        boolean hasTotemMain = target.getInventory().getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING;
        boolean hasTotemOff = target.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING;

        if (hasTotemMain) {
            ItemStack main = target.getInventory().getItemInMainHand();
            main.setAmount(main.getAmount() - 1);
            target.playEffect(EntityEffect.TOTEM_RESURRECT);
            target.setHealth(Math.min(target.getMaxHealth(), 4.0));
        } else if (hasTotemOff) {
            ItemStack off = target.getInventory().getItemInOffHand();
            off.setAmount(off.getAmount() - 1);
            target.playEffect(EntityEffect.TOTEM_RESURRECT);
            target.setHealth(Math.min(target.getMaxHealth(), 4.0));
        } else {
            target.damage(9999.0, damager);
        }
    }

    public void spawnSlaveWitherSkeletons(Player owner, Player target, int count) {
        World world = target.getWorld();
        for (int i = 0; i < count; i++) {
            Location spawnLoc = target.getLocation().clone().add(
                    Math.cos(i * (2 * Math.PI / count)) * 2.0,
                    0,
                    Math.sin(i * (2 * Math.PI / count)) * 2.0
            );
            WitherSkeleton skeleton = (WitherSkeleton) world.spawnEntity(spawnLoc, EntityType.WITHER_SKELETON);
            skeleton.customName(Component.text("Slave", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD));
            skeleton.setCustomNameVisible(true);

            AttributeInstance maxHp = skeleton.getAttribute(Attribute.MAX_HEALTH);
            if (maxHp != null) {
                maxHp.setBaseValue(100.0);
                skeleton.setHealth(100.0);
            }

            AttributeInstance atk = skeleton.getAttribute(Attribute.ATTACK_DAMAGE);
            if (atk != null) atk.setBaseValue(10.0);

            EntityEquipment eq = skeleton.getEquipment();
            if (eq != null) {
                eq.setHelmet(new ItemStack(Material.DIAMOND_HELMET));
                eq.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
                eq.setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));
                eq.setBoots(new ItemStack(Material.DIAMOND_BOOTS));
                eq.setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
                eq.setHelmetDropChance(0.0F);
                eq.setChestplateDropChance(0.0F);
                eq.setLeggingsDropChance(0.0F);
                eq.setBootsDropChance(0.0F);
                eq.setItemInMainHandDropChance(0.0F);
            }

            skeleton.getPersistentDataContainer().set(slaveOwnerKey, PersistentDataType.STRING, owner.getUniqueId().toString());
            skeleton.getPersistentDataContainer().set(slaveTargetKey, PersistentDataType.STRING, target.getUniqueId().toString());
            skeleton.setTarget(target);
        }
    }

    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof WitherSkeleton skeleton) {
            String targetUuid = skeleton.getPersistentDataContainer().get(slaveTargetKey, PersistentDataType.STRING);
            if (targetUuid != null) {
                if (!event.getEntity().getUniqueId().toString().equals(targetUuid)) {
                    event.setCancelled(true);
                    return;
                }
                event.setDamage(10.0);
                return;
            }
        }

        if (event.getDamager() instanceof Arrow arrow && arrow.getPersistentDataContainer().has(bowKey, PersistentDataType.BYTE)) {
            if (arrow.getShooter() instanceof Player player) {
                ItemStack bow = player.getInventory().getItemInMainHand();
                if (!plugin.isShadowBow(bow)) return;

                int type = plugin.getBowType(bow);
                if (type == Main.TYPE_SHADOW) {
                    event.setDamage(event.getDamage() * 1.5);
                    if (event.getEntity() instanceof LivingEntity living) {
                        living.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 2));
                        if (living instanceof Player targetPlayer) {
                            spawnSlaveWitherSkeletons(player, targetPlayer, 5);
                        }
                    }
                    markedUntil.put(event.getEntity().getUniqueId(), System.currentTimeMillis() + 4000L);
                } else if (type == Main.TYPE_ULTIMATE_GOD) {
                    event.setDamage(event.getDamage() * 1.75);
                    if (event.getEntity() instanceof LivingEntity living) {
                        living.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 2));
                    }
                    markedUntil.put(event.getEntity().getUniqueId(), System.currentTimeMillis() + 4000L);
                } else if (type == Main.TYPE_GOD) {
                    event.setDamage(event.getDamage() * 1.45);
                    if (event.getEntity() instanceof LivingEntity living) {
                        living.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0));
                    }
                    applyGodBlessing(player);
                }
            }
        }
    }

    @EventHandler
    public void onSlaveTarget(EntityTargetLivingEntityEvent event) {
        Entity entity = event.getEntity();
        if (entity instanceof WitherSkeleton skeleton) {
            String targetUuid = skeleton.getPersistentDataContainer().get(slaveTargetKey, PersistentDataType.STRING);
            if (targetUuid != null) {
                LivingEntity target = event.getTarget();
                if (target == null || !target.getUniqueId().toString().equals(targetUuid)) {
                    event.setCancelled(true);
                    Player assigned = Bukkit.getPlayer(UUID.fromString(targetUuid));
                    if (assigned != null && assigned.isOnline() && !assigned.isDead()) {
                        skeleton.setTarget(assigned);
                    }
                }
            }
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        Long until = markedUntil.get(event.getEntity().getUniqueId());
        if (until != null && System.currentTimeMillis() < until) {
            event.setDroppedExp(event.getDroppedExp() * 2);
        }
        markedUntil.remove(event.getEntity().getUniqueId());
    }
}
