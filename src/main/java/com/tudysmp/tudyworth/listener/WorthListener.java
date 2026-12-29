package com.tudysmp.tudyworth.listener;

import com.tudysmp.tudyworth.service.WorthService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

public final class WorthListener implements Listener {

    private final JavaPlugin plugin;
    private final WorthService worthService;

    public WorthListener(JavaPlugin plugin, WorthService worthService) {
        this.plugin = plugin;
        this.worthService = worthService;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandOverride(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage().trim();
        String[] parts = raw.split("\\s+", 2);
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        String rest = parts.length > 1 ? " " + parts[1] : "";

        if (cmd.equals("/bal") || cmd.equals("/balance")) {
            event.setMessage("/tudyworth:para" + rest);
        } else if (cmd.equals("/worth")) {
            event.setMessage("/tudyworth:worth" + rest);
        } else if (cmd.equals("/pay")) {
            event.setMessage("/tudyworth:pay" + rest);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        worthService.cachePlayerToggle(player);
        player.getScheduler().runDelayed(plugin, t -> worthService.stripLegacyWorthFromInventory(player), null, 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        worthService.clearPlayerCache(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        boolean isCustomGui = (holder != null
                && !holder.getClass().getName().startsWith("org.bukkit.")
                && !holder.getClass().getSimpleName().equals("SellHolder"))
                || (holder == null && top.getLocation() == null && top.getType() == InventoryType.CHEST);
        if (isCustomGui) {
            worthService.setCustomGuiTopSize(player.getUniqueId(), top.getSize());
        } else {
            worthService.clearCustomGuiTopSize(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        worthService.clearCustomGuiTopSize(event.getPlayer().getUniqueId());
    }
}
