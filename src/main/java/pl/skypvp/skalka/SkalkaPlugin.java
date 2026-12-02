package pl.skypvp.skalka;

import org.bukkit.plugin.java.JavaPlugin;

public final class SkalkaPlugin extends JavaPlugin {

    private SkalkaManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        manager = new SkalkaManager(this);
        manager.start();
        ExchangeManager exchange = new ExchangeManager(this, manager);
        exchange.load();

        getServer().getPluginManager().registerEvents(new SkalkaListener(manager), this);
        getServer().getPluginManager().registerEvents(new DropsGuiListener(), this);
        getServer().getPluginManager().registerEvents(new ExchangeGuiListener(), this);

        var command = getCommand("skalka");
        if (command != null) {
            SkalkaCommand handler = new SkalkaCommand(this, manager, exchange);
            command.setExecutor(handler);
            command.setTabCompleter(handler);
        }
        var exchangeCommand = getCommand("eventswieta");
        if (exchangeCommand != null) {
            exchangeCommand.setExecutor(new ExchangeCommand(this, manager, exchange));
        }
    }

    @Override
    public void onDisable() {
        if (manager != null) {
            manager.shutdown();
        }
    }
}
