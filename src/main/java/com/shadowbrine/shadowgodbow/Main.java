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

        ShapedRecipe shadowRecipe = new ShapedRecipe(shadowRecipeKey, createBow(TYPE_SHADOW));
        shadowRecipe.shape("OGO", "GBG", "NGN");
        shadowRecipe.setIngredient('O', Material.OBSIDIAN);
        shadowRecipe.setIngredient('G', Material.ENCHANTED_GOLDEN_APPLE);
        shadowRecipe.setIngredient('B', Material.BOW);
        shadowRecipe.setIngredient('N', Material.NETHERITE_BLOCK);
        shadowRecipe.setCategory(CraftingBookCategory.EQUIPMENT);
        Bukkit.addRecipe(shadowRecipe);

        ShapedRecipe bomberRecipe = new ShapedRecipe(bomberRecipeKey, createBow(TYPE_BOMBER));
        bomberRecipe.shape("TSO", "NBN", "OST");
        bomberRecipe.setIngredient('T', Material.TNT);
        bomberRecipe.setIngredient('S', Material.NETHER_STAR);
        bomberRecipe.setIngredient('O', Material.OBSIDIAN);
        bomberRecipe.setIngredient('N', Material.NETHERITE_BLOCK);
        bomberRecipe.setIngredient('B', Material.BOW);
        bomberRecipe.setCategory(CraftingBookCategory.EQUIPMENT);
        Bukkit.addRecipe(bomberRecipe);

        ShapedRecipe godRecipe = new ShapedRecipe(godRecipeKey, createBow(TYPE_GOD));
        godRecipe.shape("GNG", "SBS", "GNG");
        godRecipe.setIngredient('G', Material.ENCHANTED_GOLDEN_APPLE);
        godRecipe.setIngredient('N', Material.NETHERITE_BLOCK);
        godRecipe.setIngredient('S', Material.NETHER_STAR);
        godRecipe.setIngredient('B', Material.BOW);
        godRecipe.setCategory(CraftingBookCategory.EQUIPMENT);
        Bukkit.addRecipe(godRecipe);

        ShapedRecipe ultimateRecipe = new ShapedRecipe(ultimateGodRecipeKey, createBow(TYPE_ULTIMATE_GOD));
        ultimateRecipe.shape("GSG", "DKE", "NBN");
        ultimateRecipe.setIngredient('G', Material.ENCHANTED_GOLDEN_APPLE);
        ultimateRecipe.setIngredient('N', Material.NETHERITE_BLOCK);
        ultimateRecipe.setIngredient('K', Material.COAL_BLOCK);
        ultimateRecipe.setIngredient('S', new RecipeChoice.ExactChoice(createBow(TYPE_SHADOW)));
        ultimateRecipe.setIngredient('D', new RecipeChoice.ExactChoice(createBow(TYPE_GOD)));
        ultimateRecipe.setIngredient('E', new RecipeChoice.ExactChoice(createBow(TYPE_SHADOW)));
        ultimateRecipe.setIngredient('B', new RecipeChoice.ExactChoice(createBow(TYPE_BOMBER)));
        ultimateRecipe.setCategory(CraftingBookCategory.EQUIPMENT);
        Bukkit.addRecipe(ultimateRecipe);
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
                Component.text("Bomber: Charged Creeper + 50 TNT", NamedTextColor.RED),
                Component.text("Shadow: 5 Slave Wither Skeletons on Hit", NamedTextColor.DARK_PURPLE),
                Component.text("God: Lightning + Divine Blessing", NamedTextColor.GOLD),
                Component.text("Ultimate God: Super Boom (100x100x50)", NamedTextColor.WHITE)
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
        Location loc = event.getHitBlock() != null ? event.getHitBlock().getLocation() :
                (event.getHitEntity() != null ? event.getHitEntity().getLocation() : event.getEntity().getLocation());
        World world = loc.getWorld();
        if (world == null) return;

        if (type == TYPE_BOMBER) {
            world.createExplosion(loc, 4.0F, true);
            spawnChargedCreeperBlast(world, loc);
            spawnTntBarrageAbovePlayer(player, 50, 10.0);
        } else if (type == TYPE_GOD) {
            world.strikeLightning(loc);
            applyGodBlessing(player);
        } else if (type == TYPE_ULTIMATE_GOD) {
            triggerSuperBoom(player, loc);
        }
    }

    private void triggerSuperBoom(Player shooter, Location center) {
        long now = System.currentTimeMillis();
        if (now < superBoomCooldown.getOrDefault(shooter.getUniqueId(), 0L)) {
            long left = (superBoomCooldown.get(shooter.getUniqueId()) - now) / 1000;
            shooter.sendActionBar(Component.text("Super Boom on cooldown: " + left + "s", NamedTextColor.RED));
            return;
        }
        superBoomCooldown.put(shooter.getUniqueId(), now + SUPER_BOOM_COOLDOWN_MS);

        World world = center.getWorld();
        if (world == null) return;

        world.strikeLightningEffect(center);
        world.createExplosion(center, 12.0F, true, true);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 12, 12, 6, 12, 0.2);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 4.0F, 0.6F);

        for (Player target : world.getPlayers()) {
            Location tLoc = target.getLocation();
            double dx = Math.abs(tLoc.getX() - center.getX());
            double dz = Math.abs(tLoc.getZ() - center.getZ());
            double dy = center.getY() - tLoc.getY();

            if (dx <= 50.0 && dz <= 50.0 && dy >= -10.0 && dy <= 50.0) {
                breakPlayerArmor(target);
                popTotemOrKill(target, shooter);
            }
        }

        final int minX = center.getBlockX() - 50;
        final int maxX = center.getBlockX() + 50;
        final int minZ = center.getBlockZ() - 50;
        final int maxZ = center.getBlockZ() + 50;
        final int surfaceY = world.getHighestBlockYAt(center.getBlockX(), center.getBlockZ());
        final int topY = Math.max(center.getBlockY(), surfaceY);

        new BukkitRunnable() {
            int x = minX;

            @Override
            public void run() {
                int slices = 0;
                while (x <= maxX && slices < 4) {
                    for (int z = minZ; z <= maxZ; z++) {
                        int columnTop = Math.max(topY, world.getHighestBlockYAt(x, z));
                        int columnBottom = Math.max(world.getMinHeight(), columnTop - 50);
                        for (int y = columnTop; y >= columnBottom; y--) {
                            Block b = world.getBlockAt(x, y, z);
                            Material mat = b.getType();
                            if (mat != Material.AIR && mat != Material.BEDROCK && mat != Material.BARRIER) {
                                b.setType(Material.AIR, false);
                            }
                        }
                    }
                    x++;
                    slices++;
                }
                if (x > maxX) {
                    cancel();
                }
            }
        }.runTaskTimer(this, 1L, 1L);
    }

    private void breakPlayerArmor(Player player) {
        ItemStack[] armor = player.getInventory().getArmorContents();
        for (int i = 0; i < armor.length; i++) {
            ItemStack piece = armor[i];
            if (piece != null && piece.getType() != Material.AIR) {
                ItemMeta meta = piece.getItemMeta();
                if (meta instanceof Damageable damageable) {
                    damageable.setDamage(piece.getType().getMaxDurability());
                    piece.setItemMeta(meta);
                }
                armor[i] = null;
            }
        }
        player.getInventory().setArmorContents(armor);
    }

    private void popTotemOrKill(Player target, Player damager) {
        boolean hasTotemMain = target.getInventory().getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING;
        boolean hasTotemOff = target.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING;

        if (hasTotemMain) {
            ItemStack main = target.getInventory().getItemInMainHand();
            main.setAmount(main.getAmount() - 1);
            target.playEffect(EntityEffect.TOTEM_RESURRECT);
            target.setHealth(Math.min(target.getMaxHealth(), 4.0));
        } else if (hasTotemOff) {
            ItemStack off = target.getInventory().getItemInOffHand();
            off.setAmount(off.getAmount() - 1);
            target.playEffect(EntityEffect.TOTEM_RESURRECT);
            target.setHealth(Math.min(target.getMaxHealth(), 4.0));
        } else {
            target.damage(9999.0, damager);
        }
    }

    private void spawnChargedCreeperBlast(World world, Location loc) {
        Creeper creeper = (Creeper) world.spawnEntity(loc, EntityType.CREEPER);
        creeper.setPowered(true);
        creeper.setInvisible(true);
        creeper.setSilent(true);
        creeper.explode();
    }

    private void spawnTntBarrageAbovePlayer(Player player, int count, double heightAbove) {
        long now = System.currentTimeMillis();
        if (now < tntCooldown.getOrDefault(player.getUniqueId(), 0L)) return;
        tntCooldown.put(player.getUniqueId(), now + TNT_BARRAGE_COOLDOWN_MS);

        World world = player.getWorld();
        Location base = player.getLocation().clone().add(0, heightAbove, 0);
        Random random = new Random();

        for (int i = 0; i < count; i++) {
            double offsetX = (random.nextDouble() - 0.5) * 6.0;
            double offsetZ = (random.nextDouble() - 0.5) * 6.0;
            Location spawnLoc = base.clone().add(offsetX, (i % 5) * 0.4, offsetZ);

            TNTPrimed tnt = (TNTPrimed) world.spawnEntity(spawnLoc, EntityType.TNT);
            tnt.setFuseTicks(40);
            tnt.setSource(player);
            tnt.setVelocity(new Vector(
                    (random.nextDouble() - 0.5) * 0.35,
                    -0.35,
                    (random.nextDouble() - 0.5) * 0.35
            ));
        }
    }

    private void applyGodBlessing(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 1));
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 120, 1));
        player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 1));
        player.getWorld().spawnParticle(Particle.END_ROD, player.getLocation().add(0, 1, 0), 25, 0.6, 0.8, 0.6, 0.05);
    }

    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof WitherSkeleton skeleton) {
            String targetUuid = skeleton.getPersistentDataContainer().get(slaveTargetKey, PersistentDataType.STRING);
            if (targetUuid != null) {
                if (!event.getEntity().getUniqueId().toString().equals(targetUuid)) {
                    event.setCancelled(true);
                    return;
                }
                event.setDamage(10.0);
                return;
            }
        }

        if (event.getDamager() instanceof Arrow arrow && arrow.getPersistentDataContainer().has(bowKey, PersistentDataType.BYTE)) {
            if (arrow.getShooter() instanceof Player player) {
                ItemStack bow = player.getInventory().getItemInMainHand();
                if (!isShadowBow(bow)) return;

                int type = getB
