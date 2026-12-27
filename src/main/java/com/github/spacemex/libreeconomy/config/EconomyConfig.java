package com.github.spacemex.libreeconomy.config;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.config.policy.CheckingPolicy;
import com.github.spacemex.libreeconomy.config.policy.PaymentPolicy;
import com.github.spacemex.libreeconomy.config.policy.SavingsPolicy;
import com.github.spacemex.libreeconomy.util.CurrencyFormat;
import com.github.spacemex.libreeconomy.util.Money;
import org.bukkit.configuration.file.FileConfiguration;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable snapshot of LibreEconomy's economy configuration.
 *
 * <p>All monetary values are represented in minor currency
 * units. Policies are loaded during plugin initialization.</p>
 *
 * @param startingBalance initial wallet balance
 * @param checkingEnabled whether checking accounts are enabled
 * @param savingsEnabled  whether savings accounts are enabled
 * @param currency        currency display configuration
 * @param checkingPolicy  checking account rules
 * @param savingsPolicy   savings interest rules
 * @param paymentPolicy   player payment rules
 */
public record EconomyConfig(long startingBalance, boolean checkingEnabled, boolean savingsEnabled,
                            CurrencyFormat currency, CheckingPolicy checkingPolicy, SavingsPolicy savingsPolicy,
                            PaymentPolicy paymentPolicy) {

    /**/
    public EconomyConfig {
        if (startingBalance < 0L) {
            throw new IllegalArgumentException("Starting balance cannot be negative.");
        }

        Objects.requireNonNull(currency);
        Objects.requireNonNull(checkingPolicy);
        Objects.requireNonNull(savingsPolicy);
        Objects.requireNonNull(paymentPolicy);
    }

    /**
     * Loads an economy configuration from the plugin's YAML.
     *
     * @param config Bukkit configuration
     * @return validated configuration snapshot
     * @throws IllegalArgumentException if a setting is invalid
     */
    public static EconomyConfig load(FileConfiguration config) {
        String path = "Economy.Settings.";

        boolean checkingEnabled = config.getBoolean(path + "checking", true);
        boolean savingsEnabled = config.getBoolean(path + "savings", true);

        long startingBalance = readMoney(config, path + "first-join-balance", "500.00");

        return new EconomyConfig(startingBalance, checkingEnabled, savingsEnabled, CurrencyFormat.fromConfig(config), loadCheckingPolicy(config, checkingEnabled),
                loadSavingsPolicy(config, savingsEnabled), loadPaymentPolicy(config, checkingEnabled, savingsEnabled));
    }

    /**
     * Loads checking account rules from the economy configuration.
     *
     * <p>Disabling checking accounts also disables overdraft
     * borrowing and automatic wallet debt collection.</p>
     */
    private static CheckingPolicy loadCheckingPolicy(FileConfiguration config, boolean enabled) {
        String path = "Economy.Banking.Checking.";

        return new CheckingPolicy(enabled && config.getBoolean(path + "allow-overdraft", true), readMoney(config, path + "max-overdraft", "10000.00"),
                readMoney(config, path + "overdraft-fee", "100.00"), enabled && config.getBoolean(path + "attempt-auto-collect", true));
    }

    /**
     * Loads savings interest rules from the economy configuration.
     *
     * <p>The configured interest interval is expressed in nominal
     * server ticks and converted to elapsed seconds, rounded upward.</p>
     *
     * <p>Disabling savings accounts also disables interest payments.</p>
     */
    private static SavingsPolicy loadSavingsPolicy(FileConfiguration config, boolean enabled) {
        String path = "Economy.Banking.Savings.";

        long ticks = config.getLong(path + "timer", 72000L);

        if (ticks <= 0L) {
            throw new IllegalArgumentException(path + "timer must be positive.");
        }

        long intervalSeconds = 1L + (ticks - 1L) / 20L;

        return new SavingsPolicy(enabled && config.getBoolean(path + "allow-interest", true), config.getBoolean(path + "require-permission", true),
                config.getBoolean(path + "enforce-online-only", false), readDecimal(config, path + "rate", "0.3"), intervalSeconds,
                readMoney(config, path + "minimum-balance", "100.00"), readOptionalMoneyLimit(config, path + "maximum-eligible-balance", "100000.00"),
                readOptionalMoneyLimit(config, path + "maximum-interest-payment", "500.00"), config.getBoolean(path + "apply-interest-to-debt", true),
                config.getBoolean(path + "disallow-with-debt", true));
    }

    /**
     * Loads voluntary player payment rules.
     *
     * <p>The available payment account types are derived from
     * the configured availability of checking and savings accounts.
     * Wallet accounts are always enabled.</p>
     */
    private static PaymentPolicy loadPaymentPolicy(FileConfiguration config, boolean checkingEnabled, boolean savingsEnabled) {
        String path = "Economy.Payments.";

        var enabledAccounts = EnumSet.of(AccountType.WALLET);

        if (checkingEnabled) {
            enabledAccounts.add(AccountType.CHECKING);
        }

        if (savingsEnabled) {
            enabledAccounts.add(AccountType.SAVINGS);
        }

        return new PaymentPolicy(config.getBoolean(path + "enabled", true), config.getBoolean(path + "require-checking", false), readMoney(config, path + "min-pay-amount", "0.01"),
                readOptionalMoneyLimit(config, path + "max-pay-amount", "-1"), config.getBoolean(path + "allow-offline-payments", true),
                config.getBoolean(path + "allow-overdraft-payments", true), config.getBoolean(path + "honor-ignored-list", true), config.getBoolean(path + "allow-player-toggle", true),
                config.getBoolean(path + "default-accept-payments", true), config.getBoolean(path + "allow-player-account-selection", true),
                readAccountType(config, path + "default-payment-account", AccountType.WALLET), enabledAccounts);
    }

    /**
     * Reads a decimal configuration value without converting
     * through floating-point arithmetic in this method.
     *
     * @throws IllegalArgumentException if the value cannot be parsed
     */
    private static BigDecimal readDecimal(FileConfiguration config, String path, String defaultValue) {
        try {
            return new BigDecimal(config.getString(path, defaultValue).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid decimal value at " + path, e);
        }
    }

    /**
     * Reads a non-negative monetary configuration value
     * and converts it from major to minor currency units.
     *
     * @throws IllegalArgumentException if the value is invalid,
     *                                  negative, or exceeds monetary limits
     */
    private static long readMoney(FileConfiguration config, String path, String defaultValue) {
        BigDecimal value = readDecimal(config, path, defaultValue);

        if (value.signum() < 0) {
            throw new IllegalArgumentException("Negative monetary value at " + path);
        }

        return toMinor(value, path);
    }

    /**
     * Reads a monetary limit, preserving -1 as the
     * sentinel value for an unlimited amount.
     */
    private static long readOptionalMoneyLimit(FileConfiguration config, String path, String defaultValue) {
        BigDecimal value = readDecimal(config, path, defaultValue);

        if (value.compareTo(BigDecimal.valueOf(-1)) == 0) {
            return -1L;
        }

        if (value.signum() < 0) {
            throw new IllegalArgumentException("Invalid monetary limit at " + path);
        }

        return toMinor(value, path);
    }

    /**
     * Converts a decimal monetary value into minor currency units.
     *
     * <p>Conversion failures include the configuration path
     * to assist with diagnosing invalid settings.</p>
     */
    private static long toMinor(BigDecimal value, String path) {
        try {
            return Money.toMinor(value);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Monetary value exceeds limits at " + path, e);
        }
    }

    /**
     * Reads an account type using case-insensitive enum matching.
     *
     * @throws IllegalArgumentException if the configured account type
     *                                  is not recognized
     */
    private static AccountType readAccountType(FileConfiguration config, String path, AccountType defaultValue) {
        try {
            return AccountType.valueOf(config.getString(path, defaultValue.name()).trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid account type at " + path, e);
        }
    }
}