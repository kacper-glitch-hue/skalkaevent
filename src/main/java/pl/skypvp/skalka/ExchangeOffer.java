package pl.skypvp.skalka;

import org.bukkit.inventory.ItemStack;

/** Jedna wymiana w GUI: slot (od 0), nagroda, przedmiot-odłamek i ich ilość. */
public record ExchangeOffer(int slot, ItemStack reward, ItemStack cost, int amount) {
}
