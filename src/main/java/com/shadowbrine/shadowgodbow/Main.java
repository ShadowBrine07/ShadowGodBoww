package com.shadowbrine.shadowgodbow;

import org.bukkit.*;
import org.bukkit.advancement.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;

public class Main extends JavaPlugin implements Listener, TabCompleter {

    public static final String TYPE_BOMBER = "bomber", TYPE_SHADOW = "shadow", TYPE_GOD = "god", TYPE_ULTIMATE = "ultimate", TYPE_COSMIC = "cosmic";
    public static final String MODE_BOMBER = "BOMBER", MODE_SHADOW = "SHADOW", MODE_GOD = "GOD", MODE_ULTIMATE = "ULTIMATE";
    public static final String COSMIC_UNIVERSAL = "UNIVERSAL", COSMIC_DOMAIN = "DOMAIN", COSMIC_DESTRUCTION = "DESTRUCTION";
    private static final int R = 25;

    private record Domain(UUID owner, World w, Location c, Set<Long> shell, long exp) {}

    private NamespacedKey bowKey, ultKey, cosKey, autoKey;
    private SlaveListener slaves;
    private AutoBowListener autoBow;
    private final List<Domain> domains = new ArrayList<>();
    private final Map<UUID, Long> cd = new HashMap<>();
    private final Map<UUID, BukkitTask> strikes = new HashMap<>();
    private final Set<UUID> buffed = new HashSet<>();
    private final Random rnd = new Random();
    private BukkitTask buffTask;

    @Override
    public void onEnable() {
        bowKey = new NamespacedKey(this, "bow_type");
        ultKey = new NamespacedKey(this, "ult_mode");
        cosKey = new NamespacedKey(this, "cosmic_mode");
        autoKey = new NamespacedKey(this, "auto_arrow");
        registerRecipes();
        PluginCommand cmd = getCommand("godbow");
        if (cmd != null) { cmd.setExecutor(this); cmd.setTabCompleter(this); }
        slaves = new SlaveListener(this);
        autoBow = new AutoBowListener(this);
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(slaves, this);
        Bukkit.getPluginManager().registerEvents(autoBow, this);
        buffTask = Bukkit.getScheduler().runTaskTimer(this, this::syncBuffs, 10L, 10L);
    }

    @Override
    public void onDisable() {
        if (buffTask != null) buffTask.cancel();
        strikes.values().forEach(t -> { if (t != null) t.cancel(); }); strikes.clear();
        buffed.forEach(id -> { Player p = Bukkit.getPlayer(id); if (p != null) clearBuffs(p); }); buffed.clear();
        if (autoBow != null) autoBow.cleanup();
        if (slaves != null) slaves.cleanup();
        cleanupDomains();
    }

