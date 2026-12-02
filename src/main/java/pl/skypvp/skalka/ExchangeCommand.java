package pl.skypvp.skalka;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Komenda gracza: /eventswieta otwiera GUI wymiany. */
public final class ExchangeCommand implements CommandExecutor {

    private final SkalkaPlugin plugin;
    private final SkalkaManager skalka;
    private final ExchangeManager exchange;

    public ExchangeCommand(SkalkaPlugin plugin, SkalkaManager skalka, ExchangeManager exchange) {
        this.plugin = plugin;
        this.skalka = skalka;
        this.exchange = exchange;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(skalka.message("only-player"));
            return true;
        }
        if (!player.hasPermission("skalka.exchange")) {
            player.sendMessage(skalka.message("no-permission"));
            return true;
        }
        if (exchange.offers().isEmpty()) {
            player.sendMessage(skalka.message("exchange-empty"));
            return true;
        }
        new ExchangeGui(plugin, skalka, exchange, player).open();
        return true;
    }
}
