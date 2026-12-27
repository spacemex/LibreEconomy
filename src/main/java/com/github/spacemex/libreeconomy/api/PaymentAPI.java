package com.github.spacemex.libreeconomy.api;

import com.github.spacemex.libreeconomy.model.PaymentPreferences;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface PaymentAPI {

    record ToggleResult(EconomyResult result, boolean acceptsPayments) {
        public boolean isSuccess() {
            return result.isSuccess();
        }
    }

    /**
     * Performs a voluntary player-to-player payment.
     * <p>
     * Must be called on the server thread.
     * Amount is expressed in minor units.
     * Database operations execute asynchronously.
     */
    CompletableFuture<EconomyResult> payAsync(UUID senderId, UUID receiverId, long amount);

    CompletableFuture<Optional<PaymentPreferences>> getPreferencesAsync(UUID playerId);

    CompletableFuture<ToggleResult> togglePaymentsAsync(UUID playerId);

    /**
     * Changes a player's preferred payment account.
     *
     * <p>The selected account must be enabled by the server
     * and permitted by the current payment policy.</p>
     *
     * @param playerId the account owner's UUID
     * @param type     the desired payment account
     * @return the result of persisting the preference
     */
    CompletableFuture<EconomyResult> setPaymentAccountAsync(UUID playerId, AccountType type);

    CompletableFuture<EconomyResult> setIgnoredAsync(UUID playerId, UUID targetId, boolean ignored);
}