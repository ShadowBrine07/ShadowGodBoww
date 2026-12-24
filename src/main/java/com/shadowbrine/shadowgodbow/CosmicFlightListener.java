package com.shadowbrine.shadowgodbow;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class CosmicFlightListener implements Listener {

    private static final long FLIGHT_BOOST_COOLDOWN_MS = 1_500L;

    private final Main plugin;
    private final Set<UUID> cosmicFlightActive = new HashSet<>();
    private final Set<UUID> grantedAllowFlight = new HashSet<>();
    private final Map<UUID, Long> lastBoost = new HashMap<>();
    private final BukkitTask task;

    public CosmicFlightListener(Main plugin) {
        this.plugin = plugin;
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickPlayers, 5L, 5L);
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
        }
        for (UUID id : grantedAllowFlight) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()
                    && p.getGameMode() != GameMode.CREATIVE
                    && p.getGameMode() != GameMode.SPECTATOR) {
                p.setFlying(false);
                p.setAllowFlight(false);
            }
        }
        cosmicFlightActive.clear();
        grantedAllowFlight.clear();
    }

    private boolean holdsCosmicBow(Player player) {
        ItemStack main = player.getInventory().getItemInMainHand();
        ItemStack off = player.getInventory().getItemInOffHand();
        return plugin.isCosmicBow(main) || plugin.isCosmicBow(off);
    }

    private void tickPlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            GameMode gm = player.getGameMode();
            if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) {
                grantedAllowFlight.remove(id);
                cosmicFlightActive.remove(id);
                continue;
            }

            boolean holding = holdsCosmicBow(player);
            if (holding) {
                if (!player.getAllowFlight()) {
                    player.setAllowFlight(true);
                    grantedAllowFlight.add(id);
                }

                if (cosmicFlightActive.contains(id)) {
                    player.getWorld().spawnParticle(
                            Particle.END_ROD,
                            player.getLocation().add(0, 0.1, 0),
                            3,
                            0.2,
                            0.05,
                            0.2,
                            0.01
                    );
                }
            } else if (grantedAllowFlight.remove(id)) {
                cosmicFlightActive.remove(id);
                player.setFlying(false);
                player.setAllowFlight(false);
            }
        }
    }

    @EventHandler
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();
        GameMode gm = player.getGameMode();
        if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) return;

        if (!holdsCosmicBow(player)) return;

        event.setCancelled(true);

        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        if (now - lastBoost.getOrDefault(id, 0L) < FLIGHT_BOOST_COOLDOWN_MS) return;
        lastBoost.put(id, now);

        cosmicFlightActive.add(id);
        grantedAllowFlight.add(id);
        player.setAllowFlight(true);
        player.setFlying(true);

        Vector boost = player.getLocation().getDirection().normalize().multiply(0.85);
        boost.setY(Math.max(0.75, boost.getY() + 0.45));
        player.setVelocity(boost);

        player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 1.0f, 1.3f);
        player.sendActionBar(ChatColor.AQUA + "COSMIC FLIGHT: " + ChatColor.WHITE + "ACTIVE (Sneak to land)");
    }

    @EventHandler
    public void onSneakLand(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) return;
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();

        if (cosmicFlightActive.remove(id)) {
            player.setFlying(false);
            player.sendActionBar(ChatColor.AQUA + "COSMIC FLIGHT: " + ChatColor.WHITE + "LANDED");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        cosmicFlightActive.remove(id);
        grantedAllowFlight.remove(id);
        lastBoost.remove(id);
    }
}
