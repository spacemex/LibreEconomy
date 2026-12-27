package com.github.spacemex.libreeconomy.service;

import com.github.spacemex.libreeconomy.api.*;
import com.github.spacemex.libreeconomy.model.EconomyTransaction;
import com.github.spacemex.libreeconomy.model.PlayerAccount;
import com.github.spacemex.libreeconomy.repository.PlayerRepository;
import com.github.spacemex.libreeconomy.repository.TransactionRepository;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Default implementation of LibreEconomy's native economy API.
 *
 * <p>Coordinates account retrieval, initialization, monetary
 * operations, account availability, and transaction history.</p>
 *
 * <p>Monetary operations validate account availability before
 * delegating transactional execution to the player repository.</p>
 *
 * <p>Account reads remain available for disabled account types,
 * allowing existing balances to be inspected without permitting
 * ordinary monetary operations against those accounts.</p>
 *
 * <p>Voluntary player payment restrictions are handled separately
 * by {@link PaymentService}.</p>
 *
 * @see LibreEconomyAPI
 * @see PlayerRepository
 * @see TransactionRepository
 */
public final class EconomyService implements LibreEconomyAPI {
    private final PlayerRepository repository;

    private final long startingBalance;

    private final boolean checkingEnabled;
    private final boolean savingsEnabled;

    private final TransactionRepository transactions;