    private void syncBuffs() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (hasCosmic(p)) { applyBuffs(p); buffed.add(p.getUniqueId()); }
            else if (buffed.remove(p.getUniqueId())) clearBuffs(p);
        }
    }

    private boolean hasCosmic(Player p) {
        PlayerInventory inv = p.getInventory();
        if (isCosmicBow(inv.getItemInMainHand()) || isCosmicBow(inv.getItemInOffHand())) return true;
        for (ItemStack it : inv.getContents()) if (isCosmicBow(it)) return true;
        return false;
    }

    private void applyBuffs(Player p) {
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, PotionEffect.INFINITE_DURATION, 99, false, false, true));
        p.addPotionEffect(new PotionEffect(PotionEffectType.HEALTH_BOOST, PotionEffect.INFINITE_DURATION, 49, false, false, true));
    }

    private void clearBuffs(Player p) { p.removePotionEffect(PotionEffectType.RESISTANCE); p.removePotionEffect(PotionEffectType.HEALTH_BOOST); }

    @EventHandler public void onJoin(PlayerJoinEvent e) { grantJoinUnlocks(e.getPlayer()); syncBuffs(); }
    @EventHandler public void onDrop(PlayerDropItemEvent e) { Bukkit.getScheduler().runTask(this, this::syncBuffs); }
    @EventHandler public void onQuit(PlayerQuitEvent e) { buffed.remove(e.getPlayer().getUniqueId()); clearBuffs(e.getPlayer()); }

    public void grantJoinUnlocks(Player p) {
        for (String id : List.of("bomber_bow", "shadow_bow", "god_bow", "cosmic_bow", "ultimate_bow"))
            p.discoverRecipe(new NamespacedKey(this, id));
        for (Iterator<Advancement> it = Bukkit.advancementIterator(); it.hasNext(); ) {
            Advancement a = it.next();
            if (a.getKey().getKey().startsWith("recipes/")) {
                AdvancementProgress pr = p.getAdvancementProgress(a);
                pr.getRemainingCriteria().forEach(pr::awardCriteria);
            }
        }
    }

    private static long pack(int x, int y, int z) { return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL); }

    public void spawnCosmicDomain(Player owner, Location c) {
        World w = c.getWorld(); if (w == null) return;
        Set<Long> shell = new HashSet<>();
        int cx = c.getBlockX(), cy = c.getBlockY(), cz = c.getBlockZ(), rOut = R * R, rIn = (R - 1) * (R - 1);
        for (int dx = -R; dx <= R; dx++) for (int dy = -R; dy <= R; dy++) for (int dz = -R; dz <= R; dz++) {
            int d = dx * dx + dy * dy + dz * dz;
            if (d <= rOut && d >= rIn) {
                Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
                if (b.getType() == Material.AIR) { b.setType(Material.BLACK_CONCRETE, false); shell.add(pack(b.getX(), b.getY(), b.getZ())); }
            }
        }
        Domain dom = new Domain(owner.getUniqueId(), w, c.clone(), shell, System.currentTimeMillis() + 15_000L);
        domains.add(dom); ghostPass(owner, dom);
        if (slaves != null) slaves.spawnCosmicWardens(owner, c);
        startStrike15s(owner, c); shower(owner, c);
        owner.sendActionBar(ChatColor.DARK_PURPLE + "✦ DOMAIN + 15s STRIKE + METEORS + ARROWS ✦");
    }

    private void shower(Player owner, Location c) {
        World w = c.getWorld(); if (w == null) return;
        for (int i = 0; i < 10; i++) {
            Fireball fb = w.spawn(c.clone().add((rnd.nextDouble() - 0.5) * 24, 16 + rnd.nextDouble() * 6, (rnd.nextDouble() - 0.5) * 24), Fireball.class);
            fb.setShooter(owner); fb.setDirection(new Vector(0, -1, 0)); fb.setYield(6f);
        }
        for (int i = 0; i < 24; i++) {
            double ang = (Math.PI * 2 * i) / 24.0;
            Arrow a = w.spawn(c.clone().add(Math.cos(ang) * 6, 12, Math.sin(ang) * 6), Arrow.class);
            a.setShooter(owner); a.setCritical(true); a.setDamage(25.0); a.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
            a.setVelocity(new Vector(Math.cos(ang) * 0.4, -2.2, Math.sin(ang) * 0.4));
        }
    }

    private void startStrike15s(Player owner, Location c) {
        BukkitTask prev = strikes.remove(owner.getUniqueId()); if (prev != null) prev.cancel();
        World w = c.getWorld(); if (w == null) return;
        strikes.put(owner.getUniqueId(), Bukkit.getScheduler().runTaskTimer(this, new Runnable() {
            int left = 15;
            @Override public void run() {
                if (!owner.isOnline() || left-- <= 0) { BukkitTask cur = strikes.remove(owner.getUniqueId()); if (cur != null) cur.cancel(); return; }
                for (LivingEntity le : w.getLivingEntities()) {
                    if (le.getUniqueId().equals(owner.getUniqueId()) || (slaves != null && slaves.isProtectedSlave(le, owner.getUniqueId()))) continue;
                    if (le.getLocation().distanceSquared(c) <= 90 * 90) { w.strikeLightningEffect(le.getLocation()); le.damage(35.0, owner); }
                }
            }
        }, 0L, 20L));
    }

    public void triggerCosmicDestruction(Player owner, Location c) {
        World w = c.getWorld(); if (w == null) return;
        for (int i = 0; i < 24; i++) {
            Location p = c.clone().add((rnd.nextDouble() - 0.5) * 28, rnd.nextDouble() * 6, (rnd.nextDouble() - 0.5) * 28);
            w.createExplosion(p, 12f, true, true, owner);
            TNTPrimed tnt = (TNTPrimed) w.spawnEntity(p.clone().add(0, 8, 0), EntityType.TNT);
            tnt.setFuseTicks(15); tnt.setSource(owner);
        }
        for (Entity e : w.getNearbyEntities(c, 30, 30, 30))
            if (e instanceof LivingEntity le && !le.getUniqueId().equals(owner.getUniqueId()) && (slaves == null || !slaves.isProtectedSlave(le, owner.getUniqueId()))) le.damage(9999.0, owner);
        owner.sendActionBar(ChatColor.DARK_RED + "☢ COSMIC DESTRUCTION ☢");
    }

    public void triggerUltimateAbility(Player owner, Location loc) {
        World w = owner.getWorld();
        Location base = loc != null ? loc : owner.getLocation().add(owner.getLocation().getDirection().multiply(12));
        for (int i = 0; i < 6; i++) {
            Fireball fb = w.spawn(base.clone().add((i - 2.5) * 2.5, 14, ((i % 2) - 0.5) * 4), Fireball.class);
            fb.setShooter(owner); fb.setDirection(new Vector(0, -1, 0)); fb.setYield(6f);
        }
        w.strikeLightning(base);
        owner.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 2));
    }

    public void tickDomains() {
        long now = System.currentTimeMillis();
        domains.removeIf(d -> {
            if (now >= d.exp) { removeSphere(d); return true; }
            Player owner = Bukkit.getPlayer(d.owner);
            if (owner != null && owner.isOnline()) {
                ghostPass(owner, d);
                for (Entity e : d.w.getNearbyEntities(d.c, R, R, R))
                    if (e instanceof LivingEntity le && !le.getUniqueId().equals(owner.getUniqueId()) && (slaves == null || !slaves.isProtectedSlave(le, owner.getUniqueId()))) le.damage(9999.0, owner);
            }
            return false;
        });
    }

    private void ghostPass(Player owner, Domain d) {
        if (!owner.getWorld().equals(d.w)) return;
        Location p = owner.getLocation();
        int px = p.getBlockX(), py = p.getBlockY(), pz = p.getBlockZ();
        for (int dx = -3; dx <= 3; dx++) for (int dy = -2; dy <= 3; dy++) for (int dz = -3; dz <= 3; dz++)
            if (d.shell.contains(pack(px + dx, py + dy, pz + dz)))
                owner.sendBlockChange(d.w.getBlockAt(px + dx, py + dy, pz + dz).getLocation(), Material.AIR.createBlockData());
    }

    private void removeSphere(Domain d) {
        int cx = d.c.getBlockX(), cy = d.c.getBlockY(), cz = d.c.getBlockZ();
        for (int dx = -R; dx <= R; dx++) for (int dy = -R; dy <= R; dy++) for (int dz = -R; dz <= R; dz++)
            if (d.shell.contains(pack(cx + dx, cy + dy, cz + dz))) {
                Block b = d.w.getBlockAt(cx + dx, cy + dy, cz + dz);
                if (b.getType() == Material.BLACK_CONCRETE) b.setType(Material.AIR, false);
            }
    }

    public void cleanupDomains() { domains.forEach(this::removeSphere); domains.clear(); }
    public NamespacedKey getAutoKey() { return autoKey; }
    public String getBowType(ItemStack i) { return (i == null || !i.hasItemMeta()) ? null : i.getItemMeta().getPersistentDataContainer().get(bowKey, PersistentDataType.STRING); }
    public boolean isUltimate(ItemStack i) { return TYPE_ULTIMATE.equals(getBowType(i)); }
    public boolean isCosmicBow(ItemStack i) { return TYPE_COSMIC.equals(getBowType(i)); }
    public String getUltMode(ItemStack i) { return getStr(i, ultKey, MODE_ULTIMATE); }
    public void setUltMode(ItemStack i, String m) { setStr(i, ultKey, m); }
    public String getCosmicMode(ItemStack i) { return getStr(i, cosKey, COSMIC_UNIVERSAL); }
    public void setCosmicMode(ItemStack i, String m) { setStr(i, cosKey, m); }
    private String getStr(ItemStack i, NamespacedKey k, String def) { return (i == null || !i.hasItemMeta()) ? def : Objects.toString(i.getItemMeta().getPersistentDataContainer().get(k, PersistentDataType.STRING), def); }
    private void setStr(ItemStack i, NamespacedKey k, String v) { if (i != null && i.hasItemMeta()) { ItemMeta m = i.getItemMeta(); m.getPersistentDataContainer().set(k, PersistentDataType.STRING, v); i.setItemMeta(m); } }

    public ItemStack createBow(String type) {
        String norm = type.toLowerCase(Locale.ROOT);
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta(); if (meta == null) return bow;
        List<String> lore = switch (norm) {
            case TYPE_BOMBER -> { meta.setDisplayName(ChatColor.RED + "" + ChatColor.BOLD + "✦ Bomber Bow ✦"); yield List.of(ChatColor.RED + "☄ Creeper + 50 TNT (Y+10)", ChatColor.YELLOW + "▸ Shift+F: Shockwave"); }
            case TYPE_SHADOW -> { meta.setDisplayName(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "✦ Shadow Bow ✦"); yield List.of(ChatColor.LIGHT_PURPLE + "☠ Hard Slaves (50 HP/ATK)", ChatColor.YELLOW + "▸ Shift+F: Blink"); }
            case TYPE_GOD -> { meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "✦ God Bow ✦"); yield List.of(ChatColor.AQUA + "⚡ 50% HP + 50s Glow", ChatColor.YELLOW + "▸ Shift+F: Smite"); }
            case TYPE_COSMIC -> { meta.setDisplayName(ChatColor.DARK_AQUA + "" + ChatColor.BOLD + "✦ Cosmic Bow ✦"); yield List.of(ChatColor.AQUA + "∞ Res 100 + HP Boost 50", ChatColor.DARK_PURPLE + "◉ Left: Domain/Destruction"); }
            default -> { norm = TYPE_ULTIMATE; meta.setDisplayName(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "✦ Ultimate God Bow ✦"); yield List.of(ChatColor.GOLD + "🔥 Barrage + One-Shot + Auto", ChatColor.YELLOW + "▸ Shift+Left: Modes"); }
        };
        meta.setLore(lore);
        meta.addEnchant(Enchantment.POWER, 7, true); meta.addEnchant(Enchantment.UNBREAKING, 6, true); meta.addEnchant(Enchantment.INFINITY, 1, true);
        meta.setUnbreakable(true); meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        meta.getPersistentDataContainer().set(bowKey, PersistentDataType.STRING, norm);
        meta.getPersistentDataContainer().set(ultKey, PersistentDataType.STRING, MODE_ULTIMATE);
        meta.getPersistentDataContainer().set(cosKey, PersistentDataType.STRING, COSMIC_UNIVERSAL);
        bow.setItemMeta(meta); return bow;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Action act = e.getAction(); if (act == Action.PHYSICAL) return;
        Player p = e.getPlayer(); ItemStack hand = p.getInventory().getItemInMainHand();
        if (TYPE_COSMIC.equals(getBowType(hand)) && !p.isSneaking() && (act == Action.LEFT_CLICK_AIR || act == Action.LEFT_CLICK_BLOCK)) {
            long now = System.currentTimeMillis(); if (now - cd.getOrDefault(p.getUniqueId(), 0L) < 4000L) return;
            cd.put(p.getUniqueId(), now);
            if (COSMIC_DESTRUCTION.equals(getCosmicMode(hand))) triggerCosmicDestruction(p, p.getLocation()); else spawnCosmicDomain(p, p.getLocation());
        }
    }

    @EventHandler
    public void onBowSkill(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer(); if (!p.isSneaking()) return;
        String type = getBowType(p.getInventory().getItemInMainHand()); if (type == null) return;
        e.setCancelled(true);
        switch (type) {
            case TYPE_ULTIMATE -> triggerUltimateAbility(p, null);
            case TYPE_COSMIC -> spawnCosmicDomain(p, p.getLocation());
            case TYPE_GOD -> { p.getWorld().strikeLightning(p.getLocation().add(p.getLocation().getDirection().multiply(6))); p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 160, 2)); }
            case TYPE_SHADOW -> p.teleport(p.getLocation().add(p.getLocation().getDirection().multiply(9)));
            case TYPE_BOMBER -> p.getWorld().getNearbyEntities(p.getLocation(), 7, 7, 7).forEach(en -> {
                if (en instanceof LivingEntity le && !le.equals(p)) { le.setVelocity(le.getLocation().toVector().subtract(p.getLocation().toVector()).normalize().multiply(1.8).setY(0.8)); le.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 100, 1)); }
            });
        }
    }

    private void registerRecipes() {
        for (var e : Map.of("bomber_bow", TYPE_BOMBER, "shadow_bow", TYPE_SHADOW, "god_bow", TYPE_GOD, "cosmic_bow", TYPE_COSMIC, "ultimate_bow", TYPE_ULTIMATE).entrySet()) {
            Material core = switch (e.getValue()) { case TYPE_BOMBER -> Material.TNT; case TYPE_SHADOW -> Material.ECHO_SHARD; case TYPE_GOD -> Material.DIAMOND_BLOCK; case TYPE_COSMIC -> Material.NETHER_STAR; default -> Material.DRAGON_EGG; };
            NamespacedKey key = new NamespacedKey(this, e.getKey()); Bukkit.removeRecipe(key);
            ShapedRecipe r = new ShapedRecipe(key, createBow(e.getValue())); r.shape(" SB", "S B", " SB"); r.setIngredient('S', Material.STRING); r.setIngredient('B', core);
            Bukkit.addRecipe(r);
        }
    }

    @EventHandler
    public void onOneShot(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && e.getEntity() instanceof LivingEntity t) {
            ItemStack h = p.getInventory().getItemInMainHand();
            if (TYPE_ULTIMATE.equals(getBowType(h)) && p.isSneaking() && h.getType() == Material.BOW) t.setHealth(0.0);
        }
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length < 1) { s.sendMessage(ChatColor.YELLOW + "Usage: /godbow <player> <bomber|shadow|god|cosmic|ultimate>"); return true; }
        Player t = Bukkit.getPlayerExact(a[0]); if (t == null) { s.sendMessage(ChatColor.RED + "Player not found."); return true; }
        String tier = a.length >= 2 ? a[1].toLowerCase(Locale.ROOT) : TYPE_ULTIMATE;
        t.getInventory().addItem(createBow(tier)); grantJoinUnlocks(t); syncBuffs();
        s.sendMessage(ChatColor.GREEN + "Gave " + tier + " bow to " + t.getName()); return true;
    }

    @Override public List<String> onTabComplete(CommandSender s, Command c, String alias, String[] a) {
        if (a.length == 1) return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), a[0]);
        if (a.length == 2) return filter(List.of("bomber", "shadow", "god", "cosmic", "ultimate"), a[1]);
        return Collections.emptyList();
    }

    private List<String> filter(List<String> list, String p) { String low = p.toLowerCase(Locale.ROOT); return list.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(low)).toList(); }
}
