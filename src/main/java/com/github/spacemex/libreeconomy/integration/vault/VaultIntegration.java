package com.github.spacemex.libreeconomy.integration.vault;

import com.github.spacemex.libreeconomy.LibreEconomy;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.ServicePriority;

/**
 * Manages registration of the optional Vault economy bridge.
 *
 * <p>Allows Vault-compatible plugins to access LibreEconomy's
 * wallet-based economy without depending on its native API.</p>
 *
 * <p>The caller must verify that Vault is installed and
 * enabled before invoking this integration.</p>
 *
 * @see LocalEconomy
 */
public final class VaultIntegration {

    private VaultIntegration() {}

    /**
     * Registers LibreEconomy as a Vault economy provider.
     *
     * <p>If an economy provider is already registered, the existing
     * provider is retained and LibreEconomy's Vault bridge is
     * not installed. The native economy remains available.</p>
     *
     * <p>Successful registration uses the highest service priority
     * and returns a callback that unregisters the specific provider.</p>
     *
     * @param plugin the owning plugin instance
     * @return the integration cleanup callback, or a no-operation
     *         callback when registration is skipped
     */
    public static Runnable install(LibreEconomy plugin) {
        var services = plugin.getServer().getServicesManager();

        Economy existing = services.load(Economy.class);

        if (existing != null) {
            plugin.getLogger().warning("[Vault] Existing economy provider detected: " + existing.getName());
            plugin.getLogger().warning("[Vault] Bridge disabled. Native economy remains active.");

            return () -> {};
        }

        Economy provider = new LocalEconomy(plugin);

        services.register(Economy.class, provider, plugin, ServicePriority.Highest);

        plugin.getLogger().info("[Vault] Registered LibreEconomy provider.");

        return () -> services.unregister(Economy.class, provider);
    }
}