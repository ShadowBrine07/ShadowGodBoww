package com.shadowbrine.shadowgodbow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;

public class Main extends JavaPlugin implements Listener {

    private NamespacedKey bowKey;
    private NamespacedKey shadowModeKey;
    private final Map<UUID, Long> blinkCooldown = new HashMap<>();
    private final Map<UUID, Long> markedUntil = new HashMap<>();

    @Override
    public void onEnable() {
        bowKey = new NamespacedKey(this, "shadow_god_bow");
        shadowModeKey = new NamespacedKey(this, "shadow_mode");

        Bukkit.getPluginManager().registerEvents(this, this);
        registerHardRecipe();
    }

    private ItemStack createShadowBow(boolean shadowActive) {
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();
        meta.displayName(Component.text("Shadow God Bow", shadowActive ? NamedTextColor.DARK_PURPLE : NamedTextColor.GRAY));
        meta.lore(List.of(
                Component.text("Shadow Mode: " + (shadowActive ? "ON" : "OFF"),
                        shadowActive ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.RED),
                Component.text("Shift + Left Click: Toggle Shadow Mode", NamedTextColor.DARK_GRAY),
                Component.text("Shift + Right Click: Umbra Blink", NamedTextColor.DARK_GRAY)
        ));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(bowKey, PersistentDataType.BYTE, (byte) 1);
        meta.getPersistentDataContainer().set(shadowModeKey, PersistentDataType.BYTE, (byte) (shadowActive ? 1 : 0));
        bow.setItemMeta(meta);
        return bow;
    }

