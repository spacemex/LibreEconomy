package com.github.spacemex.libreeconomy.config;

import org.bukkit.configuration.file.FileConfiguration;

/**
 * Configuration for optional third-party integrations.
 *
 * <p>These integrations are not required for the
 * native LibreEconomy API to function.</p>
 *
 * @param vaultEnabled whether the Vault economy bridge is enabled
 * @param placeholder  PlaceholderAPI expansion settings
 */
public record IntegrationConfig(boolean vaultEnabled, PlaceholderSettings placeholder) {

    /**
     * PlaceholderAPI expansion and snapshot cache settings.
     *
     * <p>Cached values are intended for display purposes and
     * must not be used to authorize monetary operations.</p>
     *
     * @param enabled             whether the expansion is enabled
     * @param refreshSeconds      minimum interval between snapshot refresh attempts
     * @param maximumCacheEntries maximum number of cached player snapshots
     * @param unavailableValue    value returned when player data is unavailable
     */
    public record PlaceholderSettings(boolean enabled, int refreshSeconds, int maximumCacheEntries, String unavailableValue) {}

    /**
     * Loads optional integration settings from the plugin configuration.
     *
     * <p>Integration-specific validation is performed during
     * initialization of the corresponding integration.</p>
     *
     * @param config the plugin configuration
     * @return the integration configuration snapshot
     */
    public static IntegrationConfig load(FileConfiguration config) {
        String path = "Integrations.PlaceholderAPI.";

        return new IntegrationConfig(config.getBoolean("Integrations.Vault.enabled", true), new PlaceholderSettings(config.getBoolean(path + "enabled", true),
                config.getInt(path + "refresh-seconds", 5), config.getInt(path + "maximum-cache-entries", 2048),
                config.getString(path + "unavailable-value", "N/A")));
    }
}