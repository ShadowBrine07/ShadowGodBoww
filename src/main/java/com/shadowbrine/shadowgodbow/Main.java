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
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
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

public class Main extends JavaPlugin implements Listener, TabCompleter {

    public static final int TYPE_BOMBER = 1;
    public static final int TYPE_SHADOW = 2;
    public static final int TYPE_GOD = 3;
    public static final int TYPE_ULTIMATE_GOD = 4;

    public static final int CMD_BOMBER = 1001;
    public static final int CMD_SHADOW = 1002;
    public static final int CMD_GOD = 1003;
    public static final int CMD_ULTIMATE_GOD = 1004;

    private static final int MAX_BOW_LIMIT = 109;
    private static final List<String> BOW_NAMES = List.of("bomber", "shadow", "god", "ultimate");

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

    private final Map<Integer, Integer> bowLimits = new HashMap<>();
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

        bowLimits.put(TYPE_BOMBER, MAX_BOW_LIMIT);
        bowLimits.put(TYPE_SHADOW, MAX_BOW_LIMIT);
        bowLimits.put(TYPE_GOD, MAX_BOW_LIMIT);
        bowLimits.put(TYPE_ULTIMATE_GOD, MAX_BOW_LIMIT);

        Bukkit.getPluginManager().registerEvents(this, this);
        registerRecipes();

        PluginCommand godBowCmd = getCommand("godbow");
        if (godBowCmd != null) {
            godBowCmd.setExecutor(this);
            godBowCmd.setTabCompleter(this);
        }

        PluginCommand limitCmd = getCommand("limit");
        if (limitCmd != null) {
            limitCmd.setExecutor(this);
            limitCmd.setTabCompleter(this);
        }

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

