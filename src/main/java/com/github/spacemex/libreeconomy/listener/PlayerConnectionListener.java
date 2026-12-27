package com.github.spacemex.libreeconomy.listener;

import com.github.spacemex.libreeconomy.service.EconomyService;
import com.github.spacemex.libreeconomy.util.Money;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.sql.SQLException;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class PlayerConnectionListener implements Listener {

    private final EconomyService economy;
    private final Logger logger;

    public PlayerConnectionListener(EconomyService economy, Logger logger) {
        this.economy = economy;
        this.logger = logger;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }

        try {
            economy.getOrCreateAccount(event.getUniqueId());
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Failed to initialize economy account for " + event.getUniqueId(), e);
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        initializeAccount(event.getPlayer().getUniqueId());
    }

    public void initializeAccount(UUID playerId) {
        economy.getOrCreateAccountAsync(playerId).whenComplete((account, throwable) -> {
            if (throwable != null) {
                logger.log(Level.SEVERE, "Failed to initialize account for " + playerId, throwable);

                return;
            }

            logger.info("Loaded economy account for " + playerId + " | Balance: " + Money.format(account.balance()));
        });
    }
}