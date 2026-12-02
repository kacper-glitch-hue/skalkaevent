package pl.skypvp.skalka;

import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SkalkaCommand implements TabExecutor {

    private static final List<String> SUBS =
            List.of("reload", "addloc", "removeloc", "listloc", "tp", "spawn", "kill", "drops", "wymiana", "help");

    private final SkalkaPlugin plugin;
    private final SkalkaManager manager;
    private final ExchangeManager exchange;

    public SkalkaCommand(SkalkaPlugin plugin, SkalkaManager manager, ExchangeManager exchange) {
        this.plugin = plugin;
        this.manager = manager;
        this.exchange = exchange;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("skalka.admin")) {
            sender.sendMessage(manager.message("no-permission"));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(manager.message("usage"));
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                plugin.reloadConfig();
                manager.reload();
                exchange.load();
                sender.sendMessage(manager.message("reloaded"));
            }
            case "addloc" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(manager.message("only-player"));
                    return true;
                }
                Location l = player.getLocation();
                int id = manager.addPoint(l);
                sender.sendMessage(manager.message("loc-added", Map.of(
                        "%id%", String.valueOf(id),
                        "%world%", l.getWorld().getName(),
                        "%x%", String.valueOf(l.getBlockX()),
                        "%y%", String.valueOf(l.getBlockY()),
                        "%z%", String.valueOf(l.getBlockZ()))));
            }
            case "removeloc" -> {
                Integer nr = parseNumber(args, 1);
                if (nr == null || !manager.removePoint(nr)) {
                    sender.sendMessage(manager.message("loc-invalid"));
                } else {
                    sender.sendMessage(manager.message("loc-removed", Map.of("%id%", String.valueOf(nr))));
                }
            }
            case "listloc" -> {
                List<SpawnPoint> points = manager.points();
                if (points.isEmpty()) {
                    sender.sendMessage(manager.message("loc-list-empty"));
                    return true;
                }
                sender.sendMessage(manager.message("loc-list-header"));
                for (int i = 0; i < points.size(); i++) {
                    SpawnPoint p = points.get(i);
                    sender.sendMessage(manager.message("loc-list-entry", Map.of(
                            "%id%", String.valueOf(i + 1),
                            "%world%", p.world(),
                            "%x%", String.valueOf(p.x()),
                            "%y%", String.valueOf(p.y()),
                            "%z%", String.valueOf(p.z()))));
                }
            }
            case "tp" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(manager.message("only-player"));
                    return true;
                }
                Integer nr = parseNumber(args, 1);
                if (nr == null || nr < 1 || nr > manager.points().size()
                        || manager.points().get(nr - 1).toLocation() == null) {
                    sender.sendMessage(manager.message("loc-invalid"));
                    return true;
                }
                player.teleport(manager.points().get(nr - 1).toLocation());
            }
            case "spawn" -> {
                SpawnPoint forced = null;
                if (args.length >= 2) {
                    Integer nr = parseNumber(args, 1);
                    if (nr == null || nr < 1 || nr > manager.points().size()) {
                        sender.sendMessage(manager.message("loc-invalid"));
                        return true;
                    }
                    forced = manager.points().get(nr - 1);
                }
                boolean ok = manager.spawnAt(forced);
                sender.sendMessage(manager.message(ok ? "spawned" : "spawn-failed"));
            }
            case "kill" -> sender.sendMessage(manager.message(manager.killNow() ? "killed" : "no-active"));
            case "drops" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(manager.message("only-player"));
                    return true;
                }
                new DropsGui(manager).open(player);
            }
            case "wymiana" -> handleExchange(sender, args);
            default -> sender.sendMessage(manager.message("usage"));
        }
        return true;
    }

    private void handleExchange(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(manager.message("exchange-usage"));
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "odlamek" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(manager.message("only-player"));
                    return;
                }
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) {
                    sender.sendMessage(manager.message("exchange-no-hand"));
                    return;
                }
                exchange.setDefaultShard(hand);
                sender.sendMessage(manager.message("shard-set", Map.of("%shard%", exchange.itemName(hand))));
            }
            case "dodaj" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(manager.message("only-player"));
                    return;
                }
                Integer amount = parseNumber(args, 2);
                if (amount == null || amount < 1) {
                    sender.sendMessage(manager.message("exchange-usage"));
                    return;
                }
                ItemStack reward = player.getInventory().getItemInMainHand();
                if (reward.getType().isAir()) {
                    sender.sendMessage(manager.message("exchange-no-hand"));
                    return;
                }
                ItemStack off = player.getInventory().getItemInOffHand();
                ItemStack cost = !off.getType().isAir() ? off : exchange.defaultShard();
                if (cost == null) {
                    sender.sendMessage(manager.message("exchange-no-shard"));
                    return;
                }
                int slot;
                if (args.length >= 4) {
                    Integer wanted = parseNumber(args, 3);
                    if (wanted == null || wanted < 1 || wanted > exchange.size()) {
                        sender.sendMessage(manager.message("exchange-invalid-slot", Map.of(
                                "%max%", String.valueOf(exchange.size()))));
                        return;
                    }
                    slot = wanted - 1;
                } else {
                    slot = exchange.firstFreeSlot();
                    if (slot < 0) {
                        sender.sendMessage(manager.message("exchange-full"));
                        return;
                    }
                }
                exchange.addOffer(slot, reward, cost, amount);
                sender.sendMessage(manager.message("exchange-added", Map.of(
                        "%slot%", String.valueOf(slot + 1),
                        "%cost%", String.valueOf(amount),
                        "%shard%", exchange.itemName(cost),
                        "%reward%", exchange.itemName(reward))));
            }
            case "usun" -> {
                Integer wanted = parseNumber(args, 2);
                if (wanted == null || wanted < 1 || !exchange.removeOffer(wanted - 1)) {
                    sender.sendMessage(manager.message("exchange-invalid-slot", Map.of(
                            "%max%", String.valueOf(exchange.size()))));
                    return;
                }
                sender.sendMessage(manager.message("exchange-removed", Map.of("%slot%", String.valueOf(wanted))));
            }
            case "lista" -> {
                if (exchange.offers().isEmpty()) {
                    sender.sendMessage(manager.message("exchange-list-empty"));
                    return;
                }
                sender.sendMessage(manager.message("exchange-list-header"));
                for (ExchangeOffer o : exchange.offers()) {
                    sender.sendMessage(manager.message("exchange-list-entry", Map.of(
                            "%slot%", String.valueOf(o.slot() + 1),
                            "%cost%", String.valueOf(o.amount()),
                            "%shard%", exchange.itemName(o.cost()),
                            "%reward%", exchange.itemName(o.reward()))));
                }
            }
            default -> sender.sendMessage(manager.message("exchange-usage"));
        }
    }

    private Integer parseNumber(String[] args, int index) {
        if (args.length <= index) {
            return null;
        }
        try {
            return Integer.parseInt(args[index]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("skalka.admin")) {
            return out;
        }
        if (args.length == 1) {
            for (String s : SUBS) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(s);
                }
            }
        } else if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("removeloc") || sub.equals("tp") || sub.equals("spawn")) {
                for (int i = 1; i <= manager.points().size(); i++) {
                    out.add(String.valueOf(i));
                }
            } else if (sub.equals("wymiana")) {
                for (String s : List.of("dodaj", "usun", "lista", "odlamek")) {
                    if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) {
                        out.add(s);
                    }
                }
            }
        }
        return out;
    }
}
