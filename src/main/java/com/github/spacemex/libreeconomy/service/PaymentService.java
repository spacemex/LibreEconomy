package com.github.spacemex.libreeconomy.service;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import com.github.spacemex.libreeconomy.api.PaymentAPI;
import com.github.spacemex.libreeconomy.api.TransactionContext;
import com.github.spacemex.libreeconomy.config.policy.PaymentPolicy;
import com.github.spacemex.libreeconomy.model.PaymentPreferences;
import com.github.spacemex.libreeconomy.repository.PlayerRepository;
import org.bukkit.Server;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Default implementation of voluntary player payments and
 * payment preference management.
 *
 * <p>Performs preliminary payment validation before submitting
 * transactional operations to the player repository.</p>
 *
 * <p>Effective payment account selection, incoming payment preferences,
 * ignored-player restrictions, and monetary changes are evaluated
 * within the repository's managed transaction.</p>
 *
 * <p>Player payment submission requires the Minecraft server thread
 * because recipient availability may involve Bukkit player lookups.</p>
 *
 * <p>Ordinary economy API transfers do not pass through this service.</p>
 *
 * @see PaymentAPI
 * @see PaymentPolicy
 * @see PlayerRepository
 */
public final class PaymentService implements PaymentAPI {

    private final Server server;
    private final PlayerRepository repository;
    private final PaymentPolicy policy;

    /**
     * Constructs the player payment service.
     *
     * @param server     the Bukkit server used for player availability checks
     * @param repository the repository responsible for payment execution
     * @param policy     the immutable server payment policy
     * @throws NullPointerException if a required dependency is null
     */
    public PaymentService(Server server, PlayerRepository repository, PaymentPolicy policy) {
        this.server = Objects.requireNonNull(server);
        this.repository = Objects.requireNonNull(repository);
        this.policy = Objects.requireNonNull(policy);
    }

    /**
     * Returns the current immutable payment policy.
     *
     * <p>The policy represents the settings loaded during
     * plugin initialization.</p>
     *
     * @return the server-wide payment policy
     */
    public PaymentPolicy getPolicy() {
        return policy;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Invalid payment amounts and disabled payment functionality
     * are rejected before submitting database work.</p>
     *
     * <p>When offline payments are prohibited, recipient availability
     * is checked against the local server at submission time.</p>
     *
     * <p>Calls from outside the primary server thread return an
     * exceptionally completed future containing an
     * {@link IllegalStateException}.</p>
     */
    @Override
    public CompletableFuture<EconomyResult> payAsync(UUID senderId, UUID receiverId, long amount) {
        Objects.requireNonNull(senderId);
        Objects.requireNonNull(receiverId);

        if (!server.isPrimaryThread()) {
            return CompletableFuture.failedFuture(new IllegalStateException("Payments must originate on the server thread."));
        }

        if (!policy.enabled()) {
            return completed(EconomyResult.PAYMENTS_DISABLED);
        }

        if (senderId.equals(receiverId)) {
            return completed(EconomyResult.SAME_ACCOUNT);
        }

        if (amount <= 0L) {
            return completed(EconomyResult.INVALID_AMOUNT);
        }

        if (amount < policy.minimumPayment()) {
            return completed(EconomyResult.PAYMENT_BELOW_MINIMUM);
        }

        if (policy.maximumPayment() != -1L && amount > policy.maximumPayment()) {
            return completed(EconomyResult.PAYMENT_ABOVE_MAXIMUM);
        }

        if (!policy.allowOfflinePayments()) {
            var recipient = server.getPlayer(receiverId);

            if (recipient == null || !recipient.isOnline()) {
                return completed(EconomyResult.OFFLINE_PAYMENT_DISABLED);
            }
        }

        var context = new TransactionContext(TransactionContext.Origin.PLAYER, senderId.toString(), "Player payment");

        return repository.payAsync(senderId, receiverId, amount, policy, context);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<Optional<PaymentPreferences>> getPreferencesAsync(UUID playerId) {
        return repository.getPaymentPreferencesAsync(playerId, policy);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns {@link EconomyResult#PREFERENCE_DISABLED} without
     * modifying stored preferences when individual payment acceptance
     * settings are prohibited by server policy.</p>
     */
    @Override
    public CompletableFuture<ToggleResult> togglePaymentsAsync(UUID playerId) {
        if (!policy.allowPlayerToggle()) {
            return CompletableFuture.completedFuture(new ToggleResult(EconomyResult.PREFERENCE_DISABLED, true));
        }

        return repository.togglePaymentsAsync(playerId, policy.defaultAcceptPayments());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<EconomyResult> setPaymentAccountAsync(UUID playerId, AccountType type) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(type);

        return repository.setPaymentAccountAsync(playerId, type, policy);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<EconomyResult> setIgnoredAsync(UUID playerId, UUID targetId, boolean ignored) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(targetId);

        return repository.setIgnoredAsync(playerId, targetId, ignored);
    }

    private CompletableFuture<EconomyResult> completed(EconomyResult result) {
        return CompletableFuture.completedFuture(result);
    }
}