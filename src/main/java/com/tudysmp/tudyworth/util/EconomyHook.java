package com.tudysmp.tudyworth.util;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;
import java.text.DecimalFormat;

public final class EconomyHook {

    private static final DecimalFormat SHORT_FORMAT = new DecimalFormat("#,##0.##");

    private Object economyProvider;
    private Method getBalanceMethod;
    private Method withdrawMethod;
    private Method depositMethod;

    public EconomyHook() {
        setup();
    }

    public void setup() {
        try {
            Class<?> economyClass = Class.forName("net.milkbowl.vault.economy.Economy");
            RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(economyClass);
            if (rsp != null) {
                this.economyProvider = rsp.getProvider();
                this.getBalanceMethod = economyClass.getMethod("getBalance", OfflinePlayer.class);
                this.withdrawMethod = economyClass.getMethod("withdrawPlayer", OfflinePlayer.class, double.class);
                this.depositMethod = economyClass.getMethod("depositPlayer", OfflinePlayer.class, double.class);
            }
        } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            this.economyProvider = null;
        }
    }

    public double getBalance(OfflinePlayer player) {
        if (economyProvider == null) {
            setup();
        }
        if (economyProvider == null || getBalanceMethod == null || player == null) {
            return 0.0;
        }
        try {
            Object res = getBalanceMethod.invoke(economyProvider, player);
            if (res instanceof Number num) {
                return num.doubleValue();
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return 0.0;
    }

    public boolean transfer(OfflinePlayer from, OfflinePlayer to, double amount) {
        if (economyProvider == null) {
            setup();
        }
        if (economyProvider == null || withdrawMethod == null || depositMethod == null || amount <= 0.0) {
            return false;
        }
        if (getBalance(from) < amount) {
            return false;
        }
        try {
            withdrawMethod.invoke(economyProvider, from, amount);
            depositMethod.invoke(economyProvider, to, amount);
            return true;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    public String formatBalance(double amount) {
        if (amount >= 1_000_000_000_000.0) {
            return SHORT_FORMAT.format(amount / 1_000_000_000_000.0) + "T";
        }
        if (amount >= 1_000_000_000.0) {
            return SHORT_FORMAT.format(amount / 1_000_000_000.0) + "B";
        }
        if (amount >= 1_000_000.0) {
            return SHORT_FORMAT.format(amount / 1_000_000.0) + "M";
        }
        if (amount >= 1_000.0) {
            return SHORT_FORMAT.format(amount / 1_000.0) + "K";
        }
        return SHORT_FORMAT.format(amount);
    }
}
