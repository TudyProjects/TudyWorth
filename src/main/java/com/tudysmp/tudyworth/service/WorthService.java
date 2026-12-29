package com.tudysmp.tudyworth.service;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.ShulkerBox;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class WorthService {

    private static final ThreadLocal<DecimalFormat> PRICE_FORMAT = ThreadLocal.withInitial(() -> new DecimalFormat("#,##0.##"));
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final JavaPlugin plugin;
    private final MessageService messageService;
    private final Path worthPath;
    private final NamespacedKey toggleKey;
    private final NamespacedKey legacyWorthTagKey;
    private final Map<UUID, Boolean> displayEnabledCache = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> customGuiTopSize = new ConcurrentHashMap<>();

    private volatile Map<Material, Double> prices = new EnumMap<>(Material.class);

    public WorthService(JavaPlugin plugin, MessageService messageService) {
        this.plugin = plugin;
        this.messageService = messageService;
        this.worthPath = plugin.getDataPath().resolve("worth.yml");
        this.toggleKey = new NamespacedKey(plugin, "worth_display");
        this.legacyWorthTagKey = new NamespacedKey(plugin, "worth_lore");
        reloadPrices();
    }

    public void reloadPrices() {
        if (!Files.isRegularFile(worthPath)) {
            plugin.saveResource("worth.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(worthPath.toFile());
        ConfigurationSection section = yaml.getConfigurationSection("worth");
        if (section == null) {
            section = yaml.getConfigurationSection("price-list");
        }
        Map<Material, Double> loaded = new EnumMap<>(Material.class);
        if (section != null) {
            for (String key : section.getKeys(false)) {
                Material mat = Material.matchMaterial(key.trim().toUpperCase(Locale.ROOT));
                if (mat != null && !mat.isAir()) {
                    double price = section.getDouble(key, 0.0);
                    if (price > 0.0) {
                        loaded.put(mat, price);
                    }
                }
            }
        }
        this.prices = loaded;
    }

    public void cachePlayerToggle(Player player) {
        boolean def = plugin.getConfig().getBoolean("display.default-enabled", true);
        Byte val = player.getPersistentDataContainer().get(toggleKey, PersistentDataType.BYTE);
        displayEnabledCache.put(player.getUniqueId(), val == null ? def : val != 0);
    }

    public void clearPlayerCache(UUID uuid) {
        displayEnabledCache.remove(uuid);
        customGuiTopSize.remove(uuid);
    }

    public void setCustomGuiTopSize(UUID uuid, int size) {
        customGuiTopSize.put(uuid, size);
    }

    public void clearCustomGuiTopSize(UUID uuid) {
        customGuiTopSize.remove(uuid);
    }

    public int getCustomGuiTopSize(UUID uuid) {
        return customGuiTopSize.getOrDefault(uuid, 0);
    }

    public boolean isDisplayEnabled(UUID uuid) {
        Boolean cached = displayEnabledCache.get(uuid);
        if (cached != null) {
            return cached;
        }
        return plugin.getConfig().getBoolean("display.default-enabled", true);
    }

    public boolean toggleDisplay(UUID uuid) {
        boolean next = !isDisplayEnabled(uuid);
        displayEnabledCache.put(uuid, next);
        Player player = Bukkit.getPlayer(uuid);
        if (player != null && player.isOnline()) {
            player.getScheduler().run(plugin, t -> {
                player.getPersistentDataContainer().set(toggleKey, PersistentDataType.BYTE, (byte) (next ? 1 : 0));
                player.updateInventory();
            }, null);
        }
        return next;
    }

    public double getUnitWorth(Material material) {
        if (material == null || material.isAir()) {
            return 0.0;
        }
        Double explicit = prices.get(material);
        if (explicit != null) {
            return explicit;
        }
        return Math.max(0.0, plugin.getConfig().getDouble("display.default-worth", 0.0));
    }

    public boolean isIncludeShulkerBoxWorth() {
        return plugin.getConfig().getBoolean("display.shulker-include-box-worth", false);
    }

    public double getItemWorth(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return 0.0;
        }
        Material mat = item.getType();
        if ((mat == Material.SHULKER_BOX || mat.name().endsWith("_SHULKER_BOX"))
                && item.hasItemMeta()
                && item.getItemMeta() instanceof BlockStateMeta bsm
                && bsm.getBlockState() instanceof ShulkerBox shulker) {
            Inventory inv = shulker.getInventory();
            double contentsWorth = 0.0;
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack inner = inv.getItem(i);
                if (inner != null && !inner.getType().isAir()) {
                    contentsWorth += getItemWorth(inner);
                }
            }
            if (contentsWorth > 0.0) {
                return isIncludeShulkerBoxWorth()
                        ? contentsWorth + (getUnitWorth(mat) * item.getAmount())
                        : contentsWorth;
            }
        }
        double unit = getUnitWorth(mat);
        return unit > 0.0 ? unit * item.getAmount() : 0.0;
    }

    public Component buildWorthLine(double totalWorth) {
        String format = resolveLoreFormat();
        return messageService.parse(format, Placeholder.unparsed("value", formatPrice(totalWorth)))
                .decoration(TextDecoration.ITALIC, false);
    }

    public String formatPrice(double value) {
        DecimalFormat fmt = PRICE_FORMAT.get();
        if (value >= 1_000_000_000_000.0) {
            return fmt.format(value / 1_000_000_000_000.0) + "T";
        }
        if (value >= 1_000_000_000.0) {
            return fmt.format(value / 1_000_000_000.0) + "B";
        }
        if (value >= 1_000_000.0) {
            return fmt.format(value / 1_000_000.0) + "M";
        }
        if (value >= 1_000.0) {
            return fmt.format(value / 1_000.0) + "K";
        }
        return fmt.format(value);
    }

    /**
     * Returns a client-side decorated copy of the item with stack-total worth lore,
     * leaving the actual server-side ItemStack untouched (zero stacking issues).
     */
    public ItemStack decorateClientItem(ItemStack original) {
        if (original == null || original.getType().isAir()) {
            return original;
        }
        double unit = getUnitWorth(original.getType());
        if (unit <= 0.0) {
            return original;
        }
        ItemStack copy = original.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta == null) {
            return original;
        }
        List<Component> lore = meta.hasLore() && meta.lore() != null
                ? new ArrayList<>(meta.lore())
                : new ArrayList<>();

        removeExistingWorthLines(lore);

        double total = unit * copy.getAmount();
        String format = resolveLoreFormat();
        Component worthLine = messageService.parse(format, Placeholder.unparsed("value", formatPrice(total)))
                .decoration(TextDecoration.ITALIC, false);
        lore.add(worthLine);
        meta.lore(lore);
        copy.setItemMeta(meta);
        return copy;
    }

    private String resolveLoreFormat() {
        String loc = plugin.getConfig().getString("locale", "en").trim().toLowerCase(Locale.ROOT);
        if ("tr".equals(loc)) {
            return plugin.getConfig().getString("display.lore-format-tr", "<gray>ᴅᴇɢᴇʀ: </gray><aqua>$<value></aqua>");
        }
        return plugin.getConfig().getString("display.lore-format-en", "<gray>ᴡᴏʀᴛʜ: </gray><aqua>$<value></aqua>");
    }

    /**
     * One-time cleanup for items that had server-side worth lore from older versions.
     */
    public void stripLegacyWorthFromInventory(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
                continue;
            }
            ItemMeta meta = item.getItemMeta();
            if (meta == null) continue;
            boolean hasTag = meta.getPersistentDataContainer().has(legacyWorthTagKey, PersistentDataType.BYTE);
            List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            boolean removed = removeExistingWorthLines(lore);
            if (hasTag || removed) {
                meta.lore(lore.isEmpty() ? null : lore);
                meta.getPersistentDataContainer().remove(legacyWorthTagKey);
                item.setItemMeta(meta);
            }
        }
        player.updateInventory();
    }

    public boolean removeExistingWorthLines(List<Component> lore) {
        return lore.removeIf(line -> {
            String plain = PLAIN.serialize(line).trim();
            String lower = plain.toLowerCase(Locale.ROOT);
            String upper = plain.toUpperCase(Locale.ROOT);
            return upper.startsWith("DEĞER:") || upper.startsWith("DEGER:") || upper.startsWith("WORTH:")
                    || lower.startsWith("ᴅᴇɢᴇʀ:") || lower.startsWith("ᴅᴇğᴇʀ:") || lower.startsWith("ᴡᴏʀᴛʜ:");
        });
    }
}
