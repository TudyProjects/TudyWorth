package com.tudysmp.tudyworth.service;

import com.tudysmp.tudyworth.storage.StorageProvider;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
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

    private static final DecimalFormat PRICE_FORMAT = new DecimalFormat("#,##0.##");
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final JavaPlugin plugin;
    private final MessageService messageService;
    private final StorageProvider storageProvider;
    private final Path worthPath;
    private final NamespacedKey worthTagKey;

    private volatile Map<Material, Double> prices = new EnumMap<>(Material.class);
    private final Map<UUID, Boolean> displayEnabled = new ConcurrentHashMap<>();

    public WorthService(JavaPlugin plugin, MessageService messageService, StorageProvider storageProvider) {
        this.plugin = plugin;
        this.messageService = messageService;
        this.storageProvider = storageProvider;
        this.worthPath = plugin.getDataPath().resolve("worth.yml");
        this.worthTagKey = new NamespacedKey(plugin, "worth_lore");
        reloadPrices();
        loadPlayersAsync();
    }

    public void reloadPrices() {
        if (!Files.isRegularFile(worthPath)) {
            plugin.saveResource("worth.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(worthPath.toFile());
        ConfigurationSection section = yaml.getConfigurationSection("worth");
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

    public void loadPlayersAsync() {
        storageProvider.init()
                .thenCompose(v -> storageProvider.loadAllDisplayStates())
                .thenAccept(displayEnabled::putAll);
    }

    public void shutdown() {
        storageProvider.shutdown();
    }

    public boolean isDisplayEnabled(UUID uuid) {
        boolean def = plugin.getConfig().getBoolean("display.default-enabled", true);
        return displayEnabled.getOrDefault(uuid, def);
    }

    public boolean toggleDisplay(UUID uuid) {
        boolean next = !isDisplayEnabled(uuid);
        displayEnabled.put(uuid, next);
        storageProvider.saveDisplayState(uuid, next);
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            online.getScheduler().run(plugin, t -> refreshPlayerInventory(online), null);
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
        return Math.max(0.0, plugin.getConfig().getDouble("display.default-worth", 1.0));
    }

    public String formatPrice(double value) {
        if (value >= 1_000_000_000_000.0) {
            return PRICE_FORMAT.format(value / 1_000_000_000_000.0) + "T";
        }
        if (value >= 1_000_000_000.0) {
            return PRICE_FORMAT.format(value / 1_000_000_000.0) + "B";
        }
        if (value >= 1_000_000.0) {
            return PRICE_FORMAT.format(value / 1_000_000.0) + "M";
        }
        if (value >= 1_000.0) {
            return PRICE_FORMAT.format(value / 1_000.0) + "K";
        }
        return PRICE_FORMAT.format(value);
    }

    public void refreshPlayerInventory(Player player) {
        boolean enabled = isDisplayEnabled(player.getUniqueId());
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType().isAir()) {
                continue;
            }
            if (enabled) {
                applyWorthLore(item);
            } else {
                stripWorthLore(item);
            }
        }
    }

    public void applyWorthLore(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        double unit = getUnitWorth(item.getType());
        if (unit <= 0.0) {
            stripWorthLore(item);
            return;
        }

        // Display total stack value (unit * amount); WorthListener handles seamless stacking across different stack sizes
        double shownValue = unit * item.getAmount();

        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }

        List<Component> lore = meta.hasLore() && meta.lore() != null
                ? new ArrayList<>(meta.lore())
                : new ArrayList<>();

        removeExistingWorthLines(lore);

        String format = plugin.getConfig().getString("display.lore-format", "<gray>DEĞER: </gray><#00FF00>~<value>$</#00FF00>");
        Component worthLine = messageService.parse(format, Placeholder.unparsed("value", formatPrice(shownValue)))
                .decoration(TextDecoration.ITALIC, false);
        lore.add(worthLine);

        meta.lore(lore);
        meta.getPersistentDataContainer().set(worthTagKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
    }

    public void stripWorthLore(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        boolean hasTag = meta.getPersistentDataContainer().has(worthTagKey, PersistentDataType.BYTE);
        if (!hasTag && (!meta.hasLore() || meta.lore() == null)) {
            return;
        }

        List<Component> lore = meta.hasLore() && meta.lore() != null
                ? new ArrayList<>(meta.lore())
                : new ArrayList<>();
        boolean removed = removeExistingWorthLines(lore);
        if (removed || hasTag) {
            meta.lore(lore.isEmpty() ? null : lore);
            meta.getPersistentDataContainer().remove(worthTagKey);
            item.setItemMeta(meta);
        }
    }

    public boolean areSameIgnoringWorth(ItemStack a, ItemStack b) {
        if (a == null || b == null || a.getType().isAir() || b.getType().isAir()) {
            return false;
        }
        if (a.getType() != b.getType()) {
            return false;
        }
        ItemStack cleanA = a.clone();
        cleanA.setAmount(1);
        stripWorthLore(cleanA);

        ItemStack cleanB = b.clone();
        cleanB.setAmount(1);
        stripWorthLore(cleanB);

        return cleanA.isSimilar(cleanB);
    }

    private boolean removeExistingWorthLines(List<Component> lore) {
        String configuredPrefix = "";
        String format = plugin.getConfig().getString("display.lore-format", "");
        int idx = format.indexOf("<value>");
        if (idx > 0) {
            configuredPrefix = PLAIN.serialize(messageService.parse(format.substring(0, idx)))
                    .trim()
                    .toLowerCase(Locale.ROOT);
        }
        final String dynamicPrefix = configuredPrefix;

        return lore.removeIf(line -> {
            String plain = PLAIN.serialize(line).trim();
            String lower = plain.toLowerCase(Locale.ROOT);
            String upper = plain.toUpperCase(Locale.ROOT);
            if (upper.startsWith("DEĞER:") || upper.startsWith("DEGER:")
                    || lower.startsWith("ᴅᴇɢᴇʀ:") || lower.startsWith("ᴅᴇğᴇʀ:")) {
                return true;
            }
            return !dynamicPrefix.isEmpty() && lower.startsWith(dynamicPrefix);
        });
    }
}
