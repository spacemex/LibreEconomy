package com.github.spacemex.libreeconomy.service;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import com.github.spacemex.libreeconomy.api.LibreEconomyAPI;
import com.github.spacemex.libreeconomy.api.TransactionContext;
import com.github.spacemex.libreeconomy.model.EconomyTransaction;
import com.github.spacemex.libreeconomy.model.PlayerAccount;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Provides personal banking operations for player-owned accounts.
 *
 * <p>Banking operations transfer existing funds between a player's
 * wallet, checking, and savings accounts rather than creating or
 * destroying currency directly.</p>
 *
 * <p>Monetary operations delegate to the native economy API and
 * inherit its account restrictions, transaction guarantees,
 * overdraft rules, and automatic debt recovery behavior.</p>
 *
 * <p>All monetary amounts are expressed in minor currency units.
 * Database operations execute asynchronously.</p>
 *
 * @see LibreEconomyAPI
 */
public final class BankingService {

    private final LibreEconomyAPI economy;

    /**
     * Constructs the personal banking service.
     *
     * @param economy the underlying native economy API
     */
    public BankingService(LibreEconomyAPI economy) {
        this.economy = Objects.requireNonNull(economy);
    }

    /**
     * Determines whether an account type is enabled.
     *
     * @param type the account type
     * @return true if the account type is enabled
     */
    public boolean isAccountEnabled(AccountType type) {
        return economy.isAccountEnabled(type);
    }

    /**
     * Asynchronously retrieves a player's existing account.
     *
     * <p>This operation does not create missing accounts.</p>
     *
     * @param playerId the player's unique identifier
     * @return a future containing the account snapshot,
     * or an empty optional if no account exists
     */
    public CompletableFuture<Optional<PlayerAccount>> getAccountAsync(UUID playerId) {
        return economy.findAccountAsync(playerId);
    }

    /**
     * Transfers funds from a player's wallet into a banking account.
     *
     * @param playerId    the account owner's unique identifier
     * @param destination the destination account type
     * @param amount      the positive amount in minor currency units
     * @return a future containing the transaction result
     */
    public CompletableFuture<EconomyResult> depositAsync(UUID playerId, AccountType destination, long amount) {
        return transferAsync(playerId, AccountType.WALLET, destination, amount);
    }

    /**
     * Transfers funds from a banking account into a player's wallet.
     *
     * <p>Checking withdrawals may incur overdraft debt and fees
     * according to the configured checking policy.</p>
     *
     * @param playerId the account owner's unique identifier
     * @param source   the source account type
     * @param amount   the positive amount in minor currency units
     * @return a future containing the transaction result
     */
    public CompletableFuture<EconomyResult> withdrawAsync(UUID playerId, AccountType source, long amount) {
        return transferAsync(playerId, source, AccountType.WALLET, amount);
    }

    /**
     * Transfers funds between two accounts belonging to the same player.
     *
     * <p>The source and destination must represent different enabled
     * account types.</p>
     *
     * <p>Transactions are recorded with player-origin audit metadata
     * identifying the account owner as the initiator.</p>
     *
     * @param playerId    the account owner's unique identifier
     * @param source      the source account type
     * @param destination the destination account type
     * @param amount      the positive amount in minor currency units
     * @return a future containing the transaction result
     */
    public CompletableFuture<EconomyResult> transferAsync(UUID playerId, AccountType source, AccountType destination, long amount) {
        var context = new TransactionContext(TransactionContext.Origin.PLAYER, playerId.toString(), "Personal banking transfer");

        return economy.transferAsync(playerId, source, playerId, destination, amount, context);
    }

    /**
     * Retrieves a player's recent transaction history.
     *
     * @param playerId the player's unique identifier
     * @param type     the account type, or null for all account types
     * @param limit    maximum number of records, between 1 and 100
     * @return a future containing an immutable list of transaction records
     */
    public CompletableFuture<List<EconomyTransaction>> getHistoryAsync(UUID playerId, AccountType type, int limit) {
        if (type == null) {
            return economy.getTransactionHistoryAsync(playerId, limit);
        }

        return economy.getTransactionHistoryAsync(playerId, type, limit);
    }
}