    /**
     * Constructs the native economy service.
     *
     * @param repository      the player account repository
     * @param transactions    the transaction ledger repository
     * @param startingBalance initial wallet balance in minor currency units
     * @param checkingEnabled whether checking accounts are enabled
     * @param savingsEnabled  whether savings accounts are enabled
     * @throws IllegalArgumentException if the starting balance is negative
     * @throws NullPointerException if a required repository is null
     */
    public EconomyService(PlayerRepository repository, TransactionRepository transactions, long startingBalance, boolean checkingEnabled, boolean savingsEnabled) {
        this.repository = Objects.requireNonNull(repository);
        this.transactions = Objects.requireNonNull(transactions);

        if (startingBalance < 0) {
            throw new IllegalArgumentException("Starting balance cannot be negative.");
        }

        this.startingBalance = startingBalance;
        this.checkingEnabled = checkingEnabled;
        this.savingsEnabled = savingsEnabled;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean hasAccount(UUID playerId) throws SQLException {
        return repository.find(playerId).isPresent();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<PlayerAccount> findAccount(UUID playerId) throws SQLException {
        return repository.find(playerId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<Optional<PlayerAccount>> findAccountAsync(UUID playerId) {
        return repository.findAsync(playerId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PlayerAccount getOrCreateAccount(UUID playerId) throws SQLException {
        return repository.getOrCreate(playerId, startingBalance);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<PlayerAccount> getOrCreateAccountAsync(UUID playerId) {
        return repository.getOrCreateAsync(playerId, startingBalance);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long getBalance(UUID playerId, AccountType type) throws SQLException {
        return findAccount(playerId).map(account -> account.getBalance(type)).orElse(0L);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<Long> getBalanceAsync(UUID playerId, AccountType type) {
        return findAccountAsync(playerId).thenApply(account -> account.map(a -> a.getBalance(type)).orElse(0L));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean has(UUID playerId, AccountType type, long amount) throws SQLException {
        if (amount < 0 || !isAccountEnabled(type)) {
            return false;
        }

        return findAccount(playerId).map(account -> account.getBalance(type) >= amount).orElse(false);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isAccountEnabled(AccountType type) {
        return switch (type) {
            case WALLET -> true;
            case CHECKING -> checkingEnabled;
            case SAVINGS -> savingsEnabled;
        };
    }

    public EconomyResult transfer(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount) throws SQLException {
        if (!isAccountEnabled(source) || !isAccountEnabled(destination)) {
            return EconomyResult.ACCOUNT_DISABLED;
        }

        return repository.transfer(senderId, source, receiverId, destination, amount);
    }

    public CompletableFuture<EconomyResult> transferAsync(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount) {
        if (!isAccountEnabled(source) || !isAccountEnabled(destination)) {
            return CompletableFuture.completedFuture(EconomyResult.ACCOUNT_DISABLED);
        }

        return repository.transferAsync(senderId, source, receiverId, destination, amount);
    }

    public EconomyResult setBalance(UUID playerId, AccountType type, long amount) throws SQLException {
        return mutate(playerId, type, amount, PlayerRepository.Mutation.SET);
    }

    public CompletableFuture<EconomyResult> setBalanceAsync(UUID playerId, AccountType type, long amount) {
        return mutateAsync(playerId, type, amount, PlayerRepository.Mutation.SET);
    }

    public EconomyResult withdraw(UUID playerId, AccountType type, long amount) throws SQLException {
        return mutate(playerId, type, amount, PlayerRepository.Mutation.WITHDRAW);
    }

    public CompletableFuture<EconomyResult> withdrawAsync(UUID playerId, AccountType type, long amount) {
        return mutateAsync(playerId, type, amount, PlayerRepository.Mutation.WITHDRAW);
    }

    /**
     * Deposits funds using default API audit metadata.
     *
     * @param playerId the player's unique identifier
     * @param type     the destination account type
     * @param amount   the positive amount in minor currency units
     * @return the transaction result
     * @throws SQLException if the database operation fails
     * @see #deposit(UUID, AccountType, long, TransactionContext)
     */
    public EconomyResult deposit(UUID playerId, AccountType type, long amount) throws SQLException {
        return mutate(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT);
    }

    public CompletableFuture<EconomyResult> depositAsync(UUID playerId, AccountType type, long amount) {
        return mutateAsync(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long getStartingBalance() {
        return startingBalance;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long getBalance(UUID playerId) throws SQLException {
        return getBalance(playerId, AccountType.WALLET);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean has(UUID playerId, long amount) throws SQLException {
        return has(playerId, AccountType.WALLET, amount);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public EconomyResult deposit(UUID playerId, long amount) throws SQLException {
        return deposit(playerId, AccountType.WALLET, amount);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public EconomyResult withdraw(UUID playerId, long amount) throws SQLException {
        return withdraw(playerId, AccountType.WALLET, amount);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public EconomyResult setBalance(UUID playerId, long amount) throws SQLException {
        return setBalance(playerId, AccountType.WALLET, amount);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public EconomyResult transfer(UUID senderId, UUID receiverId, long amount) throws SQLException {
        return transfer(senderId, AccountType.WALLET, receiverId, AccountType.WALLET, amount);
    }

    /**
     * Executes a monetary mutation using default API audit metadata.
     *
     * @see #mutate(UUID, AccountType, long, PlayerRepository.Mutation, TransactionContext)
     */
    private EconomyResult mutate(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation) throws SQLException {
        if (!isAccountEnabled(type)) {
            return EconomyResult.ACCOUNT_DISABLED;
        }

        return repository.changeBalance(playerId, type, amount, mutation);
    }

    /**
     * Submits a monetary mutation using default API audit metadata.
     *
     * @see #mutateAsync(UUID, AccountType, long, PlayerRepository.Mutation, TransactionContext)
     */
    private CompletableFuture<EconomyResult> mutateAsync(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation) {
        if (!isAccountEnabled(type)) {
            return CompletableFuture.completedFuture(EconomyResult.ACCOUNT_DISABLED);
        }

        return repository.changeBalanceAsync(playerId, type, amount, mutation);
    }

    /**
     * Executes a detailed mutation using default API audit metadata.
     *
     * @see #mutateDetailed(UUID, AccountType, long, PlayerRepository.Mutation, TransactionContext)
     */
    private BalanceResult mutateDetailed(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation) throws SQLException {
        if (!isAccountEnabled(type)) {
            return new BalanceResult(EconomyResult.ACCOUNT_DISABLED, getBalance(playerId, type));
        }

        return repository.changeBalanceDetailed(playerId, type, amount, mutation);
    }

    /**
     * Deposits funds using default API audit metadata and returns
     * the associated account balance.
     *
     * @param playerId the player's unique identifier
     * @param type     the destination account type
     * @param amount   the positive amount in minor currency units
     * @return the deposit result and associated balance
     * @throws SQLException if the database operation fails
     * @see #depositDetailed(UUID, AccountType, long, TransactionContext)
     */
    public BalanceResult depositDetailed(UUID playerId, AccountType type, long amount) throws SQLException {
        return mutateDetailed(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT);
    }

    /**
     * Withdraws funds using default API audit metadata and returns
     * the associated account balance.
     *
     * @param playerId the player's unique identifier
     * @param type     the source account type
     * @param amount   the positive amount in minor currency units
     * @return the withdrawal result and associated balance
     * @throws SQLException if the database operation fails
     * @see #withdrawDetailed(UUID, AccountType, long, TransactionContext)
     */
    public BalanceResult withdrawDetailed(UUID playerId, AccountType type, long amount) throws SQLException {
        return mutateDetailed(playerId, type, amount, PlayerRepository.Mutation.WITHDRAW);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean createAccount(UUID playerId) throws SQLException {
        return repository.createAccount(playerId, startingBalance);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<EconomyTransaction> getTransactionHistory(UUID playerId, int limit) throws SQLException {
        return transactions.findByPlayer(playerId, limit);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<List<EconomyTransaction>> getTransactionHistoryAsync(UUID playerId, int limit) {
        return transactions.findByPlayerAsync(playerId, limit);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public EconomyResult deposit(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException {
        return mutate(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT, context);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public EconomyResult withdraw(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException {
        return mutate(playerId, type, amount, PlayerRepository.Mutation.WITHDRAW, context);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public EconomyResult setBalance(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException {
        return mutate(playerId, type, amount, PlayerRepository.Mutation.SET, context);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<EconomyResult> depositAsync(UUID playerId, AccountType type, long amount, TransactionContext context) {
        return mutateAsync(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT, context);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<EconomyResult> withdrawAsync(UUID playerId, AccountType type, long amount, TransactionContext context) {
        return mutateAsync(playerId, type, amount, PlayerRepository.Mutation.WITHDRAW, context);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<EconomyResult> setBalanceAsync(UUID playerId, AccountType type, long amount, TransactionContext context) {
        return mutateAsync(playerId, type, amount, PlayerRepository.Mutation.SET, context);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public EconomyResult transfer(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context) throws SQLException {
        if (!isAccountEnabled(source) || !isAccountEnabled(destination)) {
            return EconomyResult.ACCOUNT_DISABLED;
        }

        return repository.transfer(senderId, source, receiverId, destination, amount, context);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<EconomyResult> transferAsync(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context) {
        if (!isAccountEnabled(source) || !isAccountEnabled(destination)) {
            return CompletableFuture.completedFuture(EconomyResult.ACCOUNT_DISABLED);
        }

        return repository.transferAsync(senderId, source, receiverId, destination, amount, context);
    }

    /**
     * Executes a monetary mutation and returns its associated balance.
     *
     * <p>Unlike ordinary mutations, detailed mutations retain the
     * balance reported by the repository after applicable fees
     * and automatic debt recovery.</p>
     *
     * <p>For disabled account types, the stored balance is retrieved
     * without performing a monetary mutation.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the affected account type
     * @param amount   the monetary amount in minor currency units
     * @param mutation the requested balance operation
     * @param context  transaction audit metadata
     * @return the operation result and associated account balance
     * @throws SQLException if the database operation fails
     */
    private BalanceResult mutateDetailed(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation, TransactionContext context) throws SQLException {
        if (!isAccountEnabled(type)) {
            return new BalanceResult(EconomyResult.ACCOUNT_DISABLED, getBalance(playerId, type));
        }

        return repository.changeBalanceDetailed(playerId, type, amount, mutation, context);
    }

    /**
     * Deposits funds and returns the resulting account balance.
     *
     * <p>Wallet deposits may trigger automatic checking debt recovery.
     * The reported balance includes any applicable recovery.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the destination account type
     * @param amount   the positive amount in minor currency units
     * @param context  transaction audit metadata
     * @return the deposit result and associated balance
     * @throws SQLException if the database operation fails
     */
    public BalanceResult depositDetailed(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException {
        return mutateDetailed(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT, context);
    }

    /**
     * Withdraws funds and returns the resulting account balance.
     *
     * <p>Checking withdrawals may incur overdraft debt and fees.
     * Applicable fees are reflected in the reported balance.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the source account type
     * @param amount   the positive amount in minor currency units
     * @param context  transaction audit metadata
     * @return the withdrawal result and associated balance
     * @throws SQLException if the database operation fails
     */
    public BalanceResult withdrawDetailed(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException {
        return mutateDetailed(playerId, type, amount, PlayerRepository.Mutation.WITHDRAW, context);
    }

    /**
     * Validates account availability before executing a monetary mutation.
     *
     * <p>The repository performs amount validation, balance calculations,
     * account locking, and transaction recording.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the affected account type
     * @param amount   the monetary amount in minor currency units
     * @param mutation the requested balance operation
     * @param context  transaction audit metadata
     * @return the monetary operation result
     * @throws SQLException if the database operation fails
     */
    private EconomyResult mutate(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation, TransactionContext context) throws SQLException {
        if (!isAccountEnabled(type)) {
            return EconomyResult.ACCOUNT_DISABLED;
        }

        return repository.changeBalance(playerId, type, amount, mutation, context);
    }

    /**
     * Validates account availability before submitting an asynchronous
     * monetary mutation.
     *
     * <p>Disabled account types produce an immediate unsuccessful result
     * without submitting a database operation.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the affected account type
     * @param amount   the monetary amount in minor currency units
     * @param mutation the requested balance operation
     * @param context  transaction audit metadata
     * @return a future containing the monetary operation result
     */
    private CompletableFuture<EconomyResult> mutateAsync(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation, TransactionContext context) {
        if (!isAccountEnabled(type)) {
            return CompletableFuture.completedFuture(EconomyResult.ACCOUNT_DISABLED);
        }

        return repository.changeBalanceAsync(playerId, type, amount, mutation, context);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<EconomyTransaction> getTransactionHistory(UUID playerId, AccountType type, int limit) throws SQLException {
        return transactions.findByPlayer(playerId, type, limit);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletableFuture<List<EconomyTransaction>> getTransactionHistoryAsync(UUID playerId, AccountType type, int limit) {
        return transactions.findByPlayerAsync(playerId, type, limit);
    }

    /**
     * Removes a specified amount of outstanding checking debt.
     *
     * <p>Debt forgiveness increases the checking balance toward zero
     * without withdrawing funds from another account.</p>
     *
     * <p>The requested amount must not exceed outstanding debt.
     * This administrative operation remains available when checking
     * accounts are disabled.</p>
     *
     * @param playerId the player's unique identifier
     * @param amount   the positive debt amount in minor currency units
     * @param context  transaction audit metadata
     * @return a future containing the debt forgiveness result
     */
    public CompletableFuture<EconomyResult> forgiveDebtAsync(UUID playerId, long amount, TransactionContext context) {
        return repository.forgiveDebtAsync(playerId, amount, context);
    }
}