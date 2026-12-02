package pl.skypvp.skalka;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ExchangeManager {

    /** Sloty ekwipunku, w których szukamy odłamków: 0-35 oraz druga ręka (40). */
    private static final int[] SCAN_SLOTS = buildScanSlots();

    private final SkalkaPlugin plugin;
    private final SkalkaManager skalka;
    private final File file;
    private final List<ExchangeOffer> offers = new ArrayList<>();
    private ItemStack defaultShard;

    public ExchangeManager(SkalkaPlugin plugin, SkalkaManager skalka) {
        this.plugin = plugin;
        this.skalka = skalka;
        this.file = new File(plugin.getDataFolder(), "exchange.yml");
    }

    private static int[] buildScanSlots() {
        int[] slots = new int[37];
        for (int i = 0; i < 36; i++) {
            slots[i] = i;
        }
        slots[36] = 40;
        return slots;
    }

    // ------------------------------------------------------------------ pliki

    public void load() {
        offers.clear();
        defaultShard = null;
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        defaultShard = y.getItemStack("shard");
        ConfigurationSection section = y.getConfigurationSection("offers");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            int slot = section.getInt(key + ".slot", -1);
            ItemStack reward = section.getItemStack(key + ".reward");
            ItemStack cost = section.getItemStack(key + ".cost");
            int amount = Math.max(1, section.getInt(key + ".amount", 1));
            if (slot >= 0 && reward != null && cost != null) {
                offers.add(new ExchangeOffer(slot, reward, cost, amount));
            }
        }
        offers.sort(Comparator.comparingInt(ExchangeOffer::slot));
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        if (defaultShard != null) {
            y.set("shard", defaultShard);
        }
        for (int i = 0; i < offers.size(); i++) {
            ExchangeOffer o = offers.get(i);
            y.set("offers." + i + ".slot", o.slot());
            y.set("offers." + i + ".reward", o.reward());
            y.set("offers." + i + ".cost", o.cost());
            y.set("offers." + i + ".amount", o.amount());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Nie udało się zapisać exchange.yml: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ dane

    public int rows() {
        return Math.max(1, Math.min(6, plugin.getConfig().getInt("exchange.rows", 3)));
    }

    public int size() {
        return rows() * 9;
    }

    public List<ExchangeOffer> offers() {
        return offers;
    }

    public ExchangeOffer offerAt(int slot) {
        for (ExchangeOffer o : offers) {
            if (o.slot() == slot) {
                return o;
            }
        }
        return null;
    }

    public int firstFreeSlot() {
        for (int i = 0; i < size(); i++) {
            if (offerAt(i) == null) {
                return i;
            }
        }
        return -1;
    }

    public ItemStack defaultShard() {
        return defaultShard == null ? null : defaultShard.clone();
    }

    public void setDefaultShard(ItemStack item) {
        ItemStack copy = item.clone();
        copy.setAmount(1);
        defaultShard = copy;
        save();
    }

    public void addOffer(int slot, ItemStack reward, ItemStack cost, int amount) {
        offers.removeIf(o -> o.slot() == slot);
        ItemStack costCopy = cost.clone();
        costCopy.setAmount(1);
        offers.add(new ExchangeOffer(slot, reward.clone(), costCopy, Math.max(1, amount)));
        offers.sort(Comparator.comparingInt(ExchangeOffer::slot));
        save();
    }

    public boolean removeOffer(int slot) {
        boolean removed = offers.removeIf(o -> o.slot() == slot);
        if (removed) {
            save();
        }
        return removed;
    }

    public String itemName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            return PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        }
        return item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    // ------------------------------------------------------------------ wymiana

    public int count(Player player, ItemStack cost) {
        PlayerInventory inv = player.getInventory();
        int total = 0;
        for (int slot : SCAN_SLOTS) {
            ItemStack s = inv.getItem(slot);
            if (s != null && !s.getType().isAir() && s.isSimilar(cost)) {
                total += s.getAmount();
            }
        }
        return total;
    }

    private void take(Player player, ItemStack cost, int amount) {
        PlayerInventory inv = player.getInventory();
        int left = amount;
        for (int slot : SCAN_SLOTS) {
            if (left <= 0) {
                break;
            }
            ItemStack s = inv.getItem(slot);
            if (s == null || s.getType().isAir() || !s.isSimilar(cost)) {
                continue;
            }
            int taken = Math.min(left, s.getAmount());
            if (taken >= s.getAmount()) {
                inv.setItem(slot, null);
            } else {
                ItemStack reduced = s.clone();
                reduced.setAmount(s.getAmount() - taken);
                inv.setItem(slot, reduced);
            }
            left -= taken;
        }
    }

    public void tryExchange(Player player, ExchangeOffer offer) {
        int have = count(player, offer.cost());
        String shardName = itemName(offer.cost());
        if (have < offer.amount()) {
            player.sendMessage(skalka.message("exchange-not-enough", Map.of(
                    "%cost%", String.valueOf(offer.amount()),
                    "%have%", String.valueOf(have),
                    "%shard%", shardName)));
            return;
        }
        take(player, offer.cost(), offer.amount());
        var leftover = player.getInventory().addItem(offer.reward().clone());
        for (ItemStack rest : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rest);
        }
        player.sendMessage(skalka.message("exchange-success", Map.of(
                "%cost%", String.valueOf(offer.amount()),
                "%shard%", shardName,
                "%reward%", itemName(offer.reward()))));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
    }
}
