package pl.skypvp.skalka;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** GUI wymiany odłamków dla graczy. */
public final class ExchangeGui implements InventoryHolder {

    private final SkalkaPlugin plugin;
    private final SkalkaManager skalka;
    private final ExchangeManager exchange;
    private final Player viewer;
    private final Inventory inventory;

    public ExchangeGui(SkalkaPlugin plugin, SkalkaManager skalka, ExchangeManager exchange, Player viewer) {
        this.plugin = plugin;
        this.skalka = skalka;
        this.exchange = exchange;
        this.viewer = viewer;
        String title = plugin.getConfig().getString("exchange.title");
        this.inventory = Bukkit.createInventory(this, exchange.size(),
                skalka.color(title == null ? "&c&lWymiana odłamków" : title));
        render();
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void open() {
        viewer.openInventory(inventory);
    }

    public void handleClick(int slot) {
        ExchangeOffer offer = exchange.offerAt(slot);
        if (offer == null) {
            return;
        }
        exchange.tryExchange(viewer, offer);
        render();
        viewer.updateInventory();
    }

    private void render() {
        inventory.clear();

        String fillerName = plugin.getConfig().getString("exchange.filler-material");
        if (fillerName != null && !fillerName.isBlank()) {
            Material filler = Material.matchMaterial(fillerName);
            if (filler != null && !filler.isAir()) {
                ItemStack pane = new ItemStack(filler);
                ItemMeta meta = pane.getItemMeta();
                meta.displayName(Component.text(" "));
                pane.setItemMeta(meta);
                for (int i = 0; i < inventory.getSize(); i++) {
                    inventory.setItem(i, pane);
                }
            }
        }

        for (ExchangeOffer offer : exchange.offers()) {
            if (offer.slot() >= 0 && offer.slot() < inventory.getSize()) {
                inventory.setItem(offer.slot(), displayItem(offer));
            }
        }
    }

    private ItemStack displayItem(ExchangeOffer offer) {
        ItemStack stack = offer.reward().clone();
        ItemMeta meta = stack.getItemMeta();
        List<Component> lore = new ArrayList<>();
        if (meta.lore() != null) {
            lore.addAll(meta.lore());
        }
        String have = String.valueOf(exchange.count(viewer, offer.cost()));
        for (String line : plugin.getConfig().getStringList("exchange.lore")) {
            lore.add(skalka.color(line
                    .replace("%cost%", String.valueOf(offer.amount()))
                    .replace("%have%", have)
                    .replace("%shard%", exchange.itemName(offer.cost()))));
        }
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }
}
