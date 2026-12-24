package com.shadowbrine.shadowgodbow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class AutoBowListener implements Listener {

    private static final int[] WHITE_SHADE_FRAMES = {
            0xFFFFFF, 0xF2F2F2, 0xE6E6E6, 0xD9D9D9, 0xE6E6E6, 0xF2F2F2
    };

    private final Main plugin;
    private final Set<UUID> autoModeEnabled = new HashSet<>();
    private final Map<UUID, BukkitTask> activeTasks = new HashMap<>();
    private final Map<UUID, Long> lastShotMs = new HashMap<>();
    private int animTick = 0;

    public AutoBowListener(Main plugin) {
        this.plugin = plugin;
        startActionBarAnimator();
    }

    public Component getAnimatedUltimateName() {
        String text = "Ultimate God Bow";
        Component out = Component.empty();
        for (int i = 0; i < text.length(); i++) {
            int color = WHITE_SHADE_FRAMES[(i + animTick) % WHITE_SHADE_FRAMES.length];
            out = out.append(
                    Component.text(String.valueOf(text.charAt(i)), TextColor.color(color), TextDecoration.BOLD)
            );
        }
        return out;
    }

    private void startActionBarAnimator() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            animTick++;
            for (Player player : Bukkit.getOnlinePlayers()) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (plugin.isShadowBow(hand) && plugin.getBowType(hand) == Main.TYPE_ULTIMATE_GOD) {
                    String mode = autoModeEnabled.contains(player.getUniqueId()) ? "AUTO: ON" : "AUTO: OFF";
                    Component bar = getAnimatedUltimateName()
                            .append(Component.text(" | " + mode, TextColor.color(0xEAEAEA)));
                    player.sendActionBar(bar);
                }
            }
        }, 0L, 4L);
    }

    @EventHandler
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        ItemStack main = event.getMainHandItem();
        if (!plugin.isShadowBow(main) || plugin.getBowType(main) != Main.TYPE_ULTIMATE_GOD) return;

        if (player.isSneaking()) {
            event.setCancelled(true);
            UUID id = player.getUniqueId();
            if (autoModeEnabled.contains(id)) {
                autoModeEnabled.remove(id);
                stopAutoFire(id);
                player.sendActionBar(getAnimatedUltimateName().append(Component.text(" | AUTO OFF", TextColor.color(0xCCCCCC))));
            } else {
                autoModeEnabled.add(id);
                player.sendActionBar(getAnimatedUltimateName().append(Component.text(" | AUTO ON (Hold & Sneak)", TextColor.color(0xFFFFFF))));
            }
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!event.getAction().isRightClick()) return;

        ItemStack item = event.getItem();
        if (!plugin.isShadowBow(item) || plugin.getBowType(item) != Main.TYPE_ULTIMATE_GOD) return;

        UUID id = player.getUniqueId();
        if (autoModeEnabled.contains(id) && player.isSneaking()) {
            ensureAutoFire(player);
        }
    }

    @EventHandler
    public void onToggleSneak(PlayerToggleSneakEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();

        if (!event.isSneaking()) {
            stopAutoFire(id);
            return;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (plugin.isShadowBow(hand) && plugin.getBowType(hand) == Main.TYPE_ULTIMATE_GOD && autoModeEnabled.contains(id)) {
            ensureAutoFire(player);
        }
    }

    private void ensureAutoFire(Player player) {
        UUID id = player.getUniqueId();
        if (activeTasks.containsKey(id)) return;

        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline() || player.isDead() || !player.isSneaking() || !autoModeEnabled.contains(id)) {
                stopAutoFire(id);
                return;
            }

            ItemStack bow = player.getInventory().getItemInMainHand();
            if (!plugin.isShadowBow(bow) || plugin.getBowType(bow) != Main.TYPE_ULTIMATE_GOD) {
                stopAutoFire(id);
                return;
            }

            boolean hasInfinity = hasInfinity(bow);
            long now = System.currentTimeMillis();
            if (!hasInfinity && now - lastShotMs.getOrDefault(id, 0L) < 250L) {
                return;
            }

            if (!hasInfinity && !consumeOneArrow(player)) {
                stopAutoFire(id);
                return;
            }

            lastShotMs.put(id, now);
            Arrow arrow = player.launchProjectile(Arrow.class, player.getLocation().getDirection().multiply(3.0));
            arrow.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
            arrow.setCritical(true);
            player.playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1.0F, 1.2F);
        }, 0L, 2L);

        activeTasks.put(id, task);
    }

    private boolean hasInfinity(ItemStack bow) {
        ItemMeta meta = bow.getItemMeta();
        return meta != null && meta.hasEnchant(Enchantment.INFINITY);
    }

    private boolean consumeOneArrow(Player player) {
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack != null && stack.getType() == Material.ARROW && stack.getAmount() > 0) {
                stack.setAmount(stack.getAmount() - 1);
                return true;
            }
        }
        return false;
    }

    private void stopAutoFire(UUID id) {
        BukkitTask task = activeTasks.remove(id);
        if (task != null) {
            task.cancel();
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        autoModeEnabled.remove(id);
        lastShotMs.remove(id);
        stopAutoFire(id);
    }
}
