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

public final class BankingService {

    private final LibreEconomyAPI economy;

    public BankingService(LibreEconomyAPI economy) {
        this.economy = Objects.requireNonNull(economy);
    }

    public boolean isAccountEnabled(AccountType type) {
        return economy.isAccountEnabled(type);
    }

    public CompletableFuture<Optional<PlayerAccount>> getAccountAsync(UUID playerId) {
        return economy.findAccountAsync(playerId);
    }

    public CompletableFuture<EconomyResult> depositAsync(UUID playerId, AccountType destination, long amount) {
        return transferAsync(playerId, AccountType.WALLET, destination, amount);
    }

    public CompletableFuture<EconomyResult> withdrawAsync(UUID playerId, AccountType source, long amount) {
        return transferAsync(playerId, source, AccountType.WALLET, amount);
    }

    public CompletableFuture<EconomyResult> transferAsync(UUID playerId, AccountType source, AccountType destination, long amount) {
        var context = new TransactionContext(TransactionContext.Origin.PLAYER, playerId.toString(), "Personal banking transfer");

        return economy.transferAsync(playerId, source, playerId, destination, amount, context);
    }

    public CompletableFuture<List<EconomyTransaction>> getHistoryAsync(UUID playerId, AccountType type, int limit) {
        if (type == null) {
            return economy.getTransactionHistoryAsync(playerId, limit);
        }

        return economy.getTransactionHistoryAsync(playerId, type, limit);
    }
}