package com.github.spacemex.libreeconomy.api;

import com.github.spacemex.libreeconomy.model.PaymentPreferences;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Provides voluntary player payments and payment preference management.
 *
 * <p>Payments respect the configured payment policy, including account
 * selection, payment limits, offline restrictions, incoming payment
 * preferences, and ignored-player relationships.</p>
 *
 * <p>All monetary amounts are expressed in minor currency units.</p>
 *
 * <p>Database operations execute asynchronously. Completion callbacks
 * are not guaranteed to execute on the Minecraft server thread.</p>
 *
 * <p>This service is available through Bukkit's ServicesManager.</p>
 *
 * @see LibreEconomyAPI
 * @see PaymentPreferences
 */
public interface PaymentAPI {

    /**
     * Represents the result of changing an incoming payment preference.
     *
     * @param result          the operation result
     * @param acceptsPayments the resulting acceptance preference when successful
     */
    record ToggleResult(EconomyResult result, boolean acceptsPayments) {

        /**
         * Determines whether the preference change succeeded.
         *
         * @return true if the operation succeeded
         */
        public boolean isSuccess() {
            return result.isSuccess();
        }
    }

    /**
     * Performs a voluntary player-to-player payment.
     *
     * <p>The sender's effective payment account is resolved according
     * to their saved preference and the current server configuration.
     * Funds are credited to the recipient's wallet.</p>
     *
     * <p>Payment preferences and monetary changes are evaluated within
     * the same database transaction. Applicable overdraft fees and
     * automatic debt recovery may affect the resulting balances.</p>
     *
     * <p>This method must be called on the server thread. Offline
     * restrictions are evaluated when the payment is submitted.</p>
     *
     * @param senderId   the sender's unique identifier
     * @param receiverId the recipient's unique identifier
     * @param amount     the positive payment amount in minor currency units
     * @return a future containing the payment result
     */
    CompletableFuture<EconomyResult> payAsync(UUID senderId, UUID receiverId, long amount);

    /**
     * Retrieves a player's payment preferences.
     *
     * <p>Unset preferences inherit configured defaults. The returned
     * payment account is resolved against the current payment policy.</p>
     *
     * @param playerId the player's unique identifier
     * @return a future containing the preference snapshot,
     * or an empty optional if the account does not exist
     */
    CompletableFuture<Optional<PaymentPreferences>> getPreferencesAsync(UUID playerId);

    /**
     * Atomically toggles a player's incoming payment preference.
     *
     * <p>This operation affects incoming voluntary payments only.
     * Players who disable incoming payments may still send payments.</p>
     *
     * @param playerId the player's unique identifier
     * @return a future containing the operation result and,
     * on success, the new acceptance preference
     */
    CompletableFuture<ToggleResult> togglePaymentsAsync(UUID playerId);

    /**
     * Changes a player's preferred payment account.
     *
     * <p>The selected account must be enabled by the server
     * and permitted by the current payment policy.</p>
     *
     * <p>Changing this preference does not transfer funds or modify
     * existing account balances.</p>
     *
     * @param playerId the account owner's UUID
     * @param type     the desired payment account
     * @return a future containing the operation result
     */
    CompletableFuture<EconomyResult> setPaymentAccountAsync(UUID playerId, AccountType type);

    /**
     * Adds or removes a player from an account owner's payment ignore list.
     *
     * <p>When ignore enforcement is enabled, voluntary payments
     * between the affected players are blocked in both directions.</p>
     *
     * <p>Ignore preferences may be modified even when enforcement
     * is disabled. Ordinary economy transfers are not affected.</p>
     *
     * @param playerId the ignore list owner's unique identifier
     * @param targetId the affected player's unique identifier
     * @param ignored  true to ignore the player, false to remove the restriction
     * @return a future containing the operation result
     */
    CompletableFuture<EconomyResult> setIgnoredAsync(UUID playerId, UUID targetId, boolean ignored);
}