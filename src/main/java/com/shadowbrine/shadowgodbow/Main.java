package com.shadowbrine.shadowgodbow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public class Main extends JavaPlugin implements Listener {

    public static final int TYPE_BOMBER = 1;
    public static final int TYPE_SHADOW = 2;
    public static final int TYPE_GOD = 3;
    public static final int TYPE_ULTIMATE_GOD = 4;

    public static final int CMD_BOMBER = 1001;
    public static final int CMD_SHADOW = 1002;
    public static final int CMD_GOD = 1003;
    public static final int CMD_ULTIMATE_GOD = 1004;

    private NamespacedKey bowKey;
    private NamespacedKey bowTypeKey;
    private NamespacedKey bowRecipeKey;

    private final Map<UUID, Long> blinkCooldown = new HashMap<>();
    private final Map<UUID, Long> markedUntil = new HashMap<>();

    @Override
    public void onEnable() {
        bowKey = new NamespacedKey(this, "shadow_god_bow");
        bowTypeKey = new NamespacedKey(this, "bow_type");
        bowRecipeKey = new NamespacedKey(this, "ultimate_god_bow_recipe");

        Bukkit.getPluginManager().registerEvents(this, this);

        registerHardRecipe();

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.discoverRecipe(bowRecipeKey);
        }

        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    ItemStack item = player.getInventory().getItemInMainHand();
                    if (isShadowBow(item)) {
                        int type = getBowType(item);
                        long current = System.currentTimeMillis();
                        long cdLeft = blinkCooldown.getOrDefault(player.getUniqueId(), 0L);
                        long cdSeconds = cdLeft > current ? (cdLeft - current) / 1000 : 0;
                        player.sendActionBar(
                                getBowName(type).append(Component.text(" | Blink CD: " + cdSeconds + "s", NamedTextColor.YELLOW))
                        );
                    }
                }
            }
        }.runTaskTimer(this, 0L, 20L);

        getLogger().info("ShadowGodBow enabled!");
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        event.getPlayer().discoverRecipe(bowRecipeKey);
    }

    private void registerHardRecipe() {
        if (Bukkit.getRecipe(bowRecipeKey) != null) {
            Bukkit.removeRecipe(bowRecipeKey);
        }

        ShapedRecipe recipe = new ShapedRecipe(bowRecipeKey, createBow(TYPE_ULTIMATE_GOD));
        
