package com.github.spacemex.libreeconomy.util;

import org.bukkit.configuration.file.FileConfiguration;

public record CurrencyFormat(String symbol, String singular, String plural, boolean suffix) {

    public static CurrencyFormat fromConfig(FileConfiguration config) {
        String path = "Economy.Currency.";

        return new CurrencyFormat(
                config.getString(path + "symbol", "$"),
                config.getString(path + "singular", "Dollar"),
                config.getString(path + "plural", "Dollars"),
                config.getBoolean(path + "suffix", false)
        );
    }

    public String format(long amount) {
        String value = Money.toMajor(amount).abs().toPlainString();
        String formatted = suffix ? value + symbol : symbol + value;

        return amount < 0 ? "-" + formatted : formatted;
    }
}