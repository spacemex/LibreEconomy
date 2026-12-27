package com.github.spacemex.libreeconomy.integration.placeholderapi;

import com.github.spacemex.libreeconomy.LibreEconomy;

/**
 * Manages the optional PlaceholderAPI integration.
 */
public final class PlaceholderIntegration {

    private PlaceholderIntegration() {
    }

    public static Runnable install(LibreEconomy plugin) {

        var expansion = new LibreEconomyExpansion(plugin);

        if (!expansion.register()) {

            plugin.getLogger().warning(
                    "Failed to register PlaceholderAPI expansion."
            );

            // This expansion was not registered, so do
            // not unregister another provider's identifier.
            return () -> {
            };
        }

        plugin.getLogger().info(
                "[PlaceholderAPI] Registered LibreEconomy expansion."
        );

        return expansion::shutdown;
    }
}