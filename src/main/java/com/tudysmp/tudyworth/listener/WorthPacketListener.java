package com.tudysmp.tudyworth.listener;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemContainerContents;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemLore;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import com.tudysmp.tudyworth.service.WorthService;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class WorthPacketListener extends PacketListenerAbstract {

    private final WorthService worthService;

    public WorthPacketListener(WorthService worthService) {
        super(PacketListenerPriority.NORMAL);
        this.worthService = worthService;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.isCancelled()) {
            return;
        }
        // Strip client-side worth lore from Creative inventory actions so fake lore never becomes real server lore
        if (event.getPacketType() == PacketType.Play.Client.CREATIVE_INVENTORY_ACTION) {
            WrapperPlayClientCreativeInventoryAction wrapper = new WrapperPlayClientCreativeInventoryAction(event);
            ItemStack stack = wrapper.getItemStack();
            if (stack != null && !stack.isEmpty()) {
                ItemStack cleaned = stripWorthLore(stack);
                if (cleaned != stack) {
                    wrapper.setItemStack(cleaned);
                    event.markForReEncode(true);
                }
            }
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.isCancelled()) {
            return;
        }
        Object playerObj = event.getPlayer();
        if (!(playerObj instanceof Player player)) {
            return;
        }
        if (!worthService.isDisplayEnabled(player.getUniqueId())) {
            return;
        }

        int skipTopSlots = worthService.getCustomGuiTopSize(player.getUniqueId());

        if (event.getPacketType() == PacketType.Play.Server.SET_SLOT) {
            WrapperPlayServerSetSlot wrapper = new WrapperPlayServerSetSlot(event);
            // Never decorate cursor slots (windowId < 0) to prevent right-click split ghost clones
            if (wrapper.getWindowId() < 0) {
                return;
            }
            if (wrapper.getWindowId() > 0 && skipTopSlots > 0 && wrapper.getSlot() < skipTopSlots) {
                return;
            }
            ItemStack peItem = wrapper.getItem();
            ItemStack updated = decoratePacketItem(peItem);
            if (updated != peItem) {
                wrapper.setItem(updated);
                event.markForReEncode(true);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.WINDOW_ITEMS) {
            WrapperPlayServerWindowItems wrapper = new WrapperPlayServerWindowItems(event);
            boolean skipTop = wrapper.getWindowId() > 0 && skipTopSlots > 0;
            List<ItemStack> items = wrapper.getItems();
            boolean changed = false;
            if (items != null && !items.isEmpty()) {
                List<ItemStack> updatedList = new ArrayList<>(items.size());
                for (int i = 0; i < items.size(); i++) {
                    ItemStack peItem = items.get(i);
                    if (skipTop && i < skipTopSlots) {
                        updatedList.add(peItem);
                        continue;
                    }
                    ItemStack u = decoratePacketItem(peItem);
                    if (u != peItem) changed = true;
                    updatedList.add(u);
                }
                if (changed) {
                    wrapper.setItems(updatedList);
                    event.markForReEncode(true);
                }
            }
            // Deliberately do NOT decorate carriedItem (cursor) to keep right-click splitting 100% glitch-free
        }
    }

    private ItemStack decoratePacketItem(ItemStack peItem) {
        if (peItem == null || peItem.isEmpty()) {
            return peItem;
        }
        try {
            double totalWorth = computePacketItemWorth(peItem);
            if (totalWorth <= 0.0) {
                return peItem;
            }

            ItemStack copy = peItem.copy();
            List<Component> lines = new ArrayList<>();
            Optional<ItemLore> existing = copy.getComponent(ComponentTypes.LORE);
            if (existing.isPresent() && existing.get().getLines() != null) {
                lines.addAll(existing.get().getLines());
            }
            worthService.removeExistingWorthLines(lines);
            lines.add(worthService.buildWorthLine(totalWorth));
            copy.setComponent(ComponentTypes.LORE, new ItemLore(lines));
            return copy;
        } catch (Throwable ignored) {
            return peItem;
        }
    }

    private ItemStack stripWorthLore(ItemStack peItem) {
        try {
            Optional<ItemLore> existing = peItem.getComponent(ComponentTypes.LORE);
            if (existing.isEmpty() || existing.get().getLines() == null || existing.get().getLines().isEmpty()) {
                return peItem;
            }
            List<Component> lines = new ArrayList<>(existing.get().getLines());
            if (!worthService.removeExistingWorthLines(lines)) {
                return peItem;
            }
            ItemStack copy = peItem.copy();
            if (lines.isEmpty()) {
                copy.unsetComponent(ComponentTypes.LORE);
            } else {
                copy.setComponent(ComponentTypes.LORE, new ItemLore(lines));
            }
            return copy;
        } catch (Throwable ignored) {
            return peItem;
        }
    }

    private double computePacketItemWorth(ItemStack peItem) {
        if (peItem == null || peItem.isEmpty() || peItem.getType() == null) {
            return 0.0;
        }
        String key = peItem.getType().getName().getKey();
        if (key == null || key.isEmpty()) {
            return 0.0;
        }
        Material mat = Material.matchMaterial(key.toUpperCase(Locale.ROOT));
        if (mat == null || mat.isAir()) {
            return 0.0;
        }

        // Shulker Box / Container contents worth
        if (mat == Material.SHULKER_BOX || mat.name().endsWith("_SHULKER_BOX")) {
            Optional<ItemContainerContents> containerOpt = peItem.getComponent(ComponentTypes.CONTAINER);
            if (containerOpt.isPresent() && containerOpt.get().getItems() != null) {
                double contentsWorth = 0.0;
                for (ItemStack inner : containerOpt.get().getItems()) {
                    contentsWorth += computePacketItemWorth(inner);
                }
                if (contentsWorth > 0.0) {
                    return worthService.isIncludeShulkerBoxWorth()
                            ? contentsWorth + (worthService.getUnitWorth(mat) * peItem.getAmount())
                            : contentsWorth;
                }
            }
        }

        double unit = worthService.getUnitWorth(mat);
        return unit > 0.0 ? unit * peItem.getAmount() : 0.0;
    }
}
