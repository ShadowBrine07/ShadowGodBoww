package com.shadowbrine.shadowgodbow;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class Main extends JavaPlugin implements Listener {

    public static final String TYPE_BOMBER = "bomber";
    public static final String TYPE_SHADOW = "shadow";
    public static final String TYPE_GOD = "god";
    public static final String TYPE_ULTIMATE = "ultimate";

    private NamespacedKey bowTypeKey;
    private NamespacedKey bowModeKey;
    private NamespacedKey autoBowArrowKey;

    private final Map<String, Integer> maxLimits = new HashMap<>();
    private final Map<UUID, Long> lastCraftNotice = new HashMap<>();

    private SlaveListener slaveListener;
    private AutoBowListener autoBowListener;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        bowTypeKey = new NamespacedKey(this, "bow_type");
        bowModeKey = new NamespacedKey(this, "bow_mode");
        autoBowArrowKey = new NamespacedKey(this, "auto_bow_arrow");

        loadLimitsFromConfig();
        registerRecipes();

        this.slaveListener = new SlaveListener(this);
        this.autoBowListener = new AutoBowListener(this);

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(slaveListener, this);
        Bukkit.getPluginManager().registerEvents(autoBowListener, this);
    }

    @Override
    public void onDisable() {
        saveLimitsToConfig();
        if (autoBowListener != null) {
            autoBowListener.shutdown();
        }
    }

    private void loadLimitsFromConfig() {
        FileConfiguration cfg = getConfig();
        for (String type : Arrays.asList(TYPE_BOMBER, TYPE_SHADOW, TYPE_GOD, TYPE_ULTIMATE)) {
            int val = cfg.getInt("limits." + type, -1); // -1 = unlimited
            maxLimits.put(type, val);
        }
    }

    private void saveLimitsToConfig() {
        FileConfiguration cfg = getConfig();
        for (Map.Entry<String, Integer> entry : maxLimits.entrySet()) {
            cfg.set("limits." + entry.getKey(), entry.getValue());
        }
        saveConfig();
    }

    public NamespacedKey getBowTypeKey() {
        return bowTypeKey;
    }

    public NamespacedKey getBowModeKey() {
        return bowModeKey;
    }

    public NamespacedKey getAutoBowArrowKey() {
        return autoBowArrowKey;
    }

    public String getBowType(ItemStack item) {
        if (item == null || item.getType() != Material.BOW || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(bowTypeKey, PersistentDataType.STRING);
    }

    public boolean isUltimateBow(ItemStack item) {
        return TYPE_ULTIMATE.equals(getBowType(item));
    }

    public String getUltimateMode(ItemStack item) {
        if (!isUltimateBow(item)) return "SUPER_BOOM";
        String mode = item.getItemMeta().getPersistentDataContainer().get(bowModeKey, PersistentDataType.STRING);
        return ("AUTO_BOW".equalsIgnoreCase(mode)) ? "AUTO_BOW" : "SUPER_BOOM";
    }

    public void setUltimateMode(ItemStack item, String mode) {
        if (!isUltimateBow(item)) return;
        ItemMeta meta = item.getItemMeta();
        String normalized = "AUTO_BOW".equalsIgnoreCase(mode) ? "AUTO_BOW" : "SUPER_BOOM";
        meta.getPersistentDataContainer().set(bowModeKey, PersistentDataType.STRING, normalized);
        item.setItemMeta(meta);
    }

    public ItemStack createBow(String type, int amount) {
        String normalized = type == null ? TYPE_BOMBER : type.toLowerCase();
        ItemStack bow = new ItemStack(Material.BOW, Math.max(1, amount));
        ItemMeta meta = bow.getItemMeta();

        List<String> lore = new ArrayList<>();
        switch (normalized) {
            case TYPE_SHADOW -> {
                meta.setDisplayName(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "Shadow Bow");
                meta.addEnchant(Enchantment.POWER, 4, true);
                meta.addEnchant(Enchantment.UNBREAKING, 3, true);
                lore.add(ChatColor.GRAY + "Tier: " + ChatColor.DARK_PURPLE + "Shadow");
                lore.add(ChatColor.DARK_PURPLE + "Ability 1: " + ChatColor.WHITE + "Wither Strike (Hit)");
                lore.add(ChatColor.DARK_PURPLE + "Ability 2: " + ChatColor.WHITE + "Slave Wither Skeletons (Hit)");
            }
            case TYPE_GOD -> {
                meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "God Bow");
                meta.addEnchant(Enchantment.POWER, 5, true);
                meta.addEnchant(Enchantment.INFINITY, 1, true);
                meta.addEnchant(Enchantment.UNBREAKING, 3, true);
                lore.add(ChatColor.GRAY + "Tier: " + ChatColor.GOLD + "God");
                lore.add(ChatColor.GOLD + "Ability 1: " + ChatColor.WHITE + "Divine Lightning (Hit)");
                lore.add(ChatColor.GOLD + "Ability 2: " + ChatColor.WHITE + "Aegis Blessing (Sneak + F)");
            }
            case TYPE_ULTIMATE -> {
                meta.setDisplayName(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "Ultimate God Bow");
                meta.addEnchant(Enchantment.POWER, 6, true);
                meta.addEnchant(Enchantment.INFINITY, 1, true);
                meta.addEnchant(Enchantment.UNBREAKING, 5, true);
                lore.add(ChatColor.GRAY + "Tier: " + ChatColor.LIGHT_PURPLE + "Ultimate");
                lore.add(ChatColor.LIGHT_PURPLE + "Switch Mode: " + ChatColor.WHITE + "Sneak + Left Click");
                lore.add(ChatColor.LIGHT_PURPLE + "Toggle Auto Bow: " + ChatColor.WHITE + "Sneak + F");
                lore.add(ChatColor.LIGHT_PURPLE + "Fire Auto Bow: " + ChatColor.WHITE + "Sneak + Right Click");
                lore.add(ChatColor.LIGHT_PURPLE + "Super Boom: " + ChatColor.WHITE + "Normal Single Shot Only");
                meta.getPersistentDataContainer().set(bowModeKey, PersistentDataType.STRING, "SUPER_BOOM");
            }
            default -> {
                normalized = TYPE_BOMBER;
                meta.setDisplayName(ChatColor.RED + "" + ChatColor.BOLD + "Bomber Bow");
                meta.addEnchant(Enchantment.POWER, 4, true);
                meta.addEnchant(Enchantment.FLAME, 1, true);
                meta.addEnchant(Enchantment.UNBREAKING, 3, true);
                lore.add(ChatColor.GRAY + "Tier: " + ChatColor.RED + "Bomber");
                lore.add(ChatColor.RED + "Ability 1: " + ChatColor.WHITE + "Creeper + TNT Blast (Hit)");
                lore.add(ChatColor.RED + "Ability 2: " + ChatColor.WHITE + "Cluster Barrage (Sneak + F)");
            }
        }

        meta.getPersistentDataContainer().set(bowTypeKey, PersistentDataType.STRING, normalized);
        meta.setLore(lore);
        bow.setItemMeta(meta);
        return bow;
    }

    private void registerRecipes() {
        registerBowRecipe("bomber_bow_recipe", TYPE_BOMBER, Material.TNT);
        registerBowRecipe("shadow_bow_recipe", TYPE_SHADOW, Material.WITHER_SKELETON_SKULL);
        registerBowRecipe("god_bow_recipe", TYPE_GOD, Material.NETHER_STAR);
        registerBowRecipe("ultimate_bow_recipe", TYPE_ULTIMATE, Material.END_CRYSTAL);
    }

    private void registerBowRecipe(String keyName, String type, Material core) {
        NamespacedKey key = new NamespacedKey(this, keyName);
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe = new ShapedRecipe(key, createBow(type, 1));
        recipe.shape(" C ", "CBC", " C ");
        recipe.setIngredient('C', core);
        recipe.setIngredient('B', Material.BOW);
        Bukkit.addRecipe(recipe);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        p.discoverRecipe(new NamespacedKey(this, "bomber_bow_recipe"));
        p.discoverRecipe(new NamespacedKey(this, "shadow_bow_recipe"));
        p.discoverRecipe(new NamespacedKey(this, "god_bow_recipe"));
        p.discoverRecipe(new NamespacedKey(this, "ultimate_bow_recipe"));
    }

    private int countOwnedBows(Player player, String type) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (type.equals(getBowType(item))) {
                count += item.getAmount();
            }
        }
        ItemStack off = player.getInventory().getItemInOffHand();
        if (type.equals(getBowType(off))) {
            count += off.getAmount();
        }
        return count;
    }

    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        ItemStack result = event.getInventory().getResult();
        String type = getBowType(result);
        if (type == null) return;

        int limit = maxLimits.getOrDefault(type, -1);
        if (limit < 0) return;

        if (!(event.getView().getPlayer() instanceof Player player)) return;
        int owned = countOwnedBows(player, type);
        if (owned + result.getAmount() > limit) {
            event.getInventory().setResult(null);
            long now = System.currentTimeMillis();
            if (now - lastCraftNotice.getOrDefault(player.getUniqueId(), 0L) > 2500L) {
                lastCraftNotice.put(player.getUniqueId(), now);
                player.sendMessage(ChatColor.RED + "You reached the max limit (" + limit + ") for " + type + " bow!");
            }
        }
    }

    @EventHandler
    public void onCraft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack result = event.getRecipe().getResult();
        String type = getBowType(result);
        if (type == null) return;

        int limit = maxLimits.getOrDefault(type, -1);
        if (limit < 0) return;

        int owned = countOwnedBows(player, type);
        if (owned + result.getAmount() > limit) {
            event.setCancelled(true);
            player.sendMessage(ChatColor.RED + "Craft blocked: max limit for " + type + " bow is " + limit + ".");
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("shadowgodbow.admin")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        if (cmd.getName().equalsIgnoreCase("godbow")) {
            if (args.length < 1) {
                sender.sendMessage(ChatColor.YELLOW + "Usage: /godbow <bomber|shadow|god|ultimate> [amount]");
                return true;
            }
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            String type = args[0].toLowerCase();
            int amount = 1;
            if (args.length >= 2) {
                try {
                    amount = Math.mpackage com.shadowbrine.shadowgodbow;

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
        // Single calm HUD task (prevents Auto Bow vs Super Boom flickering)
        this.hudTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (!plugin.isUltimateBow(hand)) continue;

                String mode = plugin.getUltimateMode(hand);
                boolean autoOn = autoBowEnabled.contains(player.getUniqueId());
                if ("AUTO_BOW".equals(mode) && autoOn) {
                    player.sendActionBar(ChatColor.WHITE + "ULTIMATE: AUTO BOW [ON]");
                } else {
                    player.sendActionBar(ChatColor.WHITE + "ULTIMATE: SUPER BOOM");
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
            plugin.setUltimateMode(main, "AUTO_BOW");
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
        // Tag arrow so Super Boom ignores it
        arrow.getPersistentDataContainer().set(plugin.getAutoBowArrowKey(), PersistentDataType.BYTE, (byte) 1);
    }
}
ax(1, Math.min(64, Integer.parseInt(args[1])));
                } catch (NumberFormatException ignored) {
                }
            }
            player.getInventory().addItem(createBow(type, amount));
            player.sendMessage(ChatColor.GREEN + "Given " + amount + "x " + type + " bow.");
            return true;
        }

        if (cmd.getName().equalsIgnoreCase("limit")) {
            if (args.length < 4 || !args[0].equalsIgnoreCase("godbow")) {
                sender.sendMessage(ChatColor.YELLOW + "Usage: /limit godbow <bomber|shadow|god|ultimate> <amount|-1>");
                return true;
            }
            String type = args[1].toLowerCase();
            if (!maxLimits.containsKey(type)) {
                sender.sendMessage(ChatColor.RED + "Unknown bow type: " + type);
                return true;
            }
            int limit;
            try {
                limit = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                sender.sendMessage(ChatColor.RED + "Invalid number.");
                return true;
            }
            maxLimits.put(type, limit);
            saveLimitsToConfig();
            sender.sendMessage(ChatColor.GREEN + "Set max craft limit for " + type + " to " + limit + ".");
            return true;
        }
        return false;
    }
}
