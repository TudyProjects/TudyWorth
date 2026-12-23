package com.tudysmp.tudyworth.listener;

import com.tudysmp.tudyworth.service.WorthService;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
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
        player.getScheduler().runDelayed(plugin, t -> worthService.refreshPlayerInventory(player), null, 5L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Item itemEntity = event.getItem();
        ItemStack ground = itemEntity.getItemStack();
        worthService.stripWorthLore(ground);

        boolean showWorth = worthService.isDisplayEnabled(player.getUniqueId());
        PlayerInventory inv = player.getInventory();
        int remaining = ground.getAmount();

        // Merge into existing partially-full matching stacks (even if their worth lore differed)
        for (int slot = 0; slot < 36 && remaining > 0; slot++) {
            ItemStack existing = inv.getItem(slot);
            if (existing == null || existing.getType() != ground.getType()) {
                continue;
            }
            int space = existing.getMaxStackSize() - existing.getAmount();
            if (space <= 0 || !worthService.areSameIgnoringWorth(existing, ground)) {
                continue;
            }
            int add = Math.min(space, remaining);
            existing.setAmount(existing.getAmount() + add);
            if (showWorth) {
                worthService.applyWorthLore(existing);
            } else {
                worthService.stripWorthLore(existing);
            }
            remaining -= add;
        }

        if (remaining == 0) {
            event.setCancelled(true);
            itemEntity.remove();
            player.playPickupItemAnimation(itemEntity, ground.getAmount());
            return;
        }

        if (remaining != ground.getAmount()) {
            ground.setAmount(remaining);
            itemEntity.setItemStack(ground);
        }

        player.getScheduler().runDelayed(plugin, t -> worthService.refreshPlayerInventory(player), null, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        worthService.stripWorthLore(event.getItemDrop().getItemStack());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        ItemStack cursor = event.getCursor();
        ItemStack current = event.getCurrentItem();
        ClickType click = event.getClick();

        // Seamless manual merge when clicking matching stacks whose only difference is stack-total worth lore
        if ((click == ClickType.LEFT || click == ClickType.RIGHT)
                && cursor != null && !cursor.getType().isAir()
                && current != null && !current.getType().isAir()
                && cursor.getType() == current.getType()
                && current.getAmount() < current.getMaxStackSize()
                && worthService.areSameIgnoringWorth(cursor, current)) {

            event.setCancelled(true);
            int space = current.getMaxStackSize() - current.getAmount();
            int transfer = click == ClickType.RIGHT ? 1 : Math.min(space, cursor.getAmount());

            current.setAmount(current.getAmount() + transfer);
            int left = cursor.getAmount() - transfer;

            boolean showWorth = worthService.isDisplayEnabled(player.getUniqueId());
            if (showWorth) {
                worthService.applyWorthLore(current);
            } else {
                worthService.stripWorthLore(current);
            }

            if (left <= 0) {
                event.setCursor(null);
            } else {
                cursor.setAmount(left);
                if (showWorth) {
                    worthService.applyWorthLore(cursor);
                } else {
                    worthService.stripWorthLore(cursor);
                }
                event.setCursor(cursor);
            }
            return;
        }

        // For shift-click, temporarily strip worth lore on matching stacks so vanilla merges them cleanly
        if (event.isShiftClick() && current != null && !current.getType().isAir()) {
            stripMatchingInInventory(event.getView().getTopInventory(), current);
            stripMatchingInInventory(event.getView().getBottomInventory(), current);
        }

        player.getScheduler().runDelayed(plugin, t -> worthService.refreshPlayerInventory(player), null, 1L);
    }

    private void stripMatchingInInventory(Inventory inv, ItemStack reference) {
        if (inv == null) {
            return;
        }
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack != null && stack.getType() == reference.getType() && worthService.areSameIgnoringWorth(stack, reference)) {
                worthService.stripWorthLore(stack);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            player.getScheduler().runDelayed(plugin, t -> worthService.refreshPlayerInventory(player), null, 1L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            player.getScheduler().runDelayed(plugin, t -> worthService.refreshPlayerInventory(player), null, 1L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        player.getScheduler().runDelayed(plugin, t -> {
            if (worthService.isDisplayEnabled(player.getUniqueId())) {
                worthService.applyWorthLore(player.getInventory().getItem(event.getNewSlot()));
            }
        }, null, 1L);
    }
}
