package com.shadowbrine.shadowgodbow;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class AutoBowListener implements Listener {

    private final Main plugin;
    private final Set<UUID> autoBowEnabled = new HashSet<>();
    private final Map<UUID, Long> lastShot = new HashMap<>();
    private final BukkitTask hudTask;

    public AutoBowListener(Main plugin) {
        this.plugin = plugin;
        this.hudTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (plugin.isUltimateBow(hand)) {
                    String mode = plugin.getUltimateMode(hand);
                    boolean autoOn = autoBowEnabled.contains(player.getUniqueId());
                    if (Main.ULTIMATE_MODE_AUTO_BOW.equals(mode) && autoOn) {
                        player.sendActionBar(ChatColor.WHITE + "ULTIMATE: AUTO BOW [ON]");
                    } else {
                        player.sendActionBar(ChatColor.WHITE + "ULTIMATE: SUPER BOOM");
                    }
                } else if (plugin.isCosmicBow(hand)) {
                    String mode = plugin.getCosmicMode(hand);
                    player.sendActionBar(ChatColor.AQUA + "COSMIC MODE: " + ChatColor.WHITE + mode);
                }
            }
        }, 20L, 20L);
    }

    public void shutdown() {
        if (hudTask != null) {
            hudTask.cancel();
        }
    }

    @EventHandler
    public void onToggleAutoBow(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (!player.isSneaking()) return;

        ItemStack main = player.getInventory().getItemInMainHand();
        if (!plugin.isUltimateBow(main)) return;

        event.setCancelled(true);
        UUID id = player.getUniqueId();
        if (autoBowEnabled.contains(id)) {
            autoBowEnabled.remove(id);
            player.sendActionBar(ChatColor.WHITE + "ULTIMATE: AUTO BOW [OFF]");
        } else {
            plugin.setUltimateMode(main, Main.ULTIMATE_MODE_AUTO_BOW);
            autoBowEnabled.add(id);
            player.sendActionBar(ChatColor.WHITE + "ULTIMATE: AUTO BOW [ON]");
        }
    }

    @EventHandler
    public void onSneakRightClick(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (!player.isSneaking()) return;

        ItemStack main = player.getInventory().getItemInMainHand();
        if (!plugin.isUltimateBow(main)) return;
        if (!autoBowEnabled.contains(player.getUniqueId())) return;

        long now = System.currentTimeMillis();
        if (now - lastShot.getOrDefault(player.getUniqueId(), 0L) < 220L) return;
        lastShot.put(player.getUniqueId(), now);

        Arrow arrow = player.launchProjectile(Arrow.class);
        arrow.setVelocity(player.getLocation().getDirection().multiply(2.8));
        arrow.setCritical(true);
        arrow.getPersistentDataContainer().set(plugin.getAutoBowArrowKey(), PersistentDataType.BYTE, (byte) 1);
    }
}
