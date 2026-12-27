package com.github.spacemex.libreeconomy.model;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.TransactionContext;
import com.github.spacemex.libreeconomy.api.TransactionType;

import java.util.UUID;
import java.time.Instant;

public record EconomyTransaction(UUID transactionId, TransactionType type, long amount, AccountChange source,
                                 AccountChange destination, TransactionContext context, Instant createdAt) {

    public record AccountChange(UUID playerId, AccountType accountType, long balanceBefore, long balanceAfter) {}

    public static EconomyTransaction create(TransactionType type, long amount, AccountChange source, AccountChange destination,
                                            TransactionContext context) {
        return new EconomyTransaction(UUID.randomUUID(), type, amount, source, destination, context, Instant.now());
    }
}