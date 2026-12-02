package pl.skypvp.skalka;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.entity.TextDisplay;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public final class SkalkaManager {

    public enum State { NONE, ALIVE, RESPAWNING }

    private static final LegacyComponentSerializer SERIALIZER =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    private final SkalkaPlugin plugin;
    private final NamespacedKey tagKey;
    private final Random random = new Random();

    private final List<SpawnPoint> points = new ArrayList<>();
    private final List<DropEntry> drops = new ArrayList<>();
    private final Map<UUID, Double> damage = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();

    private File locationsFile;
    private File dropsFile;

    private BossBar bar;
    private boolean barVisible;
    private BukkitTask task;

    private State state = State.NONE;
    private SpawnPoint current;
    private SpawnPoint lastPoint;
    private EnderCrystal crystal;
    private TextDisplay hologram;
    private World ticketWorld;
    private int ticketX;
    private int ticketZ;
    private double hp;
    private double maxHp = 1000;
    private long respawnAt;
    private long respawnTotalMillis = 60_000L;

    public SkalkaManager(SkalkaPlugin plugin) {
        this.plugin = plugin;
        this.tagKey = new NamespacedKey(plugin, "skalka");
    }

    // ------------------------------------------------------------------ start / stop

    public void start() {
        locationsFile = new File(plugin.getDataFolder(), "locations.yml");
        dropsFile = new File(plugin.getDataFolder(), "drops.yml");
        loadFiles();

        bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        applyBarStyle();

        long delay = Math.max(1, plugin.getConfig().getInt("startup-delay-seconds", 10)) * 20L;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (state == State.NONE) {
                spawnAt(null);
            }
        }, delay);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        removeEntities();
        setBarVisible(false);
    }

    public void reload() {
        loadFiles();
        applyBarStyle();
    }

    // ------------------------------------------------------------------ pliki

    private void loadFiles() {
        points.clear();
        if (locationsFile.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(locationsFile);
            for (String s : y.getStringList("locations")) {
                SpawnPoint p = SpawnPoint.parse(s);
                if (p != null) {
                    points.add(p);
                }
            }
        }
        drops.clear();
        if (dropsFile.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(dropsFile);
            ConfigurationSection section = y.getConfigurationSection("drops");
            if (section != null) {
                for (String key : section.getKeys(false)) {
                    ItemStack item = section.getItemStack(key + ".item");
                    double chance = section.getDouble(key + ".chance", 100.0);
                    if (item != null && !item.getType().isAir()) {
                        drops.add(new DropEntry(item, chance));
                    }
                }
            }
        }
    }

    private void saveLocations() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> list = new ArrayList<>();
        for (SpawnPoint p : points) {
            list.add(p.serialize());
        }
        y.set("locations", list);
        try {
            y.save(locationsFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Nie udało się zapisać locations.yml: " + e.getMessage());
        }
    }

    public void saveDrops() {
        YamlConfiguration y = new YamlConfiguration();
        for (int i = 0; i < drops.size(); i++) {
            y.set("drops." + i + ".item", drops.get(i).item());
            y.set("drops." + i + ".chance", drops.get(i).chance());
        }
        try {
            y.save(dropsFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Nie udało się zapisać drops.yml: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ lokalizacje

    public List<SpawnPoint> points() {
        return points;
    }

    public List<DropEntry> drops() {
        return drops;
    }

    public int addPoint(Location l) {
        points.add(new SpawnPoint(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ()));
        saveLocations();
        if (state == State.NONE) {
            spawnAt(null);
        }
        return points.size();
    }

    public boolean removePoint(int number) {
        if (number < 1 || number > points.size()) {
            return false;
        }
        points.remove(number - 1);
        saveLocations();
        return true;
    }

    // ------------------------------------------------------------------ skałka

    public boolean isCrystal(Entity entity) {
        return crystal != null && entity != null && entity.getUniqueId().equals(crystal.getUniqueId());
    }

    public boolean allowProjectiles() {
        return plugin.getConfig().getBoolean("allow-projectiles", true);
    }

    public State state() {
        return state;
    }

    /** Stawia skałkę. forced = konkretna lokalizacja albo null dla losowej. */
    public boolean spawnAt(SpawnPoint forced) {
        removeEntities();

        SpawnPoint chosen = forced;
        if (chosen == null) {
            List<SpawnPoint> valid = new ArrayList<>();
            for (SpawnPoint p : points) {
                if (p.toLocation() != null) {
                    valid.add(p);
                }
            }
            if (valid.size() > 1 && lastPoint != null) {
                valid.remove(lastPoint);
            }
            if (!valid.isEmpty()) {
                chosen = valid.get(random.nextInt(valid.size()));
            }
        }
        if (chosen == null || chosen.toLocation() == null) {
            state = State.NONE;
            current = null;
            setBarVisible(false);
            return false;
        }

        maxHp = Math.max(1.0, plugin.getConfig().getDouble("hp", 1000));
        hp = maxHp;
        damage.clear();
        names.clear();
        current = chosen;
        state = State.ALIVE;
        createEntities(chosen);
        applyBarStyle();
        setBarVisible(plugin.getConfig().getBoolean("bossbar.enabled", true));
        updateHologram();
        updateBar();
        return true;
    }

    private void createEntities(SpawnPoint point) {
        Location loc = point.toLocation();
        if (loc == null) {
            return;
        }
        World world = loc.getWorld();
        ticketX = loc.getBlockX() >> 4;
        ticketZ = loc.getBlockZ() >> 4;
        ticketWorld = world;
        world.addPluginChunkTicket(ticketX, ticketZ, plugin);
        world.getChunkAt(ticketX, ticketZ);

        crystal = world.spawn(loc, EnderCrystal.class, c -> {
            c.setShowingBottom(false);
            c.setPersistent(false);
            c.getPersistentDataContainer().set(tagKey, PersistentDataType.BYTE, (byte) 1);
        });

        if (plugin.getConfig().getBoolean("hologram.enabled", true)) {
            Location hl = loc.clone().add(0, plugin.getConfig().getDouble("hologram.y-offset", 2.8), 0);
            hologram = world.spawn(hl, TextDisplay.class, t -> {
                t.setBillboard(Display.Billboard.CENTER);
                t.setPersistent(false);
            });
        }
    }

    private void removeEntities() {
        if (crystal != null) {
            if (crystal.isValid()) {
                crystal.remove();
            }
            crystal = null;
        }
        if (hologram != null) {
            if (hologram.isValid()) {
                hologram.remove();
            }
            hologram = null;
        }
        if (ticketWorld != null) {
            ticketWorld.removePluginChunkTicket(ticketX, ticketZ, plugin);
            ticketWorld = null;
        }
    }

    /** Zadaje obrażenia skałce. Wywoływane z listenera. */
    public void damage(Player attacker, double raw) {
        if (state != State.ALIVE) {
            return;
        }
        var cfg = plugin.getConfig();
        double dmg = raw * cfg.getDouble("damage-multiplier", 1.0);
        double cap = cfg.getDouble("max-damage-per-hit", 0);
        if (cap > 0) {
            dmg = Math.min(dmg, cap);
        }
        if (dmg <= 0) {
            return;
        }
        double applied = Math.min(dmg, hp);
        hp -= applied;
        damage.merge(attacker.getUniqueId(), applied, Double::sum);
        names.put(attacker.getUniqueId(), attacker.getName());
        if (hp <= 0) {
            destroy(attacker);
        }
    }

    private void destroy(Player killer) {
        Location loc = crystal != null ? crystal.getLocation() : null;
        UUID leaderId = leaderId();
        String leader = leaderName();
        String leaderDamage = leaderDamageText();

        removeEntities();
        state = State.RESPAWNING;
        lastPoint = current;
        current = null;
        respawnTotalMillis = Math.max(1, plugin.getConfig().getInt("respawn-seconds", 60)) * 1000L;
        respawnAt = System.currentTimeMillis() + respawnTotalMillis;

        if (loc != null) {
            World w = loc.getWorld();
            w.spawnParticle(Particle.END_ROD, loc.clone().add(0, 1, 0), 80, 0.6, 0.6, 0.6, 0.05);
            w.playSound(loc, Sound.ENTITY_PLAYER_LEVELUP, 1.5f, 0.8f);
            giveDrops(loc, killer, leaderId);
        }

        String msg = plugin.getConfig().getString("messages.destroyed", "");
        if (msg != null && !msg.isEmpty()) {
            Bukkit.broadcast(SERIALIZER.deserialize(msg
                    .replace("%player%", killer.getName())
                    .replace("%leader%", leader)
                    .replace("%leader_damage%", leaderDamage)));
        }
        updateBar();
    }

    /** Usuwa aktywną skałkę bez dropów i bez wiadomości, uruchamia odliczanie. */
    public boolean killNow() {
        if (state != State.ALIVE) {
            return false;
        }
        removeEntities();
        state = State.RESPAWNING;
        lastPoint = current;
        current = null;
        respawnTotalMillis = Math.max(1, plugin.getConfig().getInt("respawn-seconds", 60)) * 1000L;
        respawnAt = System.currentTimeMillis() + respawnTotalMillis;
        updateBar();
        return true;
    }

    private void giveDrops(Location loc, Player killer, UUID leaderId) {
        String mode = plugin.getConfig().getString("drop-target", "GROUND").toUpperCase(Locale.ROOT);
        Player recipient = null;
        if (mode.equals("KILLER")) {
            recipient = killer;
        } else if (mode.equals("LEADER") && leaderId != null) {
            recipient = Bukkit.getPlayer(leaderId);
        }
        for (DropEntry entry : drops) {
            if (random.nextDouble() * 100.0 >= entry.chance()) {
                continue;
            }
            ItemStack item = entry.item().clone();
            if (recipient != null && recipient.isOnline()) {
                var leftover = recipient.getInventory().addItem(item);
                for (ItemStack rest : leftover.values()) {
                    recipient.getWorld().dropItemNaturally(recipient.getLocation(), rest);
                }
            } else {
                loc.getWorld().dropItemNaturally(loc.clone().add(0, 0.5, 0), item);
            }
        }
    }

    // ------------------------------------------------------------------ lider

    private UUID leaderId() {
        UUID best = null;
        double bestDamage = 0;
        for (Map.Entry<UUID, Double> e : damage.entrySet()) {
            if (e.getValue() > bestDamage) {
                bestDamage = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    private String leaderName() {
        UUID id = leaderId();
        if (id == null) {
            return plugin.getConfig().getString("leader-none", "brak");
        }
        return names.getOrDefault(id, "?");
    }

    private String leaderDamageText() {
        UUID id = leaderId();
        if (id == null) {
            return "0";
        }
        return String.valueOf(Math.round(damage.getOrDefault(id, 0.0)));
    }

    // ------------------------------------------------------------------ tick / UI

    private void tick() {
        if (state == State.ALIVE) {
            boolean holoWanted = plugin.getConfig().getBoolean("hologram.enabled", true);
            boolean crystalBad = crystal == null || !crystal.isValid();
            boolean holoBad = holoWanted && (hologram == null || !hologram.isValid());
            if ((crystalBad || holoBad) && current != null) {
                removeEntities();
                createEntities(current);
            }
            updateHologram();
            updateBar();
        } else if (state == State.RESPAWNING) {
            if (System.currentTimeMillis() >= respawnAt) {
                spawnAt(null);
            } else {
                updateBar();
            }
        }
    }

    private void updateHologram() {
        if (hologram == null || !hologram.isValid()) {
            return;
        }
        List<Component> lines = new ArrayList<>();
        for (String line : plugin.getConfig().getStringList("hologram.lines")) {
            lines.add(format(line));
        }
        hologram.text(Component.join(JoinConfiguration.newlines(), lines));
    }

    private void updateBar() {
        if (bar == null) {
            return;
        }
        var cfg = plugin.getConfig();
        if (state == State.ALIVE) {
            bar.name(format(cfg.getString("bossbar.alive-title", "")));
            bar.progress((float) clamp01(hp / maxHp));
            bar.color(parseColor(cfg.getString("bossbar.alive-color", "RED"), BossBar.Color.RED));
        } else if (state == State.RESPAWNING) {
            long remaining = Math.max(0, respawnAt - System.currentTimeMillis());
            bar.name(format(cfg.getString("bossbar.respawn-title", "")));
            bar.progress((float) clamp01(remaining / (double) respawnTotalMillis));
            bar.color(parseColor(cfg.getString("bossbar.respawn-color", "YELLOW"), BossBar.Color.YELLOW));
        }
    }

    private void applyBarStyle() {
        if (bar == null) {
            return;
        }
        String overlay = plugin.getConfig().getString("bossbar.overlay", "NOTCHED_10");
        try {
            bar.overlay(BossBar.Overlay.valueOf(overlay.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            bar.overlay(BossBar.Overlay.NOTCHED_10);
        }
        if (!plugin.getConfig().getBoolean("bossbar.enabled", true)) {
            setBarVisible(false);
        } else if (state != State.NONE) {
            setBarVisible(true);
        }
    }

    private BossBar.Color parseColor(String name, BossBar.Color fallback) {
        try {
            return BossBar.Color.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private void setBarVisible(boolean visible) {
        if (bar == null || visible == barVisible) {
            return;
        }
        barVisible = visible;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (visible) {
                p.showBossBar(bar);
            } else {
                p.hideBossBar(bar);
            }
        }
    }

    public void showTo(Player player) {
        if (bar != null && barVisible) {
            player.showBossBar(bar);
        }
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    private String hpBar() {
        int total = 20;
        int filled = (int) Math.round(clamp01(hp / maxHp) * total);
        return "&a" + "█".repeat(filled) + "&7" + "█".repeat(total - filled);
    }

    /** Podstawia placeholdery i zamienia kolory. */
    private Component format(String template) {
        if (template == null) {
            return Component.empty();
        }
        long remaining = Math.max(0, respawnAt - System.currentTimeMillis());
        long seconds = (remaining + 999) / 1000;
        String time = (seconds / 60) + ":" + String.format("%02d", seconds % 60);

        String s = template
                .replace("%hp%", String.valueOf((long) Math.ceil(Math.max(0, hp))))
                .replace("%max%", String.valueOf((long) Math.ceil(maxHp)))
                .replace("%percent%", String.valueOf(Math.round(clamp01(hp / maxHp) * 100)))
                .replace("%bar%", hpBar())
                .replace("%leader%", leaderName())
                .replace("%leader_damage%", leaderDamageText())
                .replace("%x%", current == null ? "-" : String.valueOf(current.x()))
                .replace("%y%", current == null ? "-" : String.valueOf(current.y()))
                .replace("%z%", current == null ? "-" : String.valueOf(current.z()))
                .replace("%world%", current == null ? "-" : current.world())
                .replace("%time%", time)
                .replace("%seconds%", String.valueOf(seconds));
        return SERIALIZER.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    // ------------------------------------------------------------------ wiadomości

    public Component color(String text) {
        return SERIALIZER.deserialize(text == null ? "" : text).decoration(TextDecoration.ITALIC, false);
    }

    public Component message(String path) {
        String s = plugin.getConfig().getString("messages." + path);
        return SERIALIZER.deserialize(s == null ? "" : s);
    }

    public Component message(String path, Map<String, String> replacements) {
        String s = plugin.getConfig().getString("messages." + path);
        if (s == null) {
            s = "";
        }
        for (Map.Entry<String, String> e : replacements.entrySet()) {
            s = s.replace(e.getKey(), e.getValue());
        }
        return SERIALIZER.deserialize(s);
    }
}
