package com.github.spacemex.libreeconomy.api;

/**
 * Represents the outcome of an economy or payment operation.
 *
 * <p>Expected business-rule failures are returned as result values
 * rather than exceptions.</p>
 *
 * <p>Database failures and unexpected execution errors are handled
 * separately through exceptions.</p>
 */
public enum EconomyResult {

    /**
     * The requested operation completed successfully.
     */
    SUCCESS,

    /**
     * A required player economy account does not exist.
     */
    ACCOUNT_NOT_FOUND,

    /**
     * A required account type is disabled by server configuration.
     */
    ACCOUNT_DISABLED,

    /**
     * The requested monetary amount is invalid for the operation.
     */
    INVALID_AMOUNT,

    /**
     * The source account has insufficient funds under the
     * applicable account and payment policies.
     */
    INSUFFICIENT_FUNDS,

    /**
     * The operation would exceed supported monetary limits.
     *
     * <p>This may occur when a resulting balance or recorded
     * balance change cannot be represented as a {@code long}.</p>
     */
    BALANCE_LIMIT,

    /**
     * The operation targets an invalid relationship involving
     * the same account or player.
     */
    SAME_ACCOUNT,

    /**
     * A checking debit would exceed the configured overdraft limit.
     */
    OVERDRAFT_LIMIT,

    /**
     * The requested debt forgiveness exceeds outstanding debt,
     * or no outstanding debt exists.
     */
    INSUFFICIENT_DEBT,

    /**
     * Voluntary player payments are disabled.
     */
    PAYMENTS_DISABLED,

    /**
     * A payment was rejected by incoming payment preferences
     * or an enforced ignored-player relationship.
     */
    PAYMENT_REJECTED,

    /**
     * The requested payment is below the configured minimum.
     */
    PAYMENT_BELOW_MINIMUM,

    /**
     * The requested payment exceeds the configured maximum.
     */
    PAYMENT_ABOVE_MAXIMUM,

    /**
     * The recipient is not online and offline payments are disabled.
     */
    OFFLINE_PAYMENT_DISABLED,

    /**
     * The requested preference modification is prohibited
     * by the current server configuration.
     */
    PREFERENCE_DISABLED,

    /**
     * Represents a conflicting operation that could not be completed.
     */
    CONFLICT;

    /**
     * Determines whether the operation succeeded.
     *
     * @return true only when this result is {@link #SUCCESS}
     */
    public boolean isSuccess() {
        return this == SUCCESS;
    }
}