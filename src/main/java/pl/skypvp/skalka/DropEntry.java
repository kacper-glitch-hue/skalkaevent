package pl.skypvp.skalka;

import org.bukkit.inventory.ItemStack;

public final class DropEntry {

    private final ItemStack item;
    private double chance;

    public DropEntry(ItemStack item, double chance) {
        this.item = item;
        this.chance = clamp(chance);
    }

    public ItemStack item() {
        return item;
    }

    public double chance() {
        return chance;
    }

    public void addChance(double delta) {
        chance = clamp(chance + delta);
    }

    private static double clamp(double v) {
        double rounded = Math.round(v * 10.0) / 10.0;
        return Math.max(0.1, Math.min(100.0, rounded));
    }
}
