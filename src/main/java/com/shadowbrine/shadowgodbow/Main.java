package com.shadowbrine.shadowgodbow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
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
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.Damageable;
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

    private static final long SUPER_BOOM_COOLDOWN_MS = 30000L;
    private static final long TNT_BARRAGE_COOLDOWN_MS = 10000L;

    private NamespacedKey bowKey;
    private NamespacedKey bowTypeKey;
    private NamespacedKey slaveOwnerKey;
    private NamespacedKey slaveTargetKey;

    private NamespacedKey shadowRecipeKey;
    private NamespacedKey bomberRecipeKey;
    private NamespacedKey godRecipeKey;
    private NamespacedKey ultimateGodRecipeKey;

    private final Map<UUID, Long> superBoomCooldown = new HashMap<>();
    private final Map<UUID, Long> tntCooldown = new HashMap<>();
    private final Map<UUID, Long> markedUntil = new HashMap<>();

    @Override
    public void onEnable() {
        bowKey = new NamespacedKey(this, "shadow_god_bow");
        bowTypeKey = new NamespacedKey(this, "bow_type");
        slaveOwnerKey = new NamespacedKey(this, "slave_owner");
        slaveTargetKey = new NamespacedKey(this, "slave_target");

        shadowRecipeKey = new NamespacedKey(this, "shadow_bow_recipe");
        bomberRecipeKey = new NamespacedKey(this, "bomber_bow_recipe");
        godRecipeKey = new NamespacedKey(this, "god_bow_recipe");
        ultimateGodRecipeKey = new NamespacedKey(this, "ultimate_god_bow_recipe");

        Bukkit.getPluginManager().registerEvents(this, this);
        registerRecipes();

        for (Player player : Bukkit.getOnlinePlayers()) {
            discoverAllRecipes(player);
        }

        new BukkitRunnable() {
            @Override
            public void run() {
                long current = System.currentTimeMillis();
                for (Player player : Bukkit.getOnlinePlayers()) {
                    ItemStack item = player.getInventory().getItemInMainHand();
                    if (isShadowBow(item)) {
                        int type = getBowType(item);
                        Component bar = getBowName(type);

                        if (type == TYPE_ULTIMATE_GOD) {
                            long boomLeft = superBoomCooldown.getOrDefault(player.getUniqueId(), 0L);
                            long boomSec = boomLeft > current ? (boomLeft - current) / 1000 : 0;
                            bar = bar.append(Component.text(" | Super Boom CD: " + boomSec + "s", NamedTextColor.RED));
                        }
                        player.sendActionBar(bar);
                    }
                }
            }
        }.runTaskTimer(this, 0L, 20L);

        getLogger().info("ShadowGodBow enabled!");
    }

    private void discoverAllRecipes(Player player) {
        player.discoverRecipe(shadowRecipeKey);
        player.discoverRecipe(bomberRecipeKey);
        player.discoverRecipe(godRecipeKey);
        player.discoverRecipe(ultimateGodRecipeKey);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        discoverAllRecipes(event.getPlayer());
    }

    private void removeIfExists(NamespacedKey key) {
        if (Bukkit.getRecipe(key) != null) {
            Bukkit.removeRecipe(key);
        }
    }

    private void registerRecipes() {
        removeIfExists(shadowRecipeKey);
        removeIfExists(bomberRecipeKey);
        removeIfExists(godRecipeKey);
        removeIfExists(ultimateGodRecipeKey);

        // 1. Shadow Bow
        ShapedRecipe shadowRecipe = new ShapedRecipe(shadowRecipeKey, createBow(TYPE_SHADOW));
        shadowRecipe.shape(
                "OGO",
                "GBG",
                "NGN"
        );
        shadowRecipe.setIngredient('O', Material.OBSIDIAN);
        shadowRecipe.setIngredient('G', Material.ENCHANTED_GOLDEN_APPLE);
        shadowRecipe.setIngredient('B', Material.BOW);
        shadowRecipe.setIngredient('N', Material.NETHERITE_BLOCK);
        shadowRecipe.setCategory(Crafting
                                 
