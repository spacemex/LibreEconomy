package com.github.spacemex.libreeconomy.api;

import java.util.Objects;

/**
 * Describes the origin and purpose of an economy transaction.
 *
 * <p>Transaction context is stored alongside transaction history
 * to support auditing, diagnostics, and third-party integrations.</p>
 *
 * <p>This metadata is descriptive and does not grant authorization
 * or additional privileges.</p>
 *
 * @param origin    the category of transaction initiator
 * @param initiator the initiating player, plugin, or system identifier,
 *                  limited to 128 characters
 * @param reason    the purpose of the operation, limited to 255 characters
 */
public record TransactionContext(Origin origin, String initiator, String reason) {

    /**
     * Identifies the category from which a transaction originated.
     */
    public enum Origin {

        /**
         * Transaction initiated through the native economy API.
         */
        API,

        /**
         * Transaction initiated through the Vault integration.
         */
        VAULT,

        /**
         * Transaction initiated by a player.
         */
        PLAYER,

        /**
         * Transaction initiated through administrative functionality.
         */
        ADMIN,

        /**
         * Transaction initiated by an internal economy process.
         */
        SYSTEM
    }

    /**
     * Constructs validated transaction audit metadata.
     *
     * @throws NullPointerException     if any component is null
     * @throws IllegalArgumentException if either string exceeds
     *                                  its supported length
     */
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

    /**
     * Creates generic metadata for native API operations.
     *
     * <p>Third-party integrations should preferably provide their
     * own initiator and reason for more informative audit records.</p>
     *
     * @return the default API transaction context
     */
    public static TransactionContext api() {
        return new TransactionContext(Origin.API, "Unknown", "API operation");
    }

    /**
     * Creates metadata for operations originating through Vault.
     *
     * @return the default Vault transaction context
     */
    public static TransactionContext vault() {
        return new TransactionContext(Origin.VAULT, "Vault", "Vault operation");
    }

    /**
     * Creates metadata for internal LibreEconomy operations.
     *
     * @param reason the purpose of the internal operation
     * @return the system transaction context
     */
    public static TransactionContext system(String reason) {
        return new TransactionContext(Origin.SYSTEM, "LibreEconomy", reason);
    }
}