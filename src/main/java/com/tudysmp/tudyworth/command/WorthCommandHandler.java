package com.tudysmp.tudyworth.command;

import com.tudysmp.tudyworth.TudyWorthPlugin;
import com.tudysmp.tudyworth.service.MessageService;
import com.tudysmp.tudyworth.service.WorthService;
import com.tudysmp.tudyworth.util.EconomyHook;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class WorthCommandHandler implements TabExecutor {

    private final TudyWorthPlugin plugin;
    private final WorthService worthService;
    private final EconomyHook economyHook;
    private final MessageService messageService;

    public WorthCommandHandler(
            TudyWorthPlugin plugin,
            WorthService worthService,
            EconomyHook economyHook,
            MessageService messageService
    ) {
        this.plugin = plugin;
        this.worthService = worthService;
        this.economyHook = economyHook;
        this.messageService = messageService;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if ("tudyworth".equals(cmd)) {
            if (!sender.hasPermission("tudyworth.admin")) {
                messageService.send(sender, "no-permission");
                return true;
            }
            if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
                plugin.reloadPluginConfigs();
                messageService.send(sender, "reloaded");
                return true;
            }
            sender.sendMessage(messageService.parse("<aqua>Kullanım: <white>/tudyworth reload</white></aqua>"));
            return true;
        }

        if ("para".equals(cmd)) {
            return handleBalance(sender, args);
        }

        if ("pay".equals(cmd)) {
            return handlePay(sender, args);
        }

        if (!(sender instanceof Player player)) {
            messageService.send(sender, "only-players");
            return true;
        }

        if ("worthtoggle".equals(cmd)) {
            boolean enabled = worthService.toggleDisplay(player.getUniqueId());
            messageService.send(player, enabled ? "worth-display-enabled" : "worth-display-disabled");
            return true;
        }

        if ("worth".equals(cmd)) {
            ItemStack item = player.getInventory().getItemInMainHand();
            if (item.getType().isAir()) {
                messageService.send(player, "no-item-in-hand");
                return true;
            }

            double total = worthService.getItemWorth(item);
            double unit = item.getAmount() > 0 ? total / item.getAmount() : total;
            String itemName = formatMaterialName(item.getType().name());
            if (total <= 0.0) {
                messageService.send(player, "item-no-worth", Placeholder.unparsed("item", itemName));
                return true;
            }

            messageService.send(
                    player,
                    "item-worth",
                    Placeholder.unparsed("item", itemName),
                    Placeholder.unparsed("amount", String.valueOf(item.getAmount())),
                    Placeholder.unparsed("unit", worthService.formatPrice(unit)),
                    Placeholder.unparsed("total", worthService.formatPrice(total))
            );
            return true;
        }

        return false;
    }

    private boolean handleBalance(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                messageService.send(sender, "only-players");
                return true;
            }
            double bal = economyHook.getBalance(player);
            messageService.send(player, "balance-self", Placeholder.unparsed("balance", economyHook.formatBalance(bal)));
            return true;
        }

        String targetName = args[0];
        Player online = Bukkit.getPlayerExact(targetName);
        OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayerIfCached(targetName);
        if (target == null || (!target.hasPlayedBefore() && !target.isOnline())) {
            messageService.send(sender, "player-not-found", Placeholder.unparsed("target", targetName));
            return true;
        }

        double bal = economyHook.getBalance(target);
        String resolvedName = target.getName() != null ? target.getName() : targetName;
        messageService.send(
                sender,
                "balance-other",
                Placeholder.unparsed("target", resolvedName),
                Placeholder.unparsed("balance", economyHook.formatBalance(bal))
        );
        return true;
    }

    private boolean handlePay(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messageService.send(sender, "only-players");
            return true;
        }
        if (args.length < 2) {
            messageService.send(player, "pay-usage");
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            target = Bukkit.getPlayer(args[0]);
        }
        if (target == null || !target.isOnline()) {
            messageService.send(player, "player-not-found", Placeholder.unparsed("target", args[0]));
            return true;
        }
        if (target.getUniqueId().equals(player.getUniqueId())) {
            messageService.send(player, "pay-self");
            return true;
        }

        double amount = parseAmount(args[1]);
        if (Double.isNaN(amount) || Double.isInfinite(amount) || amount <= 0.0) {
            messageService.send(player, "pay-invalid-amount");
            return true;
        }

        double currentBal = economyHook.getBalance(player);
        if (currentBal < amount) {
            messageService.send(player, "pay-insufficient", Placeholder.unparsed("balance", economyHook.formatBalance(currentBal)));
            return true;
        }

        if (!economyHook.transfer(player, target, amount)) {
            messageService.send(player, "pay-insufficient", Placeholder.unparsed("balance", economyHook.formatBalance(currentBal)));
            return true;
        }

        String formatted = economyHook.formatBalance(amount);
        messageService.send(player, "pay-sent",
                Placeholder.unparsed("target", target.getName()),
                Placeholder.unparsed("amount", formatted));
        if (isPayAlertsEnabled(target.getUniqueId())) {
            messageService.send(target, "pay-received",
                    Placeholder.unparsed("sender", player.getName()),
                    Placeholder.unparsed("amount", formatted));
        }
        return true;
    }

    private boolean isPayAlertsEnabled(java.util.UUID uuid) {
        org.bukkit.plugin.Plugin settings = Bukkit.getPluginManager().getPlugin("TudySettings");
        if (settings == null || !settings.isEnabled()) return true;
        try {
            java.lang.reflect.Method m = settings.getClass().getMethod("isPayAlertsEnabled", java.util.UUID.class);
            Object res = m.invoke(settings, uuid);
            return !(res instanceof Boolean b) || b;
        } catch (ReflectiveOperationException ignored) {
            return true;
        }
    }

    private double parseAmount(String raw) {
        if (raw == null || raw.isBlank()) {
            return -1.0;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT).replace(",", "");
        double multiplier = 1.0;
        if (s.endsWith("t")) {
            multiplier = 1_000_000_000_000.0;
            s = s.substring(0, s.length() - 1);
        } else if (s.endsWith("b")) {
            multiplier = 1_000_000_000.0;
            s = s.substring(0, s.length() - 1);
        } else if (s.endsWith("m")) {
            multiplier = 1_000_000.0;
            s = s.substring(0, s.length() - 1);
        } else if (s.endsWith("k")) {
            multiplier = 1_000.0;
            s = s.substring(0, s.length() - 1);
        }
        try {
            return Double.parseDouble(s) * multiplier;
        } catch (NumberFormatException ex) {
            return -1.0;
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if ("tudyworth".equals(cmd)) {
            if (args.length == 1 && sender.hasPermission("tudyworth.admin")) {
                return "reload".startsWith(args[0].toLowerCase(Locale.ROOT)) ? List.of("reload") : List.of();
            }
            return List.of();
        }
        if (("para".equals(cmd) || "pay".equals(cmd)) && args.length == 1) {
            String lower = args[0].toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(lower)) {
                    names.add(p.getName());
                }
            }
            return names;
        }
        if ("pay".equals(cmd) && args.length == 2) {
            return List.of("100", "1k", "10k", "100k", "1m");
        }
        return List.of();
    }

    private String formatMaterialName(String raw) {
        String[] parts = raw.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(' ');
            if (!parts[i].isEmpty()) {
                sb.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
            }
        }
        return sb.toString();
    }
}
