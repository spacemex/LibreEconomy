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

public final class EconomyService implements LibreEconomyAPI {
    private final PlayerRepository repository;
    private final long startingBalance;
    private final boolean checkingEnabled;
    private final boolean savingsEnabled;

    private final TransactionRepository transactions;

    public EconomyService(PlayerRepository repository, TransactionRepository transactions, long startingBalance,
                          boolean checkingEnabled, boolean savingsEnabled) {
        this.repository = Objects.requireNonNull(repository);
        this.transactions = Objects.requireNonNull(transactions);

        if (startingBalance < 0) {
            throw new IllegalArgumentException("Starting balance cannot be negative.");
        }

        this.startingBalance = startingBalance;
        this.checkingEnabled = checkingEnabled;
        this.savingsEnabled = savingsEnabled;
    }

    public boolean hasAccount(UUID playerId) throws SQLException {
        return repository.find(playerId).isPresent();
    }

    public Optional<PlayerAccount> findAccount(UUID playerId) throws SQLException {
        return repository.find(playerId);
    }

    public CompletableFuture<Optional<PlayerAccount>> findAccountAsync(UUID playerId) {
        return repository.findAsync(playerId);
    }

    public PlayerAccount getOrCreateAccount(UUID playerId) throws SQLException {
        return repository.getOrCreate(playerId, startingBalance);
    }

    public CompletableFuture<PlayerAccount> getOrCreateAccountAsync(UUID playerId) {
        return repository.getOrCreateAsync(playerId, startingBalance);
    }

    public long getBalance(UUID playerId, AccountType type) throws SQLException {
        return findAccount(playerId).map(account -> account.getBalance(type)).orElse(0L);
    }

    public CompletableFuture<Long> getBalanceAsync(UUID playerId, AccountType type) {
        return findAccountAsync(playerId).thenApply(account -> account.map(a -> a.getBalance(type)).orElse(0L));
    }

    public boolean has(UUID playerId, AccountType type, long amount) throws SQLException {
        if (amount < 0 || !isAccountEnabled(type)) {
            return false;
        }

        return findAccount(playerId).map(account -> account.getBalance(type) >= amount).orElse(false);
    }

    public boolean isAccountEnabled(AccountType type) {
        return switch (type) {
            case WALLET -> true;
            case CHECKING -> checkingEnabled;
            case SAVINGS -> savingsEnabled;
        };
    }

    public EconomyResult transfer(UUID senderId, AccountType source, UUID receiverId, AccountType destination,
                                  long amount) throws SQLException {
        if (!isAccountEnabled(source) || !isAccountEnabled(destination)) {
            return EconomyResult.ACCOUNT_DISABLED;
        }

        return repository.transfer(senderId, source, receiverId, destination, amount);
    }

