package com.github.spacemex.libreeconomy.integration.placeholderapi;

import com.github.spacemex.libreeconomy.LibreEconomy;

/**
 * Manages registration of the optional PlaceholderAPI integration.
 *
 * <p>Isolates PlaceholderAPI-specific initialization from the
 * plugin's native economy functionality.</p>
 *
 * <p>The caller must verify that PlaceholderAPI is installed
 * and enabled before invoking this integration.</p>
 *
 * @see LibreEconomyExpansion
 */
public final class PlaceholderIntegration {

    private PlaceholderIntegration() {}

    /**
     * Registers LibreEconomy's internal PlaceholderAPI expansion.
     *
     * <p>Successful registration returns a cleanup callback that
     * unregisters the expansion and closes its snapshot cache.</p>
     *
     * <p>If registration is rejected, a warning is logged and
     * a no-operation cleanup callback is returned.</p>
     *
     * @param plugin the owning plugin instance
     * @return the integration cleanup callback
     */
    public static Runnable install(LibreEconomy plugin) {
        var expansion = new LibreEconomyExpansion(plugin);

        boolean registered = false;

        try {
            registered = expansion.register();

            if (!registered) {
                plugin.getLogger().warning("Failed to register PlaceholderAPI expansion.");

                return () -> {};
            }

            plugin.getLogger().info("[PlaceholderAPI] Registered LibreEconomy expansion.");

            return expansion::shutdown;
        } finally {
            if (!registered) {
                expansion.closeCache();
            }
        }
    }
}