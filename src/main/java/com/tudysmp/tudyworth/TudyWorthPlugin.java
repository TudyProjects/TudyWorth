package com.tudysmp.tudyworth;

import com.tudysmp.tudyworth.command.WorthCommandHandler;
import com.tudysmp.tudyworth.listener.WorthListener;
import com.tudysmp.tudyworth.service.MessageService;
import com.tudysmp.tudyworth.service.WorthService;
import com.tudysmp.tudyworth.storage.StorageFactory;
import com.tudysmp.tudyworth.storage.StorageProvider;
import com.tudysmp.tudyworth.util.EconomyHook;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

public final class TudyWorthPlugin extends JavaPlugin {

    private MessageService messageService;
    private WorthService worthService;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();

        this.messageService = new MessageService(this);
        StorageProvider provider = StorageFactory.create(this, "data/tudyworth.db");
        this.worthService = new WorthService(this, messageService, provider);
        EconomyHook economyHook = new EconomyHook();

        getServer().getPluginManager().registerEvents(new WorthListener(this, worthService), this);

        WorthCommandHandler handler = new WorthCommandHandler(this, worthService, economyHook, messageService);
        for (String cmdName : List.of("worth", "worthtoggle", "para", "pay", "tudyworth")) {
            PluginCommand cmd = getCommand(cmdName);
            if (cmd != null) {
                cmd.setExecutor(handler);
                cmd.setTabCompleter(handler);
            }
        }

                new com.tudysmp.tudyworth.util.UpdateChecker(this).checkAsync();
getComponentLogger().info(Component.text("TudyWorth başarıyla yüklendi!", NamedTextColor.GREEN));
    }

    @Override
    public void onDisable() {
        if (worthService != null) {
            worthService.shutdown();
        }
    }

    public void reloadPluginConfigs() {
        reloadConfig();
        if (messageService != null) {
            messageService.reload();
        }
        if (worthService != null) {
            worthService.reloadPrices();
            for (Player p : Bukkit.getOnlinePlayers()) {
                worthService.refreshPlayerInventory(p);
            }
        }
    }

    public boolean isWorthDisplayEnabled(UUID uuid) {
        return worthService == null || worthService.isDisplayEnabled(uuid);
    }

    public boolean toggleWorthDisplay(UUID uuid) {
        return worthService != null && worthService.toggleDisplay(uuid);
    }

    public double getUnitWorth(org.bukkit.Material material) {
        return worthService != null ? worthService.getUnitWorth(material) : 0.0;
    }
}
