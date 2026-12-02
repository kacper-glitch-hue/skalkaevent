package pl.skypvp.skalka;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

public record SpawnPoint(String world, int x, int y, int z) {

    /** Środek bloku, na którym stoi kryształ. Null gdy świat nie jest załadowany. */
    public Location toLocation() {
        World w = Bukkit.getWorld(world);
        if (w == null) {
            return null;
        }
        return new Location(w, x + 0.5, y, z + 0.5);
    }

    public String serialize() {
        return world + ";" + x + ";" + y + ";" + z;
    }

    public static SpawnPoint parse(String text) {
        if (text == null) {
            return null;
        }
        String[] p = text.split(";");
        if (p.length != 4) {
            return null;
        }
        try {
            return new SpawnPoint(p[0], Integer.parseInt(p[1].trim()),
                    Integer.parseInt(p[2].trim()), Integer.parseInt(p[3].trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
