package com.shadowbrine.shadowgodbow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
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
import org.bukkit.persistence.PersistentDataType;

import java.util.Map;
import java.util.UUID;

public class SlaveListener implements Listener {

    private final Main plugin;
    private final NamespacedKey slaveOwnerKey;
    private final NamespacedKey slaveTargetKey;
    private final Map<UUID, Long> markedUntil;

    public SlaveListener(Main plugin, NamespacedKey slaveOwnerKey, NamespacedKey slaveTargetKey, Map<UUID, Long> markedUntil) {
        this.plugin = plugin;
        this.slaveOwnerKey = slaveOwnerKey;
        this.slaveTargetKey = slaveTargetKey;
        this.markedUntil = markedUntil;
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
            if (atk != null) {
                atk.setBaseValue(10.0);
            }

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
    public void onSlaveDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof WitherSkeleton skeleton) {
            String targetUuid = skeleton.getPersistentDataContainer().get(slaveTargetKey, PersistentDataType.STRING);
            if (targetUuid != null) {
                if (!event.getEntity().getUniqueId().toString().equals(targetUuid)) {
                    event.setCancelled(true);
                    return;
                }
                event.setDamage(10.0);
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
                    event.set
                    
