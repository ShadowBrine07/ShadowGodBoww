package com.shadowbrine07.shadowgodbow;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AutoBowListener implements Listener {

    private final JavaPlugin plugin;
    private final ShadowGodBowManager manager;

    private final Map<UUID, Boolean> autoModeEnabled = new HashMap<>();
    private final Map<UUID, Long> lastShotMillis = new HashMap<>();
    private final Map<UUID, BukkitTask> burstTasks = new HashMap<>();

    public AutoBowListener(JavaPlugin plugin, ShadowGodBowManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public void clearState() {
        for (BukkitTask task : burstTasks.values()) {
            if (task != null) {
                task.cancel();
            }
        }
        burstTasks.clear();
        autoModeEnabled.clear();
        lastShotMillis.clear();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBowShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        ItemStack bow = event.getBow();
        String bowType = manager.getBowType(bow);
        if (bowType == null) {
            return;
        }

        if (event.getProjectile() instanceof Arrow arrow) {
            arrow.setCritical(true);
            manager.tagArrow(arrow, bowType);
        }

        if ("ultimate".equals(bowType) && autoModeEnabled.getOrDefault(player.getUniqueId(), false)) {
            startBurstFire(player, bowType);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        String bowType = manager.getBowType(mainHand);
        if (bowType == null) {
            return;
        }

        if ("ultimate".equals(bowType) && player.isSneaking()) {
            boolean nextState = !autoModeEnabled.getOrDefault(player.getUniqueId(), false);
            autoModeEnabled.put(player.getUniqueId(), nextState);
            player.sendMessage(ChatColor.GOLD + "[Ultimate Bow] Auto Bow mode: "
                    + (nextState ? ChatColor.GREEN + "ENABLED" : ChatColor.RED + "DISABLED"));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, nextState ? 1.4f : 0.8f);
            event.setCancelled(true);
            return;
        }

        if ("ultimate".equals(bowType) && autoModeEnabled.getOrDefault(player.getUniqueId(), false)) {
            long now = System.currentTimeMillis();
            long last = lastShotMillis.getOrDefault(player.getUniqueId(), 0L);
            if (now - last < 250L) {
                return;
            }
            lastShotMillis.put(player.getUniqueId(), now);
            fireSingleArrow(player, bowType);
        }
    }

    private void startBurstFire(Player player, String bowType) {
        UUID uuid = player.getUniqueId();
        BukkitTask existing = burstTasks.remove(uuid);
        if (existing != null) {
            existing.cancel();
        }

        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int shotsLeft = 3;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || shotsLeft <= 0) {
                    BukkitTask t = burstTasks.remove(uuid);
                    if (t != null) {
                        t.cancel();
                    }
                    return;
                }
                String currentType = manager.getBowType(player.getInventory().getItemInMainHand());
                if (!"ultimate".equals(currentType)) {
                    BukkitTask t = burstTasks.remove(uuid);
                    if (t != null) {
                        t.cancel();
                    }
                    return;
                }
                fireSingleArrow(player, bowType);
                shotsLeft--;
            }
        }, 4L, 4L);

        burstTasks.put(uuid, task);
    }

    private void fireSingleArrow(Player player, String bowType) {
        Arrow arrow = player.launchProjectile(Arrow.class);
        arrow.setVelocity(player.getLocation().getDirection().multiply(3.4));
        arrow.setCritical(true);
        arrow.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
        manager.tagArrow(arrow, bowType);
        player.playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.9f, 1.2f);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        autoModeEnabled.remove(uuid);
        lastShotMillis.remove(uuid);
        BukkitTask task = burstTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }
}
