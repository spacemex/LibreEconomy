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

/**
 * Coordinates economy account initialization during player connections.
 *
 * <p>Account initialization is attempted during asynchronous
 * pre-login processing for players whose login is allowed.</p>
 *
 * <p>An additional initialization attempt occurs when the player
 * joins, providing a fallback if pre-login initialization failed
 * or did not occur.</p>
 *
 * <p>Existing accounts retain their balances. Newly created
 * accounts receive the configured starting wallet balance.</p>
 *
 * <p>Account initialization failures are logged without explicitly
 * rejecting or disconnecting the player.</p>
 *
 * @see EconomyService
 */
public final class PlayerConnectionListener implements Listener {

    private final EconomyService economy;
    private final Logger logger;

    /**
     * Constructs the player connection listener.
     *
     * @param economy the native economy service
     * @param logger  the logger used to report initialization results
     */
    public PlayerConnectionListener(EconomyService economy, Logger logger) {
        this.economy = economy;
        this.logger = logger;
    }

    /**
     * Attempts to initialize an economy account during player pre-login.
     *
     * <p>Only players whose current login result is ALLOWED
     * are processed.</p>
     *
     * <p>The database operation executes synchronously on the
     * asynchronous pre-login event thread, allowing initialization
     * to complete before normal login processing continues.</p>
     *
     * <p>SQL failures are logged without modifying the login result.</p>
     *
     * @param event the asynchronous player pre-login event
     */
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

    /**
     * Submits an additional economy account initialization
     * attempt when a player joins the server.
     *
     * <p>Database operations execute asynchronously to avoid
     * blocking the Minecraft server thread.</p>
     *
     * @param event the player join event
     */
    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        initializeAccount(event.getPlayer().getUniqueId());
    }

    /**
     * Asynchronously retrieves or creates a player's economy account.
     *
     * <p>This method may also be used during plugin initialization
     * for players who are already connected to the server.</p>
     *
     * <p>Existing accounts are not reset. Successful initialization
     * logs the retrieved wallet balance, while exceptional
     * completions are logged as errors.</p>
     *
     * <p>The completion handler does not perform Bukkit player
     * operations and does not require the server thread.</p>
     *
     * @param playerId the player's unique identifier
     */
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