package com.github.spacemex.libreeconomy.model;

import com.github.spacemex.libreeconomy.api.AccountType;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable snapshot of a player's payment preferences.
 *
 * <p>Incoming payment acceptance and ignored-player relationships
 * are subject to the server's configured payment policy.</p>
 *
 * <p>The payment account represents the source account resolved
 * against the current policy, rather than necessarily the player's
 * explicitly saved selection.</p>
 *
 * @param acceptsPayments stored or default incoming payment preference
 * @param ignoredPlayers  players on the account owner's ignore list
 * @param paymentAccount  effective source account for payments
 */
public record PaymentPreferences(boolean acceptsPayments, List<UUID> ignoredPlayers, AccountType paymentAccount) {

    public PaymentPreferences {
        ignoredPlayers = List.copyOf(ignoredPlayers);
        Objects.requireNonNull(paymentAccount);
    }
}