    private int parseBowType(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "bomber" -> TYPE_BOMBER;
            case "shadow" -> TYPE_SHADOW;
            case "god" -> TYPE_GOD;
            case "ultimate", "ultimategod", "ultimate_god" -> TYPE_ULTIMATE_GOD;
            default -> -1;
        };
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("limit")) {
            if (!sender.hasPermission("shadowgodbow.admin") && !sender.isOp()) {
                sender.sendMessage(Component.text("Permission nahi hai.", NamedTextColor.RED));
                return true;
            }
            if (args.length < 3 || !args[0].equalsIgnoreCase("godbow")) {
                sender.sendMessage(Component.text("Usage: /limit godbow <" + String.join("|", BOW_NAMES) + "> <amount>", NamedTextColor.YELLOW));
                return true;
            }

            int type = parseBowType(args[1]);
            if (type == -1) {
                sender.sendMessage(Component.text("Invalid bow name! Valid: " + String.join(", ", BOW_NAMES), NamedTextColor.RED));
                return true;
            }

            int newLimit;
            try {
                newLimit = Integer.parseInt(args[2]);
            } catch (NumberFormatException ex) {
                sender.sendMessage(Component.text("Amount number mein daalo (1 se upar).", NamedTextColor.RED));
                return true;
            }

            if (newLimit < 1) {
                sender.sendMessage(Component.text("Limit kam se kam 1 honi chahiye!", NamedTextColor.RED));
                return true;
            }

            bowLimits.put(type, newLimit);
            sender.sendMessage(
                    Component.text("Limit set: ", NamedTextColor.GREEN)
                            .append(getBowName(type))
                            .append(Component.text(" -> max " + newLimit, NamedTextColor.WHITE))
            );
            return true;
        }

        if (cmd.equals("godbow")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Sirf player hi yeh command chala sakta hai.", NamedTextColor.RED));
                return true;
            }

            if (!player.hasPermission("shadowgodbow.admin") && !player.isOp()) {
                player.sendMessage(Component.text("Permission nahi hai.", NamedTextColor.RED));
                return true;
            }

            if (args.length == 0) {
                player.sendMessage(Component.text("Usage: /godbow <" + String.join("|", BOW_NAMES) + "> [amount]", NamedTextColor.YELLOW));
                return true;
            }

            int type = parseBowType(args[0]);
            if (type == -1) {
                player.sendMessage(Component.text("Invalid bow name! Valid: " + String.join(", ", BOW_NAMES), NamedTextColor.RED));
                return true;
            }

            int maxAllowed = bowLimits.getOrDefault(type, MAX_BOW_LIMIT);
            int amount = 1;
            if (args.length >= 2) {
                try {
                    amount = Integer.parseInt(args[1]);
                } catch (NumberFormatException ex) {
                    player.sendMessage(Component.text("Amount number mein daalo (1-" + maxAllowed + ").", NamedTextColor.RED));
                    return true;
                }
            }

            if (amount < 1 || amount > maxAllowed) {
                player.sendMessage(Component.text("Limit exceeded! Max allowed for this bow: " + maxAllowed, NamedTextColor.RED));
                return true;
            }

            for (int i = 0; i < amount; i++) {
                ItemStack bow = createBow(type);
                Map<Integer, ItemStack> leftover = player.getInventory().addItem(bow);
                for (ItemStack drop : leftover.values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), drop);
                }
            }

            player.sendMessage(
                    Component.text("Mila: ", NamedTextColor.GREEN)
                            .append(getBowName(type))
                            .append(Component.text(" x" + amount + " (Max limit: " + maxAllowed + ")", NamedTextColor.GRAY))
            );
            return true;
        }

        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("limit")) {
            if (args.length == 1) {
                return List.of("godbow").stream()
                        .filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT)))
                        .toList();
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("godbow")) {
                String prefix = args[1].toLowerCase(Locale.ROOT);
                return BOW_NAMES.stream()
                        .filter(n -> n.startsWith(prefix))
                        .toList();
            }
            if (args.length == 3 && args[0].equalsIgnoreCase("godbow")) {
                return List.of("1", "2", "5", "10", "50", "109");
            }
            return List.of();
        }

        if (cmd.equals("godbow")) {
            if (args.length == 1) {
                String prefix = args[0].toLowerCase(Locale.ROOT);
                return BOW_NAMES.stream()
                        .filter(n -> n.startsWith(prefix))
                        .toList();
            }
            if (args.length == 2) {
                return List.of("1", "2", "5", "10", "109");
            }
        }
        return List.of();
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
            long left = (superBoomCooldown.get(shooter.
                                               
    private void spawnSlaveWitherSkeletons(Player owner, Player target, int count) {
        World world = target.getWorld();
        for (int i = 0; i < count; i++) {
            Location spawnLoc = target.getLocation().clone().add(
                    Math.cos(i * (2 * Math.PI / count)) * 2.0,
                    0,
                    Math.sin(i * (2 * Math.PI / count)) * 2.0
            );
            WitherSkeleton skeleton = (WitherSkeleton) world.spawnEntity(spawnLoc, EntityType.WITHER_SKELETON);
            skeleton.customName(Component.text("Slave", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD));
            skeleton.setCustomNameVisible(true);

            AttributeInstance maxHp = skeleton.getAttribute(Attribute.MAX_HEALTH);
            if (maxHp != null) {
                maxHp.setBaseValue(100.0);
                skeleton.setHealth(100.0);
            }

            AttributeInstance atk = skeleton.getAttribute(Attribute.ATTACK_DAMAGE);
            if (atk != null) {
                atk.setBaseValue(10.0);
            }

            EntityEquipment eq = skeleton.getEquipment();
            if (eq != null) {
                eq.setHelmet(new ItemStack(Material.DIAMOND_HELMET));
                eq.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
                eq.setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));
                eq.setBoots(new ItemStack(Material.DIAMOND_BOOTS));
                eq.setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
                eq.setHelmetDropChance(0.0F);
                eq.setChestplateDropChance(0.0F);
                eq.setLeggingsDropChance(0.0F);
                eq.setBootsDropChance(0.0F);
                eq.setItemInMainHandDropChance(0.0F);
            }

            skeleton.getPersistentDataContainer().set(slaveOwnerKey, PersistentDataType.STRING, owner.getUniqueId().toString());
            skeleton.getPersistentDataContainer().set(slaveTargetKey, PersistentDataType.STRING, target.getUniqueId().toString());
            skeleton.setTarget(target);
        }
    }

    @EventHandler
    public void onSlaveTarget(EntityTargetLivingEntityEvent event) {
        Entity entity = event.getEntity();
        if (entity instanceof WitherSkeleton skeleton) {
            String targetUuid = skeleton.getPersistentDataContainer().get(slaveTargetKey, PersistentDataType.STRING);
            if (targetUuid != null) {
                LivingEntity target = event.getTarget();
                if (target == null || !target.getUniqueId().toString().equals(targetUuid)) {
                    event.setCancelled(true);
                    Player assigned = Bukkit.getPlayer(UUID.fromString(targetUuid));
                    if (assigned != null && assigned.isOnline() && !assigned.isDead()) {
                        skeleton.setTarget(assigned);
                    }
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
