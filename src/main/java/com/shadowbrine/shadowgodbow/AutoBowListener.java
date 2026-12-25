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
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AutoBowListener implements Listener {

    private final Main plugin;
    private final Map<UUID, Boolean> autoEnabled = new HashMap<>();
    private final Map<UUID, BukkitTask> holdTasks = new HashMap<>();

    public AutoBowListener(Main plugin) {
        this.plugin = plugin;
    }

    public void cleanup() {
        for (BukkitTask t : holdTasks.values()) {
            if (t != null) t.cancel();
        }
        holdTasks.clear();
        autoEnabled.clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        String type = plugin.getBowType(e.getBow());
        if (type == null) return;
        if (e.getProjectile() instanceof Arrow a) {
            a.setCritical(true);
        }
        if (Main.TYPE_ULTIMATE.equals(type) && autoEnabled.getOrDefault(p.getUniqueId(), true)) {
            startConstantFire(p);
        }
    }

    @EventHandler
    public void onToggleSneak(PlayerToggleSneakEvent e) {
        Player p = e.getPlayer();
        if (e.isSneaking()) {
            if (plugin.isUltimate(p.getInventory().getItemInMainHand())
                    && autoEnabled.getOrDefault(p.getUniqueId(), true)) {
                startConstantFire(p);
            }
        } else {
            stopConstantFire(p.getUniqueId());
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action act = e.getAction();
        if (act != Action.RIGHT_CLICK_AIR && act != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!plugin.isUltimate(p.getInventory().getItemInMainHand()) || !p.isSneaking()) return;

        boolean next = !autoEnabled.getOrDefault(p.getUniqueId(), true);
        autoEnabled.put(p.getUniqueId(), next);
        p.sendActionBar(ChatColor.GOLD + "Auto Bow: " + (next ? ChatColor.GREEN + "ON" : ChatColor.RED + "OFF"));
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, next ? 1.4f : 0.8f);
        if (next) startConstantFire(p);
        else stopConstantFire(p.getUniqueId());
        e.setCancelled(true);
    }

    private void startConstantFire(Player p) {
        UUID id = p.getUniqueId();
        if (holdTasks.containsKey(id)) return;

        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || p.isDead() || !p.isSneaking()
                    || !plugin.isUltimate(p.getInventory().getItemInMainHand())
                    || !autoEnabled.getOrDefault(id, true)) {
                stopConstantFire(id);
                return;
            }
            fireArrow(p);
        }, 0L, 3L);
        holdTasks.put(id, task);
    }

    private void stopConstantFire(UUID id) {
        BukkitTask t = holdTasks.remove(id);
        if (t != null) t.cancel();
    }

    private void fireArrow(Player p) {
        Arrow a = p.launchProjectile(Arrow.class);
        a.setVelocity(p.getLocation().getDirection().multiply(3.6));
        a.setCritical(true);
        a.setDamage(12.0);
        a.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
        a.getPersistentDataContainer().set(plugin.getAutoKey(), PersistentDataType.BYTE, (byte) 1);
        p.playSound(p.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.7f, 1.3f);
    }

    @EventHandler
    public void onSlotChange(PlayerItemHeldEvent e) {
        stopConstantFire(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        stopConstantFire(id);
        autoEnabled.remove(id);
    }
}