    private boolean isShadowBow(ItemStack item) {
        if (item == null || item.getType() != Material.BOW || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(bowKey, PersistentDataType.BYTE);
    }

    private boolean isShadowMode(ItemStack item) {
        if (!isShadowBow(item)) return false;
        Byte val = item.getItemMeta().getPersistentDataContainer().get(shadowModeKey, PersistentDataType.BYTE);
        return val != null && val == 1;
    }

    private void registerHardRecipe() {
        NamespacedKey recipeKey = new NamespacedKey(this, "shadow_god_bow_recipe");
        if (Bukkit.getRecipe(recipeKey) != null) {
            Bukkit.removeRecipe(recipeKey);
        }

        ShapedRecipe recipe = new ShapedRecipe(recipeKey, createShadowBow(false));
        recipe.shape(
                "ENE",
                "CBC",
                "DHD"
        );
        recipe.setIngredient('E', Material.ECHO_SHARD);
        recipe.setIngredient('N', Material.NETHER_STAR);
        recipe.setIngredient('C', Material.CRYING_OBSIDIAN);
        recipe.setIngredient('B', Material.BOW);
        recipe.setIngredient('D', Material.DRAGON_BREATH);
        recipe.setIngredient('H', Material.HEAVY_CORE);
        Bukkit.addRecipe(recipe);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        if (!player.hasPermission("shadowgodbow.admin")) {
            player.sendMessage(Component.text("No permission.", NamedTextColor.RED));
            return true;
        }
        player.getInventory().addItem(createShadowBow(true));
        player.sendMessage(Component.text("Shadow God Bow given!", NamedTextColor.LIGHT_PURPLE));
        return true;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (!isShadowBow(item)) return;

        Action action = event.getAction();
        // Shift + Left Click -> Toggle Shadow Mode
        if (player.isSneaking() && (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK)) {
            event.setCancelled(true);
            boolean nextState = !isShadowMode(item);
            ItemStack updated = createShadowBow(nextState);
            player.getInventory().setItemInMainHand(updated);
            player.sendActionBar(Component.text("Shadow Mode: " + (nextState ? "ENABLED" : "DISABLED"),
                    nextState ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.GRAY));
            player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN, 1f, 1.2f);
            return;
        }

        // Shift + Right Click -> Umbra Blink (teleport toward aim)
        if (player.isSneaking() && (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK)) {
            long now = System.currentTimeMillis();
            long cdEnd = blinkCooldown.getOrDefault(player.getUniqueId(), 0L);
            if (now < cdEnd) {
                double left = (cdEnd - now) / 1000.0;
                player.sendActionBar(Component.text(String.format("Umbra Blink CD: %.1fs", left), NamedTextColor.RED));
                return;
            }
            Location dest = player.getTargetBlockExact(18) != null
                    ? player.getTargetBlockExact(18).getLocation().add(0.5, 1, 0.5)
                    : player.getLocation().add(player.getLocation().getDirection().multiply(12));
            dest.setYaw(player.getLocation().getYaw());
            dest.setPitch(player.getLocation().getPitch());

            player.getWorld().spawnParticle(Particle.PORTAL, player.getLocation(), 25, 0.4, 0.8, 0.4, 0.1);
            player.teleport(dest);
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 0, false, false));
            player.getWorld().spawnParticle(Particle.REVERSE_PORTAL, dest, 25, 0.4, 0.8, 0.4, 0.1);
            player.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.8f);
            blinkCooldown.put(player.getUniqueId(), now + 7000L);
        }
    }

    @EventHandler
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player shooter)) return;
        ItemStack bow = event.getBow();
        if (!isShadowMode(bow)) return;

        if (event.getProjectile() instanceof Arrow mainArrow) {
            mainArrow.setMetadata("shadow_arrow", new FixedMetadataValue(this, shooter.getUniqueId().toString()));
            mainArrow.setCritical(true);
        }

        // Phantom Cloak (brief stealth while drawing/shooting)
        shooter.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 40, 0, false, false));

        // Nightfall Volley (2 extra spread arrows on full pull)
        if (event.getForce() >= 0.85f && event.getProjectile() instanceof Projectile proj) {
            Vector baseVel = proj.getVelocity();
            for (double angle : List.of(-0.14, 0.14)) {
                Arrow extra = shooter.launchProjectile(Arrow.class, rotateY(baseVel, angle));
                extra.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                extra.setMetadata("shadow_volley", new FixedMetadataValue(this, shooter.getUniqueId().toString()));
            }
        }
    }

    @EventHandler
    public void onHit(ProjectileHitEvent event) {
        Projectile proj = event.getEntity();
        if (!proj.hasMetadata("shadow_arrow") && !proj.hasMetadata("shadow_volley")) return;

        Location loc = proj.getLocation();
        World world = loc.getWorld();
        world.spawnParticle(Particle.SMOKE, loc, 20, 0.5, 0.5, 0.5, 0.05);

        // Abyssal Pull (pull nearby entities inward)
        for (Entity e : world.getNearbyEntities(loc, 4.5, 4.5, 4.5)) {
            if (e instanceof LivingEntity living && !(e instanceof Player p && proj.hasMetadata("shadow_arrow")
                    && p.getUniqueId().toString().equals(proj.getMetadata("shadow_arrow").get(0).asString()))) {
                Vector pull = loc.toVector().subtract(e.getLocation().toVector()).multiply(0.35);
                pull.setY(Math.max(pull.getY(), 0.15));
                e.setVelocity(e.getVelocity().add(pull));
                living.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1, false, false));
                living.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 60, 0, false, false));
            }
        }

        if (event.getHitEntity() instanceof LivingEntity target) {
            markedUntil.put(target.getUniqueId(), System.currentTimeMillis() + 4000L);
            target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0, false, false));
        }
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Projectile proj && event.getEntity() instanceof LivingEntity target) {
            if (proj.hasMetadata("shadow_volley")) {
                event.setDamage(event.getDamage() * 0.5);
            }
            if (proj.hasMetadata("shadow_arrow")) {
                // Void Pierce bonus (ignores partial armor reduction feel)
                event.setDamage(event.getDamage() * 1.25);
            }
        }

        // Eclipse Mark bonus damage
        long markEnd = markedUntil.getOrDefault(event.getEntity().getUniqueId(), 0L);
        if (System.currentTimeMillis() < markEnd) {
            event.setDamage(event.getDamage() * 1.2);
        }
    }

    @EventHandler
    public void onKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        if (isShadowMode(killer.getInventory().getItemInMainHand())) {
            // Soul Drain
            killer.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 1, false, false));
            killer.setFoodLevel(Math.min(20, killer.getFoodLevel() + 4));
        }
    }

    private Vector rotateY(Vector v, double angleRad) {
        double cos = Math.cos(angleRad);
        double sin = Math.sin(angleRad);
        double x = v.getX() * cos - v.getZ() * sin;
        double z = v.getX() * sin + v.getZ() * cos;
        return new Vector(x, v.getY(), z);
    }
}
