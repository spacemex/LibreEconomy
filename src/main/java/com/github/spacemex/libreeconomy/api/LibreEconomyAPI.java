package com.github.spacemex.libreeconomy.api;

import com.github.spacemex.libreeconomy.model.EconomyTransaction;
import com.github.spacemex.libreeconomy.model.PlayerAccount;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Native economy API for LibreEconomy.
 *
 * <p>Provides access to player accounts, monetary operations,
 * personal banking, and transaction history without requiring Vault.</p>
 *
 * <h2>Monetary units</h2>
 * <p>All monetary amounts are represented as {@code long} values in
 * minor currency units. For example, {@code 100} represents 1.00
 * units of currency.</p>
 *
 * <h2>Thread safety</h2>
 * <p>Synchronous database operations may block the calling thread.
 * Asynchronous operations are recommended when interacting with
 * the Minecraft server thread.</p>
 *
 * <p>Asynchronous completion callbacks are not guaranteed to execute
 * on the server thread. Callers must schedule Bukkit operations
 * on the appropriate thread.</p>
 *
 * <h2>Transactions</h2>
 * <p>Monetary changes, applicable fees, debt recovery, and associated
 * transaction records are committed atomically.</p>
 *
 * <p>Expected business-rule failures are represented by
 * {@link EconomyResult}. Database failures throw {@link SQLException}
 * or complete asynchronous operations exceptionally.</p>
 *
 * <p>This service is available through Bukkit's ServicesManager.</p>
 *
 * @see PaymentAPI
 * @see AccountType
 * @see TransactionContext
 */
public interface LibreEconomyAPI {

    /**
     * Determines whether an account type is enabled.
     *
     * <p>Wallet accounts are always enabled.</p>
     *
     * @param type the account type
     * @return true if the account type is enabled
     */
    boolean isAccountEnabled(AccountType type);

    /**
     * Determines whether a player has an existing economy account.
     *
     * @param playerId the player's unique identifier
     * @return true if an account exists
     * @throws SQLException if the database operation fails
     */
    boolean hasAccount(UUID playerId) throws SQLException;

    /**
     * Creates a new economy account using the configured starting balance.
     *
     * <p>Existing accounts and their balances remain unchanged.</p>
     *
     * @param playerId the player's unique identifier
     * @return true if a new account was created
     * @throws SQLException if the database operation fails
     */
    boolean createAccount(UUID playerId) throws SQLException;

    /**
     * Retrieves an existing player account.
     *
     * <p>This operation does not create missing accounts.</p>
     *
     * @param playerId the player's unique identifier
     * @return an immutable account snapshot, or an empty optional
     * @throws SQLException if the database operation fails
     */
    Optional<PlayerAccount> findAccount(UUID playerId) throws SQLException;

    /**
     * Asynchronously retrieves an existing player account.
     *
     * @param playerId the player's unique identifier
     * @return a future containing the account snapshot, if present
     * @see #findAccount(UUID)
     */
    CompletableFuture<Optional<PlayerAccount>> findAccountAsync(UUID playerId);

    /**
     * Retrieves an existing account or creates one if necessary.
     *
     * <p>New accounts receive the configured starting balance.
     * Existing accounts are not reset.</p>
     *
     * @param playerId the player's unique identifier
     * @return the resulting player account snapshot
     * @throws SQLException if the database operation fails
     */
    PlayerAccount getOrCreateAccount(UUID playerId) throws SQLException;

    /**
     * Asynchronously retrieves or creates a player account.
     *
     * @param playerId the player's unique identifier
     * @return a future containing the resulting account snapshot
     * @see #getOrCreateAccount(UUID)
     */
    CompletableFuture<PlayerAccount> getOrCreateAccountAsync(UUID playerId);

    /**
     * Returns the configured starting wallet balance.
     *
     * @return the starting balance in minor currency units
     */
    long getStartingBalance();

