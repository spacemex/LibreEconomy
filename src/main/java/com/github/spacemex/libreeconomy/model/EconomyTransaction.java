package com.github.spacemex.libreeconomy.model;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.TransactionContext;
import com.github.spacemex.libreeconomy.api.TransactionType;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable representation of an economy transaction record.
 *
 * <p>A transaction may describe a balance increase, balance decrease,
 * or transfer between two accounts. Source and destination changes
 * are therefore optional depending on the transaction type.</p>
 *
 * <p>A single monetary operation may produce multiple transaction
 * records when fees or automatic debt recovery are involved.</p>
 *
 * @param transactionId the unique transaction identifier
 * @param type          the financial activity represented by this record
 * @param amount        the transaction amount in minor currency units
 * @param source        the debited account change, or null if absent
 * @param destination   the credited account change, or null if absent
 * @param context       transaction audit metadata
 * @param createdAt     the transaction creation timestamp
 */
public record EconomyTransaction(UUID transactionId, TransactionType type, long amount, AccountChange source, AccountChange destination,
                                 TransactionContext context, Instant createdAt) {

    /**
     * Describes an individual account balance change.
     *
     * <p>All balances are represented in minor currency units.</p>
     *
     * @param playerId      the account owner's unique identifier
     * @param accountType   the affected account type
     * @param balanceBefore the balance before this transaction
     * @param balanceAfter  the balance after this transaction
     */
    public record AccountChange(UUID playerId, AccountType accountType, long balanceBefore, long balanceAfter) {}

    /**
     * Creates a transaction record with a generated identifier
     * and the current system timestamp.
     *
     * <p>This method only constructs the record. It does not
     * modify account balances or persist the transaction.</p>
     *
     * @param type        the transaction type
     * @param amount      the amount in minor currency units
     * @param source      the source account change, or null
     * @param destination the destination account change, or null
     * @param context     transaction audit metadata
     * @return the constructed transaction record
     */
    public static EconomyTransaction create(TransactionType type, long amount, AccountChange source, AccountChange destination, TransactionContext context) {
        return new EconomyTransaction(UUID.randomUUID(), type, amount, source, destination, context, Instant.now());
    }
}