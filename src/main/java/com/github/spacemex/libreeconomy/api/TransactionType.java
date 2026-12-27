package com.github.spacemex.libreeconomy.api;

/**
 * Identifies the financial activity represented by a
 * recorded economy transaction.
 *
 * <p>Individual monetary operations may produce multiple
 * transaction records when additional fees, interest, or
 * debt recovery are involved.</p>
 */
public enum TransactionType {

    /**
     * Initial wallet funding when a player account is created.
     */
    OPENING,

    /**
     * Funds added to an existing account.
     */
    DEPOSIT,

    /**
     * Funds removed from an existing account.
     */
    WITHDRAW,

    /**
     * An account balance directly changed to a specified value.
     */
    SET,

    /**
     * Funds transferred between two accounts.
     *
     * <p>Includes personal banking transfers, ordinary economy
     * transfers, and voluntary player payments.</p>
     */
    TRANSFER,

    /**
     * A fee charged for an applicable checking overdraft.
     */
    OVERDRAFT_FEE,

    /**
     * Automatic repayment of checking debt using incoming wallet funds.
     */
    DEBT_RECOVERY,

    /**
     * Outstanding checking debt removed through debt forgiveness.
     */
    DEBT_FORGIVENESS,

    /**
     * Interest credited to a personal savings account.
     */
    INTEREST,

    /**
     * Savings interest applied toward outstanding checking debt.
     */
    INTEREST_DEBT_PAYMENT
}