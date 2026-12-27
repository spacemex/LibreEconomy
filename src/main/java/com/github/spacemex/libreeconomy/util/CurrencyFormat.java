package com.github.spacemex.libreeconomy.util;

import org.bukkit.configuration.file.FileConfiguration;

import java.math.BigDecimal;

/**
 * Immutable configuration for displaying monetary amounts.
 *
 * <p>Currency formatting affects presentation only and does
 * not modify the underlying monetary value or currency scale.</p>
 *
 * @param symbol   the displayed currency symbol
 * @param singular the singular currency name
 * @param plural   the plural currency name
 * @param suffix   whether the symbol appears after the amount
 */
public record CurrencyFormat(String symbol, String singular, String plural, boolean suffix) {

    /**
     * Loads currency display settings from the plugin configuration.
     *
     * @param config the plugin configuration
     * @return the currency formatting configuration
     */
    public static CurrencyFormat fromConfig(FileConfiguration config) {
        String path = "Economy.Currency.";

        return new CurrencyFormat(config.getString(path + "symbol", "$"), config.getString(path + "singular", "Dollar"), config.getString(path + "plural", "Dollars"), config.getBoolean(path + "suffix", false));
    }

    /**
     * Formats a monetary amount using the configured currency symbol.
     *
     * <p>Negative amounts place the minus sign before the entire
     * formatted value, regardless of currency symbol placement.</p>
     *
     * <p>No digit grouping or locale-specific decimal formatting
     * is applied.</p>
     *
     * @param amount the amount in minor currency units
     * @return the formatted currency string
     */
    public String format(long amount) {
        return formatMajor(Money.toMajor(amount));
    }

    /**
     * Formats outstanding checking debt as a non-negative monetary amount.
     *
     * <p>Uses arbitrary-precision arithmetic so the magnitude of
     * {@link Long#MIN_VALUE} can be displayed without overflow.</p>
     *
     * <p>Non-negative checking balances produce a formatted zero amount.</p>
     *
     * @param checkingBalance the signed checking balance in minor currency units
     * @return the formatted outstanding debt
     */
    public String formatDebt(long checkingBalance) {
        BigDecimal debt = Money.toMajor(checkingBalance).negate().max(BigDecimal.ZERO);

        return formatMajor(debt);
    }

    /**
     * Formats an exact decimal amount using the configured currency symbol.
     *
     * @param amount the amount in major currency units
     * @return the formatted currency string
     */
    private String formatMajor(BigDecimal amount) {
        String value = amount.abs().setScale(Money.SCALE).toPlainString();
        String formatted = suffix ? value + symbol : symbol + value;

        return amount.signum() < 0 ? "-" + formatted : formatted;
    }
}