package com.github.spacemex.libreeconomy.config;

import org.bukkit.configuration.file.FileConfiguration;

/**
 * Configuration for optional third-party integrations.
 *
 * <p>These integrations are not required for the
 * native LibreEconomy API to function.</p>
 */
public record IntegrationConfig(boolean vaultEnabled, PlaceholderSettings placeholder) {

    /**
     * PlaceholderAPI expansion and snapshot cache settings.
     */
    public record PlaceholderSettings(boolean enabled, int refreshSeconds, int maximumCacheEntries, String unavailableValue) {}

    public static IntegrationConfig load(FileConfiguration config) {
        String path = "Integrations.PlaceholderAPI.";

        return new IntegrationConfig(config.getBoolean("Integrations.Vault.enabled", true), new PlaceholderSettings(config.getBoolean(path + "enabled", true),
                config.getInt(path + "refresh-seconds", 5), config.getInt(path + "maximum-cache-entries", 2048),
                config.getString(path + "unavailable-value", "N/A")));
    }
}