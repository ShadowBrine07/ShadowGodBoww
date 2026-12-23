package com.shadowbrine.shadowgodbow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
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
    private NamespacedKey godModeKey;
    private NamespacedKey bomberModeKey;
    private NamespacedKey bowTierKey; // 1: Base, 2: Bomber, 3: Shadow, 4: God, 5: Ultimate God
    private final Map<UUID, Long> blinkCooldown = new HashMap<>();
    private final Map<UUID, Long> markedUntil = new HashMap<>();

    @Override
    public void onEnable() {
        bowKey = new NamespacedKey(this, "shadow_god_bow");
        shadowModeKey = new NamespacedKey(this, "shadow_mode");
        godModeKey = new NamespacedKey(this, "god_mode");
        bomberModeKey = new NamespacedKey(this, "bomber_mode");
        bowTierKey = new NamespacedKey(this, "bow_tier");

        Bukkit.getPluginManager().registerEvents(this, this);
        registerCraftingRecipes();

        // Action Bar Repeating Task
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                ItemStack item = p.getInventory().getItemInMainHand();
                if (!isShadowBow(item)) continue;

                Component modeText = Component.empty();
                boolean active = false;

                if (isShadowMode(item)) {
                    modeText = modeText.append(Component.text("SHADOW ", NamedTextColor.LIGHT_PURPLE));
                    active = true;
                }
                if (isGodMode(item)) {
                    modeText = modeText.append(Component.text("GOD ", NamedTextColor.GOLD));
                    active = true;
                }
                if (isBomberMode(item)) {
                    modeText = modeText.append(Component.text("BOMBER ", NamedTextColor.RED));
                    active = true;
                }

                if (!active) {
                    modeText = Component.text("IDLE ", NamedTextColor.GRAY);
                }

                long now = System.currentTimeMillis();
                long cdEnd = blinkCooldown.getOrDefault(p.getUniqueId(), 0L);
                long leftSec = Math.max(0, (cdEnd - now) / 1000);

                Component cooldownText = Component.text("| Blink CD: " + leftSec + "s", NamedTextColor.YELLOW);

                p.sendActionBar(modeText.append(cooldownText));
            }
        }, 0L, 10L);
    }

    private ItemStack buildBow(int tier, boolean shadow, boolean god, boolean bomber) {
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();
        
        String tierName = tier == 5 ? "Ultimate God Bow" : (tier == 4 ? "God Bow" : (tier == 3 ? "Shadow Bow" : (tier == 2 ? "Bomber Bow" : "Base Bow")));
        meta.displayName(Component.text(tierName, NamedTextColor.DARK_PURPLE));
        
        meta.lore(List.of(
                Component.text("Tier: " + tierName, NamedTextColor.GRAY),
                Component.text("Shift + Left Click: Cycle Modes", NamedTextColor.DARK_GRAY),
                Component.text("Shift + Right Click: Umbra Blink", NamedTextColor.DARK_GRAY)
        ));
        
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(bowKey, PersistentDataType.BYTE, (byte) 1);
        meta.getPersistentDataContainer().set(bowTierKey, PersistentDataType.INTEGER, tier);
        meta.getPersistentDataContainer().set(shadowModeKey, PersistentDataType.BYTE, (byte) (shadow ? 1 : 0));
        meta.getPersistentDataContainer().set(godModeKey, PersistentDataType.BYTE, (byte) (god ? 1 : 0));
        meta.getPersistentDataContainer().set(bomberModeKey, PersistentDataType.BYTE, (byte) (bomber ? 1 : 0));
        
        bow.setItemMeta(meta);
        return bow;
    }

    private boolean isShadowBow(ItemStack item) {
        if (item == null || item.getType() != Material.BOW || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(bowKey, PersistentDataType.BYTE);
    }

    private int getBowTier(ItemStack item) {
        if (!isShadowBow(item)) return 0;
        Integer tier = item.getItemMeta().getPersistentDataContainer().get(bowTierKey, PersistentDataType.INTEGER);
        return tier != null ? tier : 0;
    }

    private boolean hasTier(ItemStack item, int requiredTier) {
        return getBowTier(item) >= requiredTier;
    }

    private boolean isShadowMode(ItemStack item) {
        if (!isShadowBow(item)) return false;
        Byte val = item.getItemMeta().getPersistentDataContainer().get(shadowModeKey, PersistentDataType.BYTE);
        return val != null && val == 1;
    }

    private boolean isGodMode(ItemStack item) {
        if (!isShadowBow(item)) return false;
        Byte val = item.getItemMeta().getPersistentDataContainer().get(godModeKey, PersistentDataType.BYTE);
        return val != null && val == 1;
    }

    private boolean isBomberMode(ItemStack item) {
        if (!isShadowBow(item)) return false;
        Byte val = item.getItemMeta().getPersistentDataContainer().get(bomberModeKey, PersistentDataType.BYTE);
        return val != null && val == 1;
    }

    private void registerCraftingRecipes() {
        Bukkit.removeRecipe(new NamespacedKey(this, "bomber_bow"));
        Bukkit.removeRecipe(new NamespacedKey(this, "shadow_bow"));
        Bukkit.removeRecipe(new NamespacedKey(this, "god_bow"));
        Bukkit.removeRecipe(new NamespacedKey(this, "ultimate_god_bow"));

        // 1. Bomber Bow Recipe (Bow + Gunpowder)
        ShapedRecipe bomberRecipe = new ShapedRecipe(new NamespacedKey(this, "bomber_bow"), buildBow(2, false, false, true));
        bomberRecipe.shape(" G ", "GBG", " G ");
        bomberRecipe.setIngredient('G', Material.GUNPOWDER);
        bomberRecipe.setIngredient('B', Material.BOW);
        Bukkit.addRecipe(bomberRecipe);

        // 2. Shadow Bow Recipe
        ShapedRecipe shadowRecipe = new ShapedRecipe(new NamespacedKey(this, "shadow_bow"), buildBow(3, true, false, false));
        shadowRecipe.shape("ENE", "CBC", "DHD");
        shadowRecipe.setIngredient('E', Material.ECHO_SHARD);
        shadowRecipe.setIngredient('N', Material.NETHER_STAR);
        shadowRecipe.setIngredient('C', Material.CRYING_OBSIDIAN);
        shadowRecipe.setIngredient('B', Material.BOW);
        shadowRecipe.setIngredient('D', Material.DRAGON_BREATH);
        shadowRecipe.setIngredient('H', Material.HEAVY_CORE);
        Bukkit.addRecipe(shadowRecipe);

        // 3. God Bow Recipe (Bow + Nether Star + Totem)
        ShapedRecipe godRecipe = new ShapedRecipe(new NamespacedKey(this, "god_bow"), buildBow(4, false, true, false));
        godRecipe.shape(" T ", "NBN", "   ");
        godRecipe.setIngredient('T', Material.TOTEM_OF_UNDYING);
        godRecipe.setIngredient('N', Material.NETHER_STAR);
        godRecipe.setIngredient('B', Material.BOW);
        Bukkit.addRecipe(godRecipe);

        // 4. Ultimate God Bow Recipe (Combines Bomber, Shadow, and God Bows)
        ShapedRecipe ultimateRecipe = new ShapedRecipe(new NamespacedKey(this, "ultimate_god_bow"), buildBow(5, true, true, true));
        ultimateRecipe.shape(" S ", "GBO", "   ");
        // Eek tarike se, yahan placeholder ingredients use ho sakte hain ya logic implement hota hai
        // Paper mein custom ingredients ke liye RecipeChoice.ExactChoice lagta hai. 
        ultimateRecipe.setIngredient('S', new org.bukkit.inventory.RecipeChoice.ExactChoice(buildBow(3, true, false, false)));
        ultimateRecipe.setIngredient('B', new org.bukkit.inventory.RecipeChoice.ExactChoice(buildBow(2, false, false, true)));
        ultimateRecipe.setIngredient('O', new org.bukkit.inventory.RecipeChoice.ExactChoice(buildBow(4, false, true, false)));
        Bukkit.addRecipe(ultimateRecipe);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        if (!player.hasPermission("shadowgodbow.admin")) {
            player.sendMessage(Component.text("No permission.", NamedTextColor.RED));
            return true;
        }
        player.getInventory().addItem(buildBow(5, true, true, true));
        player.sendMessage(Component.text("Ultimate God Bow given!", NamedTextColor.LIGHT_PURPLE));
        return true;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (!isShadowBow(item)) return;

        Action action = event.getAction();
        if (player.isSneaking() && (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK)) {
            event.setCancelled(true);
            int tier = getBowTier(item);
            boolean s = isShadowMode(item);
            boolean g = isGodMode(item);
            boolean b = isBomberMode(item);

            ItemStack next;
            if (tier >= 4) { // God Bow & Ultimate God Bow cycle all
                if (s && !g && !b) next = buildBow(tier, false, true, false);
                else if (!s && g && !b) next = buildBow(tier, false, false, true);
                else next = buildBow(tier, true, false, false);
            } else if (tier == 3) {
                next = buildBow(3, !s, false, false);
            } else if (tier == 2) {
                next = buildBow(2, false, false, !b);
            } else {
                return;
            }

            player.getInventory().setItemInMainHand(next);
            player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN, 1f, 1.2f);
            return;
        }

        if (player.isSneaking() && (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK)) {
            long now = System.currentTimeMillis();
            long cdEnd = blinkCooldown.getOrDefault(player.getUniqueId(), 0L);
            if (now < cdEnd) return;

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
        if (!isShadowBow(bow)) return;

        if (event.getProjectile() instanceof Arrow mainArrow) {
            mainArrow.setMetadata("shadow_arrow", new FixedMetadataValue(this, shooter.getUniqueId().toString()));
            mainArrow.setCritical(true);
            if (isGodMode(bow)) mainArrow.setMetadata("god_arrow", new FixedMetadataValue(this, true));
            if (isBomberMode(bow)) mainArrow.setMetadata("bomber_arrow", new FixedMetadataValue(this, true));
        }

        if (hasTier(bow, 3)) {
            shooter.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 40, 0, false, false));
        }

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

        if (proj.hasMetadata("bomber_arrow")) {
            world.spawnEntity(loc, EntityType.CREEPER);
            world.createExplosion(loc, 6.0F);
        }

        if (event.getHitEntity() instanceof LivingEntity target) {
            markedUntil.put(target.getUniqueId(), System.currentTimeMillis() + 4000L);
            target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0, false, false));
            if (proj.hasMetadata("god_arrow")) {
                target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 2, false, false));
            }
        }
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Projectile proj && event.getEntity() instanceof LivingEntity target) {
            if (proj.hasMetadata("shadow_volley")) {
                event.setDamage(event.getDamage() * 0.5);
            }
            if (proj.hasMetadata("shadow_arrow")) {
                event.setDamage(event.getDamage() * 1.25);
            }
        }

        long markEnd = markedUntil.getOrDefault(event.getEntity().getUniqueId(), 0L);
        if (System.currentTimeMillis() < markEnd) {
            event.setDamage(event.getDamage() * 1.2);
        }
    }

    @EventHandler
    public void onKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        ItemStack hand = killer.getInventory().getItemInMainHand();
        if (isShadowMode(hand)) {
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