    /**
     * Retrieves the stored balance of a specific account.
     *
     * <p>Returns zero when the player has no economy account.
     * Checking balances may be negative when debt is outstanding.</p>
     *
     * <p>Stored balances remain readable even when the corresponding
     * account type is disabled.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the account type
     * @return the balance in minor currency units
     * @throws SQLException if the database operation fails
     */
    long getBalance(UUID playerId, AccountType type) throws SQLException;

    /**
     * Asynchronously retrieves the stored account balance.
     *
     * @param playerId the player's unique identifier
     * @param type     the account type
     * @return a future containing the balance in minor currency units
     * @see #getBalance(UUID, AccountType)
     */
    CompletableFuture<Long> getBalanceAsync(UUID playerId, AccountType type);

    /**
     * Checks whether an account contains at least the requested amount.
     *
     * <p>Overdraft borrowing capacity is not included. Returns false
     * for missing accounts, disabled account types, or negative amounts.</p>
     *
     * <p>This is a balance check, not a reservation of funds. A later
     * withdrawal or transfer may fail if the balance changes.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the account type
     * @param amount   the non-negative amount in minor currency units
     * @return true if sufficient stored funds are available
     * @throws SQLException if the database operation fails
     */
    boolean has(UUID playerId, AccountType type, long amount) throws SQLException;

