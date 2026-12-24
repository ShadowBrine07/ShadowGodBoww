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
import org.bukkit.inventory.RecipeChoice;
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
    public static final String TYPE_COSMIC = "cosmic";

    public static final String ULTIMATE_MODE_SUPER_BOOM = "SUPER_BOOM";
    public static final String ULTIMATE_MODE_AUTO_BOW = "AUTO_BOW";

    public static final String COSMIC_MODE_DOMAIN = "DOMAIN_BURST";
    public static final String COSMIC_MODE_UNIVERSAL = "UNIVERSAL";

    private NamespacedKey bowTypeKey;
    private NamespacedKey bowModeKey;
    private NamespacedKey autoBowArrowKey;

    private final Map<String, Integer> maxLimits = new HashMap<>();
    private final Map<UUID, Long> lastCraftNotice = new HashMap<>();

    private SlaveListener slaveListener;
    private AutoBowListener autoBowListener;
    private CosmicFlightListener cosmicFlightListener;

    @Override
    public void onEnable() {
        setupConfigDefaults();

        bowTypeKey = new NamespacedKey(this, "bow_type");
        bowModeKey = new NamespacedKey(this, "bow_mode");
        autoBowArrowKey = new NamespacedKey(this, "auto_bow_arrow");

        loadLimitsFromConfig();
        registerRecipes();

        this.slaveListener = new SlaveListener(this);
        this.autoBowListener = new AutoBowListener(this);
        this.cosmicFlightListener = new CosmicFlightListener(this);

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(slaveListener, this);
        Bukkit.getPluginManager().registerEvents(autoBowListener, this);
        Bukkit.getPluginManager().registerEvents(cosmicFlightListener, this);
    }

    @Override
    public void onDisable() {
        saveLimitsToConfig();
        if (slaveListener != null) {
            slaveListener.cleanupDomains();
        }
        if (autoBowListener != null) {
            autoBowListener.shutdown();
        }
        if (cosmicFlightListener != null) {
            cosmicFlightListener.shutdown();
        }
    }

    private void setupConfigDefaults() {
        FileConfiguration cfg = getConfig();
        cfg.addDefault("limits." + TYPE_BOMBER, -1);
        cfg.addDefault("limits." + TYPE_SHADOW, -1);
        cfg.addDefault("limits." + TYPE_GOD, -1);
        cfg.addDefault("limits." + TYPE_ULTIMATE, -1);
        cfg.addDefault("limits." + TYPE_COSMIC, -1);
        cfg.options().copyDefaults(true);
        saveConfig();
    }

    private void loadLimitsFromConfig() {
        FileConfiguration cfg = getConfig();
        for (String type : Arrays.asList(TYPE_BOMBER, TYPE_SHADOW, TYPE_GOD, TYPE_ULTIMATE, TYPE_COSMIC)) {
            maxLimits.put(type, cfg.getInt("limits." + type, -1));
        }
    }

    private void saveLimitsToConfig() {
        FileConfiguration cfg = getConfig();
        for (Map.Entry<String, Integer> entry : maxLimits.entrySet()) {
            cfg.set("limits." + entry.getKey(), entry.getValue());
        }
        saveConfig();
    }

    public NamespacedKey getBowTypeKey() { return bowTypeKey; }
    public NamespacedKey getBowModeKey() { return bowModeKey; }
    public NamespacedKey getAutoBowArrowKey() { return autoBowArrowKey; }

    public String getBowType(ItemStack item) {
        if (item == null || item.getType() != Material.BOW || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(bowTypeKey, PersistentDataType.STRING);
    }

    public boolean isUltimateBow(ItemStack item) { return TYPE_ULTIMATE.equals(getBowType(item)); }
    public boolean isCosmicBow(ItemStack item) { return TYPE_COSMIC.equals(getBowType(item)); }

    public String getUltimateMode(ItemStack item) {
        if (!isUltimateBow(item)) return ULTIMATE_MODE_SUPER_BOOM;
        String mode = item.getItemMeta().getPersistentDataContainer().get(bowModeKey, PersistentDataType.STRING);
        return ULTIMATE_MODE_AUTO_BOW.equalsIgnoreCase(mode) ? ULTIMATE_MODE_AUTO_BOW : ULTIMATE_MODE_SUPER_BOOM;
    }

    public void setUltimateMode(ItemStack item, String mode) {
        if (!isUltimateBow(item)) return;
        ItemMeta meta = item.getItemMeta();
        String normalized = ULTIMATE_MODE_AUTO_BOW.equalsIgnoreCase(mode) ? ULTIMATE_MODE_AUTO_BOW : ULTIMATE_MODE_SUPER_BOOM;
        meta.getPersistentDataContainer().set(bowModeKey, PersistentDataType.STRING, normalized);
        item.setItemMeta(meta);
    }

    public String getCosmicMode(ItemStack item) {
        if (!isCosmicBow(item)) return COSMIC_MODE_DOMAIN;
        String mode = item.getItemMeta().getPersistentDataContainer().get(bowModeKey, PersistentDataType.STRING);
        return COSMIC_MODE_UNIVERSAL.equalsIgnoreCase(mode) ? COSMIC_MODE_UNIVERSAL : COSMIC_MODE_DOMAIN;
    }

    public void setCosmicMode(ItemStack item, String mode) {
        if (!isCosmicBow(item)) return;
        ItemMeta meta = item.getItemMeta();
        String normalized = COSMIC_MODE_UNIVERSAL.equalsIgnoreCase(mode) ? COSMIC_MODE_UNIVERSAL : COSMIC_MODE_DOMAIN;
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
                meta.addEnchant(Enchantment.POWER, 5, true);
                meta.addEnchant(Enchantment.UNBREAKING, 5, true);
                lore.add(ChatColor.GRAY + "Tier: " + ChatColor.DARK_PURPLE + "Shadow");
                lore.add(ChatColor.DARK_PURPLE + "Slaves: " + ChatColor.WHITE + "Armored Wither Skeletons (50 Hearts)");
            }
            case TYPE_GOD -> {
                meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "God Bow");
                meta.addEnchant(Enchantment.POWER, 6, true);
                meta.addEnchant(Enchantment.INFINITY, 1, true);
                meta.addEnchant(Enchantment.UNBREAKING, 5, true);
                lore.add(ChatColor.GRAY + "Tier: " + ChatColor.GOLD + "God");
            }
            case TYPE_ULTIMATE -> {
                meta.setDisplayName(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "Ultimate God Bow");
                meta.addEnchant(Enchantment.POWER, 7, true);
                meta.addEnchant(Enchantment.INFINITY, 1, true);
                meta.addEnchant(Enchantment.UNBREAKING, 6, true);
                lore.add(ChatColor.GRAY + "Tier: " + ChatColor.LIGHT_PURPLE + "Ultimate");
                lore.add(ChatColor.LIGHT_PURPLE + "Super Boom (5m CD) + Auto Bow");
                meta.getPersistentDataContainer().set(bowModeKey, PersistentDataType.STRING, ULTIMATE_MODE_SUPER_BOOM);
            }
            case TYPE_COSMIC -> {
                meta.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "Cosmic Bow");
                meta.addEnchant(Enchantment.POWER, 9, true);
                meta.addEnchant(Enchantment.INFINITY, 1, true);
                meta.addEnchant(Enchantment.UNBREAKING, 8, true);
                meta.addEnchant(Enchantment.FLAME, 3, true);
                lore.add(ChatColor.GRAY + "Tier: " + ChatColor.AQUA + "Cosmic");
                lore.add(ChatColor.AQUA + "Domain: " + ChatColor.WHITE + "50x50 Unbreakable Black Concrete Sphere (Owner Ghost-Pass)");
                lore.add(ChatColor.AQUA + "Flight: " + ChatColor.WHITE + "Double Jump (Space x2)");
                meta.getPersistentDataContainer().set(bowModeKey, PersistentDataType.STRING, COSMIC_MODE_DOMAIN);
            }
            default -> {
                normalized = TYPE_BOMBER;
                meta.setDisplayName(ChatColor.RED + "" + ChatColor.BOLD + "Bomber Bow");
                meta.addEnchant(Enchantment.POWER, 5, true);
                meta.addEnchant(Enchantment.FLAME, 2, true);
                meta.addEnchant(Enchantment.UNBREAKING, 5, true);
                lore.add(ChatColor.GRAY + "Tier: " + ChatColor.RED + "Bomber");
                lore.add(ChatColor.RED + "Hit: " + ChatColor.WHITE + "Charged Creeper + 50 TNT");
            }
        }

        meta.getPersistentDataContainer().set(bowTypeKey, PersistentDataType.STRING, normalized);
        meta.setLore(lore);
        bow.setItemMeta(meta);
        return bow;
    }

    private void registerRecipes() {
        registerBomberRecipe();
        registerShadowRecipe();
        registerGodRecipe();
        registerUltimateRecipe();
        registerCosmicRecipe();
    }

    private void registerBomberRecipe() {
        NamespacedKey key = new NamespacedKey(this, "bomber_bow_recipe");
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe = new ShapedRecipe(key, createBow(TYPE_BOMBER, 1));
        recipe.shape("TSO", "CBC", "OST");
        recipe.setIngredient('T', Material.TNT);
        recipe.setIngredient('S', Material.NETHER_STAR);
        recipe.setIngredient('O', Material.OBSIDIAN);
        recipe.setIngredient('C', Material.COAL_BLOCK);
        recipe.setIngredient('B', Material.BOW);
        Bukkit.addRecipe(recipe);
    }

    private void registerShadowRecipe() {
        NamespacedKey key = new NamespacedKey(this, "shadow_bow_recipe");
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe = new ShapedRecipe(key, createBow(TYPE_SHADOW, 1));
        recipe.shape("OGO", "GBG", "CCC");
        recipe.setIngredient('O', Material.OBSIDIAN);
        recipe.setIngredient('G', Material.GOLDEN_APPLE);
        recipe.setIngredient('C', Material.COAL_BLOCK);
        recipe.setIngredient('B', Material.BOW);
        Bukkit.addRecipe(recipe);
    }

    private void registerGodRecipe() {
        NamespacedKey key = new NamespacedKey(this, "god_bow_recipe");
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe = new ShapedRecipe(key, createBow(TYPE_GOD, 1));
        recipe.shape("GLG", "SBS", "GLG");
        recipe.setIngredient('G', Material.GOLDEN_APPLE);
        recipe.setIngredient('L', Material.LODESTONE);
        recipe.setIngredient('S', Material.NETHER_STAR);
        recipe.setIngredient('B', Material.BOW);
        Bukkit.addRecipe(recipe);
    }

    private void registerUltimateRecipe() {
        NamespacedKey key = new NamespacedKey(this, "ultimate_bow_recipe");
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe = new ShapedRecipe(key, createBow(TYPE_ULTIMATE, 1));
        recipe.shape("GRG", "YOS", "LBL");
        recipe.setIngredient('G', Material.GOLDEN_APPLE);
        recipe.setIngredient('L', Material.LODESTONE);
        recipe.setIngredient('O', Material.OBSIDIAN);
        recipe.setIngredient('B', Material.BOW);
        recipe.setIngredient('R', new RecipeChoice.ExactChoice(createBow(TYPE_BOMBER, 1)));
        recipe.setIngredient('Y', new RecipeChoice.ExactChoice(createBow(TYPE_GOD, 1)));
        recipe.setIngredient('S', new RecipeChoice.ExactChoice(createBow(TYPE_SHADOW, 1)));
        Bukkit.addRecipe(recipe);
    }

    private void registerCosmicRecipe() {
        NamespacedKey key = new NamespacedKey(this, "cosmic_bow_recipe");
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe = new ShapedRecipe(key, createBow(TYPE_COSMIC, 1));
        recipe.shape("MES", "DBD", "SEM");

        Material maceMat = Material.matchMaterial("MACE");
        recipe.setIngredient('M', maceMat != null ? maceMat : Material.NETHERITE_INGOT);
        recipe.setIngredient('E', Material.ELYTRA);
        recipe.setIngredient('S', Material.NETHER_STAR);
        recipe.setIngredient('D', Material.DRAGON_HEAD);
        recipe.setIngredient('B', Material.DRAGON_BREATH);
        Bukkit.addRecipe(recipe);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        for (String r : Arrays.asList(
                "bomber_bow_recipe",
                "shadow_bow_recipe",
                "god_bow_recipe",
                "ultimate_bow_recipe",
                "cosmic_bow_recipe"
        )) {
            p.discoverRecipe(new NamespacedKey(this, r));
        }
    }

    private int countOwnedBows(Player player, String type) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (type.equals(getBowType(item))) count += item.getAmount();
        }
        ItemStack off = player.getInventory().getItemInOffHand();
        if (type.equals(getBowType(off))) count += off.getAmount();
        return count;
    }

    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        ItemStack result = event.getInventory().getResult();
        String type = getBowType(result);
        if (type == null) return;

        int limit = maxLimits.getOrDefault(type, -1);
        if (limit < 0 || !(event.getView().getPlayer() instanceof Player player)) return;

        if (countOwnedBows(player, type) + result.getAmount() > limit) {
            event.getInventory().setResult(null);
            long now = System.currentTimeMillis();
            if (now - lastCraftNotice.getOrDefault(player.getUniqueId(), 0L) > 2500L) {
                lastCraftNotice.put(player.getUniqueId(), now);
                player.sendMessage(ChatColor.RED + "Max limit (" + limit + ") reached for " + type + " bow!");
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

        if (countOwnedBows(player, type) + result.getAmount() > limit) {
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
                sender.sendMessage(ChatColor.YELLOW + "Usage: /godbow <bomber|shadow|god|ultimate|cosmic> [amount] OR /godbow <player> <type> [amount]");
                return true;
            }

            Player target;
            String type;
            int amount = 1;

            Player maybePlayer = Bukkit.getPlayerExact(args[0]);
            if (maybePlayer != null && args.length >= 2) {
                target = maybePlayer;
                type = args[1].toLowerCase();
                if (args.length >= 3) amount = parseAmount(args[2]);
            } else {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(ChatColor.RED + "Specify player from console.");
                    return true;
                }
                target = p;
                type = args[0].toLowerCase();
                if (args.length >= 2) amount = parseAmount(args[1]);
            }

            target.getInventory().addItem(createBow(type, amount));
            sender.sendMessage(ChatColor.GREEN + "Given " + amount + "x " + type + " bow to " + target.getName() + ".");
            return true;
        }

        if (cmd.getName().equalsIgnoreCase("limit")) {
            if (args.length < 4 || !args[0].equalsIgnoreCase("godbow")) {
                sender.sendMessage(ChatColor.YELLOW + "Usage: /limit godbow <bomber|shadow|god|ultimate|cosmic> <amount|-1>");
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

    private int parseAmount(String raw) {
        try {
            return Math.max(1, Math.min(64, Integer.parseInt(raw)));
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }
}