    public CompletableFuture<EconomyResult> transferAsync(UUID senderId, AccountType source, UUID receiverId,
                                                          AccountType destination, long amount) {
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

    public EconomyResult deposit(UUID playerId, AccountType type, long amount) throws SQLException {
        return mutate(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT);
    }

    public CompletableFuture<EconomyResult> depositAsync(UUID playerId, AccountType type, long amount) {
        return mutateAsync(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT);
    }

    public long getStartingBalance() {
        return startingBalance;
    }

    public long getBalance(UUID playerId) throws SQLException {
        return getBalance(playerId, AccountType.WALLET);
    }

    public boolean has(UUID playerId, long amount) throws SQLException {
        return has(playerId, AccountType.WALLET, amount);
    }

    public EconomyResult deposit(UUID playerId, long amount) throws SQLException {
        return deposit(playerId, AccountType.WALLET, amount);
    }

    public EconomyResult withdraw(UUID playerId, long amount) throws SQLException {
        return withdraw(playerId, AccountType.WALLET, amount);
    }

    public EconomyResult setBalance(UUID playerId, long amount) throws SQLException {
        return setBalance(playerId, AccountType.WALLET, amount);
    }

    public EconomyResult transfer(UUID senderId, UUID receiverId, long amount) throws SQLException {
        return transfer(senderId, AccountType.WALLET, receiverId, AccountType.WALLET, amount);
    }

    private EconomyResult mutate(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation) throws SQLException {
        if (!isAccountEnabled(type)) {
            return EconomyResult.ACCOUNT_DISABLED;
        }

        return repository.changeBalance(playerId, type, amount, mutation);
    }

    private CompletableFuture<EconomyResult> mutateAsync(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation) {
        if (!isAccountEnabled(type)) {
            return CompletableFuture.completedFuture(EconomyResult.ACCOUNT_DISABLED);
        }

        return repository.changeBalanceAsync(playerId, type, amount, mutation);
    }

    private BalanceResult mutateDetailed(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation) throws SQLException {
        if (!isAccountEnabled(type)) {
            return new BalanceResult(EconomyResult.ACCOUNT_DISABLED, getBalance(playerId, type));
        }

        return repository.changeBalanceDetailed(playerId, type, amount, mutation);
    }

    public BalanceResult depositDetailed(UUID playerId, AccountType type, long amount) throws SQLException {
        return mutateDetailed(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT);
    }

    public BalanceResult withdrawDetailed(UUID playerId, AccountType type, long amount) throws SQLException {
        return mutateDetailed(playerId, type, amount, PlayerRepository.Mutation.WITHDRAW);
    }

    public boolean createAccount(UUID playerId) throws SQLException {
        return repository.createAccount(playerId, startingBalance);
    }

    public List<EconomyTransaction> getTransactionHistory(UUID playerId, int limit) throws SQLException {
        return transactions.findByPlayer(playerId, limit);
    }

    public CompletableFuture<List<EconomyTransaction>> getTransactionHistoryAsync(UUID playerId, int limit) {
        return transactions.findByPlayerAsync(playerId, limit);
    }

    public EconomyResult deposit(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException {
        return mutate(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT, context);
    }

    public EconomyResult withdraw(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException {
        return mutate(playerId, type, amount, PlayerRepository.Mutation.WITHDRAW, context);
    }

    public EconomyResult setBalance(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException {
        return mutate(playerId, type, amount, PlayerRepository.Mutation.SET, context);
    }

    public CompletableFuture<EconomyResult> depositAsync(UUID playerId, AccountType type, long amount, TransactionContext context) {
        return mutateAsync(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT, context);
    }

    public CompletableFuture<EconomyResult> withdrawAsync(UUID playerId, AccountType type, long amount, TransactionContext context) {
        return mutateAsync(playerId, type, amount, PlayerRepository.Mutation.WITHDRAW, context);
    }

    public CompletableFuture<EconomyResult> setBalanceAsync(UUID playerId, AccountType type, long amount, TransactionContext context) {
        return mutateAsync(playerId, type, amount, PlayerRepository.Mutation.SET, context);
    }

    public EconomyResult transfer(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context) throws SQLException {
        if (!isAccountEnabled(source) || !isAccountEnabled(destination)) {
            return EconomyResult.ACCOUNT_DISABLED;
        }

        return repository.transfer(senderId, source, receiverId, destination, amount, context);
    }

    public CompletableFuture<EconomyResult> transferAsync(UUID senderId, AccountType source, UUID receiverId, AccountType destination,
                                                          long amount, TransactionContext context) {
        if (!isAccountEnabled(source) || !isAccountEnabled(destination)) {
            return CompletableFuture.completedFuture(EconomyResult.ACCOUNT_DISABLED);
        }

        return repository.transferAsync(senderId, source, receiverId, destination, amount, context);
    }

    private BalanceResult mutateDetailed(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation, TransactionContext context) throws SQLException {
        if (!isAccountEnabled(type)) {
            return new BalanceResult(EconomyResult.ACCOUNT_DISABLED, getBalance(playerId, type));
        }

        return repository.changeBalanceDetailed(playerId, type, amount, mutation, context);
    }

    public BalanceResult depositDetailed(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException {
        return mutateDetailed(playerId, type, amount, PlayerRepository.Mutation.DEPOSIT, context);
    }

    public BalanceResult withdrawDetailed(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException {
        return mutateDetailed(playerId, type, amount, PlayerRepository.Mutation.WITHDRAW, context);
    }

    private EconomyResult mutate(UUID playerId, AccountType type, long amount, PlayerRepository.Mutation mutation,
                                 TransactionContext context) throws SQLException {
        if (!isAccountEnabled(type)) {
            return EconomyResult.ACCOUNT_DISABLED;
        }

        return repository.changeBalance(playerId, type, amount, mutation, context);
    }

    private CompletableFuture<EconomyResult> mutateAsync(UUID playerId, AccountType type, long amount,
                                                         PlayerRepository.Mutation mutation, TransactionContext context) {
        if (!isAccountEnabled(type)) {
            return CompletableFuture.completedFuture(EconomyResult.ACCOUNT_DISABLED);
        }

        return repository.changeBalanceAsync(playerId, type, amount, mutation, context);
    }

    @Override
    public List<EconomyTransaction> getTransactionHistory(UUID playerId, AccountType type, int limit) throws SQLException {
        return transactions.findByPlayer(playerId, type, limit);
    }

    @Override
    public CompletableFuture<List<EconomyTransaction>> getTransactionHistoryAsync(UUID playerId, AccountType type, int limit) {
        return transactions.findByPlayerAsync(playerId, type, limit);
    }

    public CompletableFuture<EconomyResult> forgiveDebtAsync(UUID playerId, long amount, TransactionContext context) {
        return repository.forgiveDebtAsync(playerId, amount, context);
    }
}