    /**
     * Deposits funds into an existing account.
     *
     * <p>Wallet deposits may trigger automatic checking debt recovery
     * when enabled. Consequently, the final wallet balance may increase
     * by less than the deposited amount.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the destination account type
     * @param amount   the positive amount in minor currency units
     * @param context  transaction audit metadata
     * @return the transaction result
     * @throws SQLException if the database operation fails
     */
    EconomyResult deposit(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException;

    /**
     * Withdraws funds from an existing account.
     *
     * <p>Checking withdrawals may incur overdraft debt and fees
     * according to the configured checking policy.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the source account type
     * @param amount   the positive amount in minor currency units
     * @param context  transaction audit metadata
     * @return the transaction result
     * @throws SQLException if the database operation fails
     */
    EconomyResult withdraw(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException;

    /**
     * Sets an existing account to an exact non-negative balance.
     *
     * <p>This operation does not trigger automatic wallet debt recovery.
     * Unlike deposits and withdrawals, a zero amount is permitted.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the account type
     * @param amount   the new balance in minor currency units
     * @param context  transaction audit metadata
     * @return the transaction result
     * @throws SQLException if the database operation fails
     */
    EconomyResult setBalance(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException;

    /**
     * Atomically transfers funds between two existing accounts.
     *
     * <p>The source and destination may belong to the same player,
     * provided they represent different account types.</p>
     *
     * <p>Checking debits may incur overdraft fees. Transfers into
     * wallets may trigger automatic debt recovery, except when
     * transferring from a player's own checking account.</p>
     *
     * <p>This operation does not enforce voluntary payment preferences.
     * Use {@link PaymentAPI#payAsync(UUID, UUID, long)} for restricted
     * player-to-player payments.</p>
     *
     * @param senderId    the source account owner's unique identifier
     * @param source      the source account type
     * @param receiverId  the destination account owner's unique identifier
     * @param destination the destination account type
     * @param amount      the positive amount in minor currency units
     * @param context     transaction audit metadata
     * @return the transaction result
     * @throws SQLException if the database operation fails
     */
    EconomyResult transfer(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context) throws SQLException;

    /**
     * Asynchronously deposits funds into an existing account.
     *
     * @param playerId the player's unique identifier
     * @param type     the destination account type
     * @param amount   the positive amount in minor currency units
     * @param context  transaction audit metadata
     * @return a future containing the transaction result
     * @see #deposit(UUID, AccountType, long, TransactionContext)
     */
    CompletableFuture<EconomyResult> depositAsync(UUID playerId, AccountType type, long amount, TransactionContext context);

    /**
     * Asynchronously withdraws funds from an existing account.
     *
     * @param playerId the player's unique identifier
     * @param type     the source account type
     * @param amount   the positive amount in minor currency units
     * @param context  transaction audit metadata
     * @return a future containing the transaction result
     * @see #withdraw(UUID, AccountType, long, TransactionContext)
     */
    CompletableFuture<EconomyResult> withdrawAsync(UUID playerId, AccountType type, long amount, TransactionContext context);

    /**
     * Asynchronously sets an existing account balance.
     *
     * @param playerId the player's unique identifier
     * @param type     the account type
     * @param amount   the new non-negative balance in minor currency units
     * @param context  transaction audit metadata
     * @return a future containing the transaction result
     * @see #setBalance(UUID, AccountType, long, TransactionContext)
     */
    CompletableFuture<EconomyResult> setBalanceAsync(UUID playerId, AccountType type, long amount, TransactionContext context);

    /**
     * Asynchronously transfers funds between two existing accounts.
     *
     * @param senderId    the source account owner's unique identifier
     * @param source      the source account type
     * @param receiverId  the destination account owner's unique identifier
     * @param destination the destination account type
     * @param amount      the positive amount in minor currency units
     * @param context     transaction audit metadata
     * @return a future containing the transaction result
     * @see #transfer(UUID, AccountType, UUID, AccountType, long, TransactionContext)
     */
    CompletableFuture<EconomyResult> transferAsync(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context);

    /**
     * Retrieves recent transaction records involving a player.
     *
     * <p>Results are ordered by recorded creation time, newest first,
     * across all account types. Records may contain information about
     * other participants in a transaction.</p>
     *
     * @param playerId the player's unique identifier
     * @param limit    the maximum number of records, between 1 and 100
     * @return an immutable list of transaction records
     * @throws IllegalArgumentException if the limit is outside the valid range
     * @throws SQLException             if the database operation fails
     */
    List<EconomyTransaction> getTransactionHistory(UUID playerId, int limit) throws SQLException;

    /**
     * Asynchronously retrieves recent player transaction records.
     *
     * @param playerId the player's unique identifier
     * @param limit    the maximum number of records, between 1 and 100
     * @return a future containing an immutable list of transaction records
     * @see #getTransactionHistory(UUID, int)
     */
    CompletableFuture<List<EconomyTransaction>> getTransactionHistoryAsync(UUID playerId, int limit);

    /**
     * Retrieves recent transaction records for a specific player account.
     *
     * <p>Both incoming and outgoing transactions are included.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the account type, or null for all account types
     * @param limit    the maximum number of records, between 1 and 100
     * @return an immutable list of records ordered newest first
     * @throws IllegalArgumentException if the limit is outside the valid range
     * @throws SQLException             if the database operation fails
     */
    List<EconomyTransaction> getTransactionHistory(UUID playerId, AccountType type, int limit) throws SQLException;

    /**
     * Asynchronously retrieves recent transaction records for an account.
     *
     * @param playerId the player's unique identifier
     * @param type     the account type, or null for all account types
     * @param limit    the maximum number of records, between 1 and 100
     * @return a future containing an immutable list of transaction records
     * @see #getTransactionHistory(UUID, AccountType, int)
     */
    CompletableFuture<List<EconomyTransaction>> getTransactionHistoryAsync(UUID playerId, AccountType type, int limit);

    /**
     * Retrieves a player's wallet balance.
     *
     * @param playerId the player's unique identifier
     * @return the wallet balance in minor currency units
     * @throws SQLException if the database operation fails
     * @see #getBalance(UUID, AccountType)
     */
    default long getBalance(UUID playerId) throws SQLException {
        return getBalance(playerId, AccountType.WALLET);
    }

    /**
     * Asynchronously retrieves a player's wallet balance.
     *
     * @param playerId the player's unique identifier
     * @return a future containing the wallet balance
     * @see #getBalanceAsync(UUID, AccountType)
     */
    default CompletableFuture<Long> getBalanceAsync(UUID playerId) {
        return getBalanceAsync(playerId, AccountType.WALLET);
    }

    /**
     * Checks whether a player's wallet contains sufficient funds.
     *
     * @param playerId the player's unique identifier
     * @param amount   the non-negative amount in minor currency units
     * @return true if sufficient wallet funds are available
     * @throws SQLException if the database operation fails
     * @see #has(UUID, AccountType, long)
     */
    default boolean has(UUID playerId, long amount) throws SQLException {
        return has(playerId, AccountType.WALLET, amount);
    }

    /**
     * Deposits funds into a player's wallet using default audit metadata.
     *
     * @param playerId the player's unique identifier
     * @param amount   the positive amount in minor currency units
     * @return the transaction result
     * @throws SQLException if the database operation fails
     * @see #deposit(UUID, AccountType, long, TransactionContext)
     */
    default EconomyResult deposit(UUID playerId, long amount) throws SQLException {
        return deposit(playerId, AccountType.WALLET, amount, TransactionContext.api());
    }

    /**
     * Withdraws funds from a player's wallet using default audit metadata.
     *
     * @param playerId the player's unique identifier
     * @param amount   the positive amount in minor currency units
     * @return the transaction result
     * @throws SQLException if the database operation fails
     * @see #withdraw(UUID, AccountType, long, TransactionContext)
     */
    default EconomyResult withdraw(UUID playerId, long amount) throws SQLException {
        return withdraw(playerId, AccountType.WALLET, amount, TransactionContext.api());
    }

    /**
     * Sets a player's wallet balance using default audit metadata.
     *
     * @param playerId the player's unique identifier
     * @param amount   the new non-negative balance in minor currency units
     * @return the transaction result
     * @throws SQLException if the database operation fails
     * @see #setBalance(UUID, AccountType, long, TransactionContext)
     */
    default EconomyResult setBalance(UUID playerId, long amount) throws SQLException {
        return setBalance(playerId, AccountType.WALLET, amount, TransactionContext.api());
    }

    /**
     * Transfers funds between two player wallets using default audit metadata.
     *
     * @param senderId   the sender's unique identifier
     * @param receiverId the recipient's unique identifier
     * @param amount     the positive amount in minor currency units
     * @return the transaction result
     * @throws SQLException if the database operation fails
     * @see #transfer(UUID, AccountType, UUID, AccountType, long, TransactionContext)
     */
    default EconomyResult transfer(UUID senderId, UUID receiverId, long amount) throws SQLException {
        return transfer(senderId, AccountType.WALLET, receiverId, AccountType.WALLET, amount, TransactionContext.api());
    }

    /**
     * Asynchronously deposits funds into a player's wallet.
     *
     * @param playerId the player's unique identifier
     * @param amount   the positive amount in minor currency units
     * @return a future containing the transaction result
     * @see #depositAsync(UUID, AccountType, long, TransactionContext)
     */
    default CompletableFuture<EconomyResult> depositAsync(UUID playerId, long amount) {
        return depositAsync(playerId, AccountType.WALLET, amount, TransactionContext.api());
    }

    /**
     * Asynchronously withdraws funds from a player's wallet.
     *
     * @param playerId the player's unique identifier
     * @param amount   the positive amount in minor currency units
     * @return a future containing the transaction result
     * @see #withdrawAsync(UUID, AccountType, long, TransactionContext)
     */
    default CompletableFuture<EconomyResult> withdrawAsync(UUID playerId, long amount) {
        return withdrawAsync(playerId, AccountType.WALLET, amount, TransactionContext.api());
    }

    /**
     * Asynchronously transfers funds between two player wallets.
     *
     * @param senderId   the sender's unique identifier
     * @param receiverId the recipient's unique identifier
     * @param amount     the positive amount in minor currency units
     * @return a future containing the transaction result
     * @see #transferAsync(UUID, AccountType, UUID, AccountType, long, TransactionContext)
     */
    default CompletableFuture<EconomyResult> transferAsync(UUID senderId, UUID receiverId, long amount) {
        return transferAsync(senderId, AccountType.WALLET, receiverId, AccountType.WALLET, amount, TransactionContext.api());
    }
}