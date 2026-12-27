package com.github.spacemex.libreeconomy.api;

import com.github.spacemex.libreeconomy.model.EconomyTransaction;
import com.github.spacemex.libreeconomy.model.PlayerAccount;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface LibreEconomyAPI {

    boolean isAccountEnabled(AccountType type);

    boolean hasAccount(UUID playerId) throws SQLException;

    boolean createAccount(UUID playerId) throws SQLException;

    Optional<PlayerAccount> findAccount(UUID playerId) throws SQLException;

    CompletableFuture<Optional<PlayerAccount>> findAccountAsync(UUID playerId);

    PlayerAccount getOrCreateAccount(UUID playerId) throws SQLException;

    CompletableFuture<PlayerAccount> getOrCreateAccountAsync(UUID playerId);

    long getStartingBalance();

    long getBalance(UUID playerId, AccountType type) throws SQLException;

    CompletableFuture<Long> getBalanceAsync(UUID playerId, AccountType type);

    boolean has(UUID playerId, AccountType type, long amount) throws SQLException;

    EconomyResult deposit(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException;

    EconomyResult withdraw(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException;

    EconomyResult setBalance(UUID playerId, AccountType type, long amount, TransactionContext context) throws SQLException;

    EconomyResult transfer(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context) throws SQLException;

    CompletableFuture<EconomyResult> depositAsync(UUID playerId, AccountType type, long amount, TransactionContext context);

    CompletableFuture<EconomyResult> withdrawAsync(UUID playerId, AccountType type, long amount, TransactionContext context);

    CompletableFuture<EconomyResult> setBalanceAsync(UUID playerId, AccountType type, long amount, TransactionContext context);

    CompletableFuture<EconomyResult> transferAsync(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context);


    List<EconomyTransaction> getTransactionHistory(UUID playerId, int limit) throws SQLException;

    CompletableFuture<List<EconomyTransaction>> getTransactionHistoryAsync(UUID playerId, int limit);

    List<EconomyTransaction> getTransactionHistory(UUID playerId, AccountType type, int limit) throws SQLException;

    CompletableFuture<List<EconomyTransaction>> getTransactionHistoryAsync(UUID playerId, AccountType type, int limit);

    default long getBalance(UUID playerId) throws SQLException {
        return getBalance(playerId, AccountType.WALLET);
    }

    default CompletableFuture<Long> getBalanceAsync(UUID playerId) {
        return getBalanceAsync(playerId, AccountType.WALLET);
    }

    default boolean has(UUID playerId, long amount) throws SQLException {
        return has(playerId, AccountType.WALLET, amount);
    }

    default EconomyResult deposit(UUID playerId, long amount) throws SQLException {
        return deposit(playerId, AccountType.WALLET, amount, TransactionContext.api());
    }

    default EconomyResult withdraw(UUID playerId, long amount) throws SQLException {
        return withdraw(playerId, AccountType.WALLET, amount, TransactionContext.api());
    }

    default EconomyResult setBalance(UUID playerId, long amount) throws SQLException {
        return setBalance(playerId, AccountType.WALLET, amount, TransactionContext.api());
    }

    default EconomyResult transfer(UUID senderId, UUID receiverId, long amount) throws SQLException {
        return transfer(senderId, AccountType.WALLET, receiverId, AccountType.WALLET, amount, TransactionContext.api());
    }

    default CompletableFuture<EconomyResult> depositAsync(UUID playerId, long amount) {
        return depositAsync(playerId, AccountType.WALLET, amount, TransactionContext.api());
    }

    default CompletableFuture<EconomyResult> withdrawAsync(UUID playerId, long amount) {
        return withdrawAsync(playerId, AccountType.WALLET, amount, TransactionContext.api());
    }

    default CompletableFuture<EconomyResult> transferAsync(UUID senderId, UUID receiverId, long amount) {
        return transferAsync(senderId, AccountType.WALLET, receiverId, AccountType.WALLET, amount, TransactionContext.api());
    }
}