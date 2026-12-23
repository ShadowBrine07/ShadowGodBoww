package com.shadowbrine.shadowgodbow;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Arrays;
import java.util.List;

public class Main extends JavaPlugin implements Listener, CommandExecutor {

    private static final String BOW_NAME = ChatColor.translateAlternateColorCodes('&', "&4&lGOD BOW");
    private static final String META_PLAYER_MODE = "godbow_mode";
    private static final String META_ARROW_MODE = "godbow_arrow_mode";

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        if (getCommand("godbow") != null) {
            getCommand("godbow").setExecutor(this);
        }
        getLogger().info("ShadowGodBow enabled!");
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private boolean isGodBow(ItemStack item) {
        if (item == null || item.getType() != Material.BOW) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.hasDisplayName() && meta.getDisplayName().equals(BOW_NAME);
    }

    private String getMetaString(Entity entity, String key, String defaultValue) {
        if (!entity.hasMetadata(key)) return defaultValue;
        List<MetadataValue> values = entity.getMetadata(key);
        for (MetadataValue val : values) {
            if (val.getOwningPlugin() == this) {
                return val.asString();
            }
        }
        return defaultValue;
    }

    // /godbow command
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        if (!player.hasPermission("godbow.admin")) {
            player.sendMessage(color("&cYou don't have permission to use this command!"));
            return true;
        }

        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(BOW_NAME);
            meta.setLore(Arrays.asList(
                    color("&7No Enchantments"),
                    color("&cSneak + Left Click: Switch Mode (GOD / BOMBER)"),
                    color("&cBreaks Armor, Pops Totem & Applies 255 Effects")
            ));
            bow.setItemMeta(meta);
        }

        player.getInventory().addItem(bow);
        player.setMetadata(META_PLAYER_MODE, new FixedMetadataValue(this, "GOD"));
        player.sendMessage(color("&aYou received the &4&lGOD BOW &a(Mode: &4&lGOD&a)!"));
        return true;
    }

    // Sneak + Left Click: Switch Mode (GOD / BOMBER)
    @EventHandler
    public void onLeftClick(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (!player.isSneaking()) return;
        if (!isGodBow(player.getInventory().getItemInMainHand())) return;

        event.setCancelled(true);

        String currentMode = getMetaString(player, META_PLAYER_MODE, "GOD");
        if (currentMode.equals("BOMBER")) {
            player.setMetadata(META_PLAYER_MODE, new FixedMetadataValue(this, "GOD"));
            player.sendMessage(color("&4&lGOD BOW &7mode switched to &4&lGOD MODE&7."));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.5f);
        } else {
            player.setMetadata(META_PLAYER_MODE, new FixedMetadataValue(this, "BOMBER"));
            player.sendMessage(color("&4&lGOD BOW &7mode switched to &6&lBOMBER MODE&7."));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 0.7f);
        }
    }

    // Save mode on shot arrow
    @EventHandler
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player shooter)) return;
        if (!isGodBow(event.getBow())) return;

        String mode = getMetaString(shooter, META_PLAYER_MODE, "GOD");
        event.getProjectile().setMetadata(META_ARROW_MODE, new FixedMetadataValue(this, mode));
    }

    // BOMBER MODE: Charged Creeper explosion + 50 TNT ring 10 blocks above
    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Arrow arrow)) return;

        String mode = getMetaString(arrow, META_ARROW_MODE, "");
        if (!mode.equals("BOMBER")) return;

        Location loc = (event.getHitEntity() != null)
                ? event.getHitEntity().getLocation()
                : arrow.getLocation();

        // Spawn charged creeper, explode force 6, remove creeper
        Creeper creeper = loc.getWorld().spawn(loc, Creeper.class, c -> {
            c.setPowered(true);
            c.setFuseTicks(0);
        });
        loc.getWorld().createExplosion(loc, 6.0f, false, true, creeper);
        creeper.remove();

        // 50 TNT in a circle 10 blocks above
        Location center = loc.clone().add(0, 10, 0);
        double radius = 3.5;
        int count = 50;
        for (int i = 0; i < count; i++) {
            double angle = Math.toRadians(i * (360.0 / count));
            double x = Math.cos(angle) * radius;
            double z = Math.sin(angle) * radius;
            Location tntLoc = center.clone().add(x, 0, z);

            TNTPrimed tnt = tntLoc.getWorld().spawn(tntLoc, TNTPrimed.class);
            tnt.setFuseTicks(40);
        }
    }

    // GOD MODE: Effects, Armor Break, Totem Break, Instant Kill
    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Arrow arrow)) return;

        String mode = getMetaString(arrow, META_ARROW_MODE, "");
        if (!mode.equals("GOD")) return;
        if (!(event.getEntity() instanceof Player victim)) return;

        // 1. Apply Blindness, Slowness, Nausea (255 = amplifier 254, 15 seconds = 300 ticks)
        int duration = 15 * 20;
        int amplifier = 254;
        victim.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, duration, amplifier));
        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, duration, amplifier));
        victim.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, duration, amplifier));

        // 2. Destroy all equipped armor
        PlayerInventory inv = victim.getInventory();
        inv.setHelmet(null);
        inv.setChestplate(null);
        inv.setLeggings(null);
        inv.setBoots(null);
        victim.playSound(victim.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 0.8f);

        // 3. Break Totem of Undying (offhand or main hand)
        if (inv.getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING) {
            inv.setItemInOffHand(null);
            victim.playSound(victim.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.0f);
            victim.sendMessage(color("&c&lGOD BOW! &7Your armor broke and your Totem was destroyed!"));
        } else if (inv.getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING) {
            inv.setItemInMainHand(null);
            victim.playSound(victim.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.0f);
            victim.sendMessage(color("&c&lGOD BOW! &7Your armor broke and your Totem was destroyed!"));
        }

        // 4. Instant lethal hit
        event.setDamage(100000.0);
        victim.setHealth(0.0);
    }
}
