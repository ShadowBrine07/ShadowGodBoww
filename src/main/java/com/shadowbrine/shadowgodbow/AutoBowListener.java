package com.shadowbrine.shadowgodbow;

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
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AutoBowListener implements Listener {

    private final Main plugin;
    private final Map<UUID, Boolean> autoEnabled = new HashMap<>();
    private final Map<UUID, Long> lastShot = new HashMap<>();
    private final Map<UUID, BukkitTask> burstTasks = new HashMap<>();

    public AutoBowListener(Main plugin) {
        this.plugin = plugin;
    }

    public void cleanup() {
        for (BukkitTask task : burstTasks.values()) {
            if (task != null) task.cancel();
        }
        burstTasks.clear();
        autoEnabled.clear();
        lastShot.clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        String type = plugin.getBowType(event.getBow());
        if (type == null) return;

        if (event.getProjectile() instanceof Arrow arrow) {
            arrow.setCritical(true);
        }

        if (Main.TYPE_ULTIMATE.equals(type)
                && Main.ULTIMATE_MODE_AUTO_BOW.equals(plugin.getUltimateMode(event.getBow()))
                && autoEnabled.getOrDefault(player.getUniqueId(), false)) {
            startBurst(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack bow = player.getInventory().getItemInMainHand();
        if (!plugin.isUltimateBow(bow)) return;

        if (player.isSneaking()) {
            boolean next = !autoEnabled.getOrDefault(player.getUniqueId(), false);
            autoEnabled.put(player.getUniqueId(), next);
            player.sendActionBar(ChatColor.GOLD + "Auto Bow: " + (next ? ChatColor.GREEN + "ON" : ChatColor.RED + "OFF"));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, next ? 1.4f : 0.8f);
            event.setCancelled(true);
            return;
        }

        if (autoEnabled.getOrDefault(player.getUniqueId(), false)
                && Main.ULTIMATE_MODE_AUTO_BOW.equals(plugin.getUltimateMode(bow))) {
            long now = System.currentTimeMillis();
            if (now - lastShot.getOrDefault(player.getUniqueId(), 0L) < 250L) return;
            lastShot.put(player.getUniqueId(), now);
            fireAutoArrow(player);
        }
    }

    private void startBurst(Player player) {
        UUID id = player.getUniqueId();
        BukkitTask prev = burstTasks.remove(id);
        if (prev != null) prev.cancel();

        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int left = 3;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || left-- <= 0) {
                    BukkitTask t = burstTasks.remove(id);
                    if (t != null) t.cancel();
                    return;
                }
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (!plugin.isUltimateBow(hand)) {
                    BukkitTask t = burstTasks.remove(id);
                    if (t != null) t.cancel();
                    return;
                }
                fireAutoArrow(player);
            }
        }, 4L, 4L);

        burstTasks.put(id, task);
    }

    private void fireAutoArrow(Player player) {
        Arrow arrow = player.launchProjectile(Arrow.class);
        arrow.setVelocity(player.getLocation().getDirection().multiply(3.4));
        arrow.setCritical(true);
        arrow.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
        arrow.getPersistentDataContainer().set(plugin.getAutoBowArrowKey(), PersistentDataType.BYTE, (byte) 1);
        player.playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.9f, 1.2f);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        autoEnabled.remove(id);
        lastShot.remove(id);
        BukkitTask t = burstTasks.remove(id);
        if (t != null) t.cancel();
    }
}
