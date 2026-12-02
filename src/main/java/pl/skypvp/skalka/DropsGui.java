package pl.skypvp.skalka;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Edytor dropów: sloty 0-44 to dropy, dolny rząd to panel informacyjny. */
public final class DropsGui implements InventoryHolder {

    private static final int DROP_SLOTS = 45;

    private final SkalkaManager manager;
    private final Inventory inventory;

    public DropsGui(SkalkaManager manager) {
        this.manager = manager;
        this.inventory = Bukkit.createInventory(this, 54, Component.text("Dropy skałki", NamedTextColor.DARK_RED));
        render();
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    public void handleClick(int slot, ClickType click, ItemStack cursor) {
        List<DropEntry> list = manager.drops();
        if (slot >= list.size()) {
            if (cursor != null && !cursor.getType().isAir() && list.size() < DROP_SLOTS) {
                list.add(new DropEntry(cursor.clone(), 100.0));
            }
        } else {
            DropEntry entry = list.get(slot);
            switch (click) {
                case LEFT -> entry.addChance(1.0);
                case RIGHT -> entry.addChance(-1.0);
                case SHIFT_LEFT -> entry.addChance(10.0);
                case SHIFT_RIGHT -> entry.addChance(-10.0);
                case DROP -> entry.addChance(0.1);
                case CONTROL_DROP -> entry.addChance(-0.1);
                case MIDDLE, SWAP_OFFHAND -> list.remove(slot);
                default -> { }
            }
        }
        manager.saveDrops();
        render();
    }

    private void render() {
        inventory.clear();
        List<DropEntry> list = manager.drops();
        for (int i = 0; i < list.size() && i < DROP_SLOTS; i++) {
            inventory.setItem(i, displayItem(list.get(i)));
        }

        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta paneMeta = pane.getItemMeta();
        paneMeta.displayName(Component.text(" "));
        pane.setItemMeta(paneMeta);
        for (int i = DROP_SLOTS; i < 54; i++) {
            inventory.setItem(i, pane);
        }

        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta meta = info.getItemMeta();
        meta.displayName(manager.color("&c&lJak dodawać dropy"));
        List<Component> lore = new ArrayList<>();
        lore.add(manager.color("&7Weź przedmiot z własnego ekwipunku do kursora"));
        lore.add(manager.color("&7i kliknij pusty slot. Przedmiot się nie zużywa,"));
        lore.add(manager.color("&7a ilość w stacku to ilość dropu."));
        lore.add(Component.empty());
        lore.add(manager.color("&7Kliknięcie wpisu zmienia szansę (opis na przedmiocie)."));
        lore.add(manager.color("&7Zmiany zapisują się od razu."));
        meta.lore(lore);
        info.setItemMeta(meta);
        inventory.setItem(49, info);
    }

    private ItemStack displayItem(DropEntry entry) {
        ItemStack stack = entry.item().clone();
        ItemMeta meta = stack.getItemMeta();
        List<Component> lore = new ArrayList<>();
        if (meta.lore() != null) {
            lore.addAll(meta.lore());
        }
        lore.add(Component.empty());
        lore.add(manager.color("&7Szansa: &e" + String.format(Locale.US, "%.1f", entry.chance()) + "%"));
        lore.add(manager.color("&8LPM &7+1% &8| &8PPM &7-1%"));
        lore.add(manager.color("&8Shift+LPM &7+10% &8| &8Shift+PPM &7-10%"));
        lore.add(manager.color("&8Q &7+0.1% &8| &8Ctrl+Q &7-0.1%"));
        lore.add(manager.color("&8F (zamiana rąk) &7usuwa wpis"));
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }
}
