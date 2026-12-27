package com.github.spacemex.libreeconomy.api;

import java.util.Objects;

public record TransactionContext(Origin origin, String initiator, String reason) {

    public enum Origin {
        API,
        VAULT,
        PLAYER,
        ADMIN,
        SYSTEM
    }

    public TransactionContext {
        Objects.requireNonNull(origin);
        Objects.requireNonNull(initiator);
        Objects.requireNonNull(reason);

        if (initiator.length() > 128) {
            throw new IllegalArgumentException("Initiator exceeds 128 characters.");
        }

        if (reason.length() > 255) {
            throw new IllegalArgumentException("Reason exceeds 255 characters.");
        }
    }

    public static TransactionContext api() {
        return new TransactionContext(Origin.API, "Unknown", "API operation");
    }

    public static TransactionContext vault() {
        return new TransactionContext(Origin.VAULT, "Vault", "Vault operation");
    }

    public static TransactionContext system(String reason) {
        return new TransactionContext(Origin.SYSTEM, "LibreEconomy", reason);
    }
}