package com.github.spacemex.libreeconomy.integration.vault;

import com.github.spacemex.libreeconomy.LibreEconomy;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.ServicePriority;

public final class VaultIntegration {

    private VaultIntegration() {}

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