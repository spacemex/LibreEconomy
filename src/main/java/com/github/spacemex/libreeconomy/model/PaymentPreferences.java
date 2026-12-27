package com.github.spacemex.libreeconomy.model;

import com.github.spacemex.libreeconomy.api.AccountType;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable snapshot of a player's payment preferences.
 *
 * @param acceptsPayments saved incoming payment preference
 * @param ignoredPlayers  players involved in blocked payments
 * @param paymentAccount  effective source account for payments
 */
public record PaymentPreferences(boolean acceptsPayments, List<UUID> ignoredPlayers, AccountType paymentAccount) {

    public PaymentPreferences {
        ignoredPlayers = List.copyOf(ignoredPlayers);
        Objects.requireNonNull(paymentAccount);
    }
}