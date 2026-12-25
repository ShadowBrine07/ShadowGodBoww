package com.shadowbrine.shadowgodbow;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class AutoBowListener implements Listener {

    private final Main plugin;
    private final Map<UUID, Boolean> autoOn = new HashMap<>();
    private final Map<UUID, BukkitTask> tasks = new HashMap<>();

    public AutoBowListener(Main plugin) { this.plugin = plugin; }

    public void cleanup() {
        tasks.values().forEach(t -> { if (t != null) t.cancel(); });
        tasks.clear(); autoOn.clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        String type = plugin.getBowType(e.getBow());
        if (type == null) return;
        if (e.getProjectile() instanceof Arrow a) a.setCritical(true);
        if (Main.TYPE_ULTIMATE.equals(type) && autoOn.getOrDefault(p.getUniqueId(), false)) startBurst(p);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action act = e.getAction();
        if (act != Action.RIGHT_CLICK_AIR && act != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!plugin.isUltimate(p.getInventory().getItemInMainHand()) || !p.isSneaking()) return;
        boolean next = !autoOn.getOrDefault(p.getUniqueId(), false);
        autoOn.put(p.getUniqueId(), next);
        p.sendActionBar(ChatColor.GOLD + "Auto Bow: " + (next ? ChatColor.GREEN + "ON" : ChatColor.RED + "OFF"));
        e.setCancelled(true);
    }

    private void startBurst(Player p) {
        UUID id = p.getUniqueId();
        BukkitTask prev = tasks.remove(id);
        if (prev != null) prev.cancel();
        BukkitTask t = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int shots = 3;
            @Override public void run() {
                if (!p.isOnline() || p.isDead() || shots-- <= 0 || !plugin.isUltimate(p.getInventory().getItemInMainHand())) {
                    BukkitTask cur = tasks.remove(id); if (cur != null) cur.cancel(); return;
                }
                Arrow a = p.launchProjectile(Arrow.class);
                a.setVelocity(p.getLocation().getDirection().multiply(3.4));
                a.setCritical(true);
                a.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
                a.getPersistentDataContainer().set(plugin.getAutoKey(), PersistentDataType.BYTE, (byte) 1);
            }
        }, 4L, 4L);
        tasks.put(id, t);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        autoOn.remove(id);
        BukkitTask t = tasks.remove(id);
        if (t != null) t.cancel();
    }
}
