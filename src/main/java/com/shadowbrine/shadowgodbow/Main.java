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
import org.bukkit.entity.LivingEntity;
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
        recipe.shape(
                "ESE",
                "CBC",
                "DHD"
        );
        recipe.setIngredient('E', Material.ECHO_SHARD);
        recipe.setIngredient('S', Material.NETHER_STAR);
        recipe.setIngredient('C', Material.END_CRYSTAL);
        recipe.setIngredient('B', Material.BOW);
        recipe.setIngredient('D', Material.DIAMOND_BLOCK);
        recipe.setIngredient('H', Material.HEART_OF_THE_SEA);

        recipe.setCategory(CraftingBookCategory.EQUIPMENT);

        Bukkit.addRecipe(recipe);
    }

    private Component getBowName(int type) {
        return switch (type) {
            case TYPE_BOMBER -> Component.text("Bomber Bow", NamedTextColor.RED, TextDecoration.BOLD);
            case TYPE_SHADOW -> Component.text("Shadow", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD)
                    .append(Component.text(" Bow", TextColor.color(0x1A1A1A), TextDecoration.BOLD));
            case TYPE_GOD -> Component.text("God Bow", NamedTextColor.GOLD, TextDecoration.BOLD);
            default -> Component.text("Ultimate God Bow", NamedTextColor.WHITE, TextDecoration.BOLD);
        };
    }

    private int getCustomModelData(int type) {
        return switch (type) {
            case TYPE_BOMBER -> CMD_BOMBER;
            case TYPE_SHADOW -> CMD_SHADOW;
            case TYPE_GOD -> CMD_GOD;
            default -> CMD_ULTIMATE_GOD;
        };
    }

    public ItemStack createBow(int type) {
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();

        meta.displayName(getBowName(type));
        meta.lore(List.of(
                Component.text("Shift + Left Click: Switch Bow Type", NamedTextColor.GRAY),
                Component.text("Shift + Right Click: Umbra Blink", NamedTextColor.GRAY)
        ));
        meta.setUnbreakable(true);
        meta.setCustomModelData(getCustomModelData(type));

        if (type == TYPE_ULTIMATE_GOD) {
            meta.addEnchant(Enchantment.POWER, 5, true);
            meta.addEnchant(Enchantment.FLAME, 1, true);
            meta.addEnchant(Enchantment.INFINITY, 1, true);
        }

        meta.getPersistentDataContainer().set(bowKey, PersistentDataType.BYTE, (byte) 1);
        meta.getPersistentDataContainer().set(bowTypeKey, PersistentDataType.INTEGER, type);

        bow.setItemMeta(meta);
        return bow;
    }

    private boolean isShadowBow(ItemStack item) {
        if (item == null || item.getType() != Material.BOW) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        Byte val = meta.getPersistentDataContainer().get(bowKey, PersistentDataType.BYTE);
        return val != null && val == 1;
    }

    private int getBowType(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return TYPE_ULTIMATE_GOD;
        return meta.getPersistentDataContainer().getOrDefault(bowTypeKey, PersistentDataType.INTEGER, TYPE_ULTIMATE_GOD);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (!isShadowBow(item)) return;

        int type = getBowType(item);

        if (player.isSneaking() && event.getAction().isLeftClick()) {
            event.setCancelled(true);
            int nextType = switch (type) {
                case TYPE_BOMBER -> TYPE_SHADOW;
                case TYPE_SHADOW -> TYPE_GOD;
                case TYPE_GOD -> TYPE_ULTIMATE_GOD;
                default -> TYPE_BOMBER;
            };
            player.getInventory().setItemInMainHand(createBow(nextType));
        } else if (player.isSneaking() && event.getAction().isRightClick()) {
            event.setCancelled(true);
            if (type == TYPE_BOMBER) return;

            long now = System.currentTimeMillis();
            if (now < blinkCooldown.getOrDefault(player.getUniqueId(), 0L)) return;

            double distance = switch (type) {
                case TYPE_SHADOW -> 8.0;
                case TYPE_GOD -> 10.0;
                default -> 12.0;
            };

            Vector dir = player.getLocation().getDirection().normalize().multiply(distance);
            Location target = player.getLocation().add(dir);
            target.setPitch(player.getLocation().getPitch());
            target.setYaw(player.getLocation().getYaw());
            player.teleport(target);
            player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 40, 1));
            blinkCooldown.put(player.getUniqueId(), now + 5000L);
        }
    }

    @EventHandler
    public void onShoot(EntityShootBowEvent event) {
        if (!isShadowBow(event.getBow())) return;
        int type = getBowType(event.getBow());
        event.getProjectile().getPersistentDataContainer().set(bowKey, PersistentDataType.BYTE, (byte) 1);
        event.getProjectile().getPersistentDataContainer().set(bowTypeKey, PersistentDataType.INTEGER, type);
    }

    @EventHandler
    public void onHit(ProjectileHitEvent event) {
        if (!event.getEntity().getPersistentDataContainer().has(bowKey, PersistentDataType.BYTE)) return;
        if (!(event.getEntity().getShooter() instanceof Player player)) return;

        ItemStack bow = player.getInventory().getItemInMainHand();
        if (!isShadowBow(bow)) return;

        int type = getBowType(bow);
        if (type == TYPE_BOMBER || type == TYPE_ULTIMATE_GOD) {
            Location loc = event.getHitBlock() != null ? event.getHitBlock().getLocation() :
                    (event.getHitEntity() != null ? event.getHitEntity().getLocation() : event.getEntity().getLocation());
            float power = (type == TYPE_ULTIMATE_GOD) ? 5.0F : 4.0F;
            loc.getWorld().createExplosion(loc, power, true);
        }
    }

    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Arrow arrow && arrow.getPersistentDataContainer().has(bowKey, PersistentDataType.BYTE)) {
            if (arrow.getShooter() instanceof Player player) {
                ItemStack bow = player.getInventory().getItemInMainHand();
                if (!isShadowBow(bow)) return;

                int type = getBowType(bow);
                if (type == TYPE_SHADOW || type == TYPE_ULTIMATE_GOD) {
                    double mult = (type == TYPE_ULTIMATE_GOD) ? 1.75 : 1.5;
                    event.setDamage(event.getDamage() * mult);
                    if (event.getEntity() instanceof LivingEntity living) {
                        living.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 2));
                    }
                    markedUntil.put(event.getEntity().getUniqueId(), System.currentTimeMillis() + 4000L);
                } else if (type == TYPE_GOD) {
                    event.setDamage(event.getDamage() * 1.35);
                }
            }
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        Long until = markedUntil.get(event.getEntity().getUniqueId());
        if (until != null && System.currentTimeMillis() < until) {
            event.setDroppedExp(event.getDroppedExp() * 2);
        }
        markedUntil.remove(event.getEntity().getUniqueId());
    }
}
