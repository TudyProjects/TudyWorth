package com.tudysmp.tudyworth;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.tudysmp.tudyworth.command.WorthCommandHandler;
import com.tudysmp.tudyworth.listener.WorthListener;
import com.tudysmp.tudyworth.listener.WorthPacketListener;
import com.tudysmp.tudyworth.service.MessageService;
import com.tudysmp.tudyworth.service.WorthService;
import com.tudysmp.tudyworth.util.EconomyHook;
import com.tudysmp.tudyworth.util.UpdateChecker;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

public final class TudyWorthPlugin extends JavaPlugin {

    private MessageService messageService;
    private WorthService worthService;
    private PacketListenerCommon packetListener;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();

        this.messageService = new MessageService(this);
        this.worthService = new WorthService(this, messageService);
        EconomyHook economyHook = new EconomyHook();

        getServer().getPluginManager().registerEvents(new WorthListener(this, worthService), this);

        if (getServer().getPluginManager().isPluginEnabled("packetevents")) {
            this.packetListener = PacketEvents.getAPI().getEventManager()
                    .registerListener(new WorthPacketListener(worthService));
            getComponentLogger().info(Component.text("TudyWorth PacketEvents client-side lore hook active!", NamedTextColor.AQUA));
        } else {
            getLogger().warning("PacketEvents not found! Item worth lore requires PacketEvents; /worth and /para will still work.");
        }

        WorthCommandHandler handler = new WorthCommandHandler(this, worthService, economyHook, messageService);
        for (String cmdName : List.of("worth", "worthtoggle", "para", "pay", "tudyworth")) {
            PluginCommand cmd = getCommand(cmdName);
            if (cmd != null) {
                cmd.setExecutor(handler);
                cmd.setTabCompleter(handler);
            }
        }

        new UpdateChecker(this).checkAsync();
        getComponentLogger().info(Component.text("TudyWorth enabled!", NamedTextColor.AQUA));
    }

    @Override
    public void onDisable() {
        if (packetListener != null && getServer().getPluginManager().isPluginEnabled("packetevents")) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            packetListener = null;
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
                p.updateInventory();
            }
        }
    }

    public boolean isWorthDisplayEnabled(UUID uuid) {
        return worthService == null || worthService.isDisplayEnabled(uuid);
    }

    public boolean toggleWorthDisplay(UUID uuid) {
        return worthService != null && worthService.toggleDisplay(uuid);
    }

    public double getUnitWorth(Material material) {
        return worthService != null ? worthService.getUnitWorth(material) : 0.0;
    }
}
