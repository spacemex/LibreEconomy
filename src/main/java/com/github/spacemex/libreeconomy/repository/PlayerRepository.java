package com.github.spacemex.libreeconomy.repository;

import com.github.spacemex.libreeconomy.api.*;
import com.github.spacemex.libreeconomy.config.policy.CheckingPolicy;
import com.github.spacemex.libreeconomy.config.policy.PaymentPolicy;
import com.github.spacemex.libreeconomy.config.policy.SavingsPolicy;
import com.github.spacemex.libreeconomy.database.DatabaseService;
import com.github.spacemex.libreeconomy.database.DatabaseType;
import com.github.spacemex.libreeconomy.database.Task;
import com.github.spacemex.libreeconomy.model.EconomyTransaction;
import com.github.spacemex.libreeconomy.model.PaymentPreferences;
import com.github.spacemex.libreeconomy.model.PlayerAccount;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Manages player account persistence and transactional economy operations.
 *
 * <p>Responsibilities include account initialization, balance mutations,
 * monetary transfers, checking overdrafts, automatic debt recovery,
 * savings interest scheduling, and payment preference management.</p>
 *
 * <p>All monetary amounts are represented in minor currency units.</p>
 *
 * <h2>Transaction management</h2>
 *
 * <p>Monetary operations use managed SQL transactions. Account balance
 * updates and their associated ledger records share the same connection.</p>
 *
 * <h2>Account locking</h2>
 *
 * <p>Accounts are locked before monetary changes and coordinated
 * payment preference operations. Transfers involving multiple players
 * acquire account locks in a consistent UUID order to reduce
 * the likelihood of database deadlocks.</p>
 *
 * <h2>Policy enforcement</h2>
 *
 * <p>Checking and payment policies are evaluated during relevant
 * transactional operations. General account availability and
 * player-facing permissions are responsibilities of the service layer
 * and its callers.</p>
 *
 * <p>This repository is intended for internal use. External plugins
 * should interact with the public economy and payment APIs.</p>
 *
 * @see DatabaseService
 * @see TransactionRepository
 * @see LibreEconomyAPI
 * @see PaymentAPI
 */
@SuppressWarnings("all")
public final class PlayerRepository {

    /**
     * Identifies the requested operation on an existing account balance.
     */
    public enum Mutation {

        /**
         * Adds a positive monetary amount to the current balance.
         */
        DEPOSIT,

        /**
         * Removes a positive monetary amount from the current balance.
         */
        WITHDRAW,

        /**
         * Replaces the current balance with a non-negative monetary value.
         */
        SET
    }

    private final DatabaseService database;
    private final TransactionRepository transactions;
    private final CheckingPolicy checkingPolicy;
    private final PaymentPreferenceRepository paymentPreferences;

    /**
     * Constructs the player account repository.
     *
     * @param database       the database service
     * @param transactions   the economy transaction ledger repository
     * @param checkingPolicy the configured checking account rules
     */
    public PlayerRepository(DatabaseService database, TransactionRepository transactions, CheckingPolicy checkingPolicy) {
        this.database = database;
        this.transactions = transactions;
        this.checkingPolicy = checkingPolicy;
        this.paymentPreferences = new PaymentPreferenceRepository(database);
    }

    /**
     * Represents the evaluated outcome of a proposed account debit.
     *
     * <p>Constructing a debit plan does not modify account balances
     * or persist any transaction records.</p>
     *
     * @param result       the debit evaluation result
     * @param balanceAfter the projected balance before applying additional fees
     * @param fee          the applicable overdraft fee in minor currency units
     */
    private record DebitPlan(EconomyResult result, long balanceAfter, long fee) {

        boolean isSuccess() {
            return result.isSuccess();
        }
    }

    /**
     * Initializes the player account balance table if absent.
     *
     * <p>Wallet and savings balances are constrained to non-negative
     * values. Checking balances permit negative values to represent debt.</p>
     *
     * <p>Existing account balances are preserved. This method
     * does not perform schema migrations.</p>
     *
     * @throws SQLException if schema initialization fails
     */
    //language=SQLITE
    public void initialize() throws SQLException {
        database.execute(c -> {
            String sql = """
                    CREATE TABLE IF NOT EXISTS player_balance (
                        player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        balance BIGINT NOT NULL DEFAULT 0 CHECK (balance >= 0),
                        checking_balance BIGINT NOT NULL DEFAULT 0,
                        savings_balance BIGINT NOT NULL DEFAULT 0 CHECK (savings_balance >= 0)
                    )
                    """;

            if (database.getType().isRemote()) {
                sql += " ENGINE=InnoDB";
            }

            try (var statement = c.createStatement()) {
                statement.executeUpdate(sql);
            }

            return null;
        });
    }

    /**
     * Initializes persistent savings interest scheduling.
     *
     * <p>Each schedule record stores the most recent processing
     * timestamp for a player as Unix epoch seconds.</p>
     *
     * @throws SQLException if schema initialization fails
     */
    public void initializeInterest() throws SQLException {
        database.execute(c -> {
            String sql = """
                    CREATE TABLE IF NOT EXISTS interest_schedule (
                        player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        last_processed_epoch BIGINT NOT NULL
                    )
                    """;

            if (database.getType().isRemote()) {
                sql += " ENGINE=InnoDB";
            }

            try (var statement = c.createStatement()) {
                statement.executeUpdate(sql);
            }

            return null;
        });
    }

    /**
     * Initializes persistent player payment preferences.
     *
     * @throws SQLException if preference schema initialization fails
     */
    public void initializePayments() throws SQLException {
        paymentPreferences.initialize();
    }

    /**
     * Retrieves an existing player account without creating it.
     *
     * @param playerId the player's unique identifier
     * @return an account snapshot, or an empty optional if absent
     * @throws SQLException if the database query fails
     */
    public Optional<PlayerAccount> find(UUID playerId) throws SQLException {
        return database.execute(c -> find(c, playerId));
    }

    private Optional<PlayerAccount> find(Connection connection, UUID playerId) throws SQLException {
        String sql = """
                SELECT player_uuid, balance, checking_balance, savings_balance
                FROM player_balance
                WHERE player_uuid = ?
                """;

        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());

            try (var result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }

                return Optional.of(new PlayerAccount(UUID.fromString(result.getString("player_uuid")), result.getLong("balance"), result.getLong("checking_balance"), result.getLong("savings_balance")));
            }
        }
    }

    /**
     * Asynchronously retrieves an existing player account.
     *
     * @param playerId the player's unique identifier
     * @return a future containing the account snapshot, if present
     * @see #find(UUID)
     */
    public CompletableFuture<Optional<PlayerAccount>> findAsync(UUID playerId) {
        return database.executeAsync(c -> find(c, playerId));
    }

    /**
     * Maps an account type to its corresponding balance column.
     *
     * <p>Column names are selected exclusively from known enum
     * values and are safe to incorporate into SQL statements.</p>
     *
     * @param type the account type
     * @return the associated database column name
     */
    private String getColumn(AccountType type) {
        return switch (type) {
            case WALLET -> "balance";
            case CHECKING -> "checking_balance";
            case SAVINGS -> "savings_balance";
        };
    }

    /**
     * Executes and records a monetary mutation on an existing account.
     *
     * <p>The account is locked before evaluating the requested operation.
     * Monetary amounts and resulting balance changes are validated
     * before persistence.</p>
     *
     * <p>Withdrawals may incur checking overdraft fees. Wallet deposits
     * may trigger automatic repayment of outstanding checking debt.
     * Direct balance assignments do not trigger automatic debt recovery.</p>
     *
     * <p>Unchanged balance assignments succeed without producing
     * unnecessary balance updates or ledger entries.</p>
     *
     * <p>The returned balance includes applicable fees and debt recovery.
     * The caller controls transaction commit and rollback.</p>
     *
     * @param connection  the managed transactional connection
     * @param playerId    the player's unique identifier
     * @param accountType the affected account type
     * @param amount      the requested amount in minor units
     * @param mutation    the monetary operation
     * @param context     transaction audit metadata
     * @return the operation result and associated balance
     * @throws SQLException if persistence fails
     */
    private BalanceResult auditedMutation(Connection connection, UUID playerId, AccountType accountType, long amount, Mutation mutation, TransactionContext context) throws SQLException {
        var optional = lockAccount(connection, playerId);

        if (optional.isEmpty()) {
            return new BalanceResult(EconomyResult.ACCOUNT_NOT_FOUND, 0L);
        }

        PlayerAccount account = optional.get();

        long before = account.getBalance(accountType);

        if (amount < 0 || (mutation != Mutation.SET && amount == 0)) {
            return new BalanceResult(EconomyResult.INVALID_AMOUNT, before);
        }

        long after;
        long fee = 0L;

        if (mutation == Mutation.DEPOSIT) {
            if (before > Long.MAX_VALUE - amount) {
                return new BalanceResult(EconomyResult.BALANCE_LIMIT, before);
            }

            after = before + amount;
        } else if (mutation == Mutation.WITHDRAW) {
            DebitPlan plan = planDebit(accountType, before, amount);

            if (!plan.isSuccess()) {
                return new BalanceResult(plan.result(), before);
            }

            after = plan.balanceAfter();
            fee = plan.fee();
        } else {
            after = amount;
        }

        if (before == after) {
            return new BalanceResult(EconomyResult.SUCCESS, after);
        }

        long changed;

        try {
            changed = Math.absExact(Math.subtractExact(after, before));
        } catch (ArithmeticException e) {
            return new BalanceResult(EconomyResult.BALANCE_LIMIT, before);
        }

        writeBalance(connection, playerId, accountType, before, after);

        TransactionType transactionType = switch (mutation) {
            case DEPOSIT -> TransactionType.DEPOSIT;
            case WITHDRAW -> TransactionType.WITHDRAW;
            case SET -> TransactionType.SET;
        };

        UUID transactionId = recordChange(connection, transactionType, changed, new EconomyTransaction.AccountChange(playerId, accountType, before, after), context);

        if (accountType == AccountType.CHECKING && mutation == Mutation.WITHDRAW && fee > 0L) {
            after = applyOverdraftFee(connection, playerId, after, fee, transactionId);
        }

        if (accountType == AccountType.WALLET && mutation == Mutation.DEPOSIT) {
            after = collectWalletDebt(connection, playerId, after, account.checkingBalance(), amount, transactionId);
        }

        return new BalanceResult(EconomyResult.SUCCESS, after);
    }

    /**
     * Constructs a transactional monetary transfer operation.
     *
     * <p>Transfers involving distinct players acquire account locks
     * in ascending UUID order. Personal transfers acquire a single
     * account lock because all personal balances share one database row.</p>
     *
     * <p>When a payment policy is supplied, the sender's effective
     * payment account is resolved and payment preferences are evaluated
     * after acquiring both account locks.</p>
     *
     * <p>Successful transfers update the source and destination balances,
     * append a transfer record, and process applicable overdraft fees
     * and automatic debt recovery within the same transaction.</p>
     *
     * <p>Personal transfers from checking into the wallet do not
     * trigger automatic wallet debt collection.</p>
     *
     * <p>The returned task does not independently commit or roll
     * back the database transaction.</p>
     *
     * @param senderId        the source account owner's UUID
     * @param requestedSource the requested source account type
     * @param receiverId      the destination account owner's UUID
     * @param destination     the destination account type
     * @param amount          the positive transfer amount in minor units
     * @param context         transaction audit metadata
     * @param paymentPolicy   voluntary payment rules, or null for ordinary transfers
     * @return the transactional transfer operation
     */
    private Task<EconomyResult> transferTask(UUID senderId, AccountType requestedSource, UUID receiverId, AccountType destination, long amount, TransactionContext context, PaymentPolicy paymentPolicy) {
        return c -> {
            if (amount <= 0) {
                return EconomyResult.INVALID_AMOUNT;
            }

            boolean samePlayer = senderId.equals(receiverId);

            if (samePlayer && (paymentPolicy != null || requestedSource == destination)) {
                return EconomyResult.SAME_ACCOUNT;
            }

            PlayerAccount sender;
            PlayerAccount receiver;

            if (samePlayer) {
                var account = lockAccount(c, senderId);

                if (account.isEmpty()) {
                    return EconomyResult.ACCOUNT_NOT_FOUND;
                }

                sender = account.get();
                receiver = sender;
            } else {
                boolean senderFirst = senderId.compareTo(receiverId) < 0;

                UUID firstId = senderFirst ? senderId : receiverId;
                UUID secondId = senderFirst ? receiverId : senderId;

                var first = lockAccount(c, firstId);

                if (first.isEmpty()) {
                    return EconomyResult.ACCOUNT_NOT_FOUND;
                }

                var second = lockAccount(c, secondId);

                if (second.isEmpty()) {
                    return EconomyResult.ACCOUNT_NOT_FOUND;
                }

                sender = senderFirst ? first.get() : second.get();
                receiver = senderFirst ? second.get() : first.get();
            }

            AccountType source = requestedSource;

            if (paymentPolicy != null) {
                AccountType preferred = paymentPreferences.getPaymentAccount(c, senderId);

                source = paymentPolicy.sourceAccount(preferred);

                if (!paymentPolicy.isAccountEnabled(source)) {
                    return EconomyResult.ACCOUNT_DISABLED;
                }
            }

            if (paymentPolicy != null) {
                EconomyResult validation = validatePayment(c, sender, receiver, source, amount, paymentPolicy);

                if (!validation.isSuccess()) {
                    return validation;
                }
            }

            long sourceBefore = sender.getBalance(source);
            long destinationBefore = receiver.getBalance(destination);

            DebitPlan plan = planDebit(source, sourceBefore, amount);

            if (!plan.isSuccess()) {
                return plan.result();
            }

            if (destinationBefore > Long.MAX_VALUE - amount) {
                return EconomyResult.BALANCE_LIMIT;
            }

            long sourceAfter = plan.balanceAfter();
            long destinationAfter = destinationBefore + amount;

            writeBalance(c, senderId, source, sourceBefore, sourceAfter);
            writeBalance(c, receiverId, destination, destinationBefore, destinationAfter);

            var transaction = EconomyTransaction.create(TransactionType.TRANSFER, amount, new EconomyTransaction.AccountChange(senderId, source, sourceBefore, sourceAfter), new EconomyTransaction.AccountChange(receiverId, destination, destinationBefore, destinationAfter), context);

            transactions.append(c, transaction);

            if (source == AccountType.CHECKING && plan.fee() > 0L) {
                applyOverdraftFee(c, senderId, sourceAfter, plan.fee(), transaction.transactionId());
            }

            boolean ownCheckingWithdrawal = samePlayer && source == AccountType.CHECKING && destination == AccountType.WALLET;

            if (destination == AccountType.WALLET && !ownCheckingWithdrawal) {
                collectWalletDebt(c, receiverId, destinationAfter, receiver.checkingBalance(), amount, transaction.transactionId());
            }

            return EconomyResult.SUCCESS;
        };
    }

    public EconomyResult transfer(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount) throws SQLException {
        return transfer(senderId, source, receiverId, destination, amount, TransactionContext.api());
    }

    public EconomyResult transfer(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context) throws SQLException {
        return database.transaction(transferTask(senderId, source, receiverId, destination, amount, context), EconomyResult::isSuccess);
    }

    /**
     * Asynchronously executes an ordinary monetary transfer.
     *
     * @param senderId    the source account owner's UUID
     * @param source      the source account type
     * @param receiverId  the destination account owner's UUID
     * @param destination the destination account type
     * @param amount      the positive transfer amount in minor units
     * @param context     transaction audit metadata
     * @return a future containing the transfer result
     * @see #transfer(UUID, AccountType, UUID, AccountType, long, TransactionContext)
     */
    public CompletableFuture<EconomyResult> transferAsync(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount) {
        return transferAsync(senderId, source, receiverId, destination, amount, TransactionContext.api());
    }

    /**
     * Executes an ordinary monetary transfer within a managed transaction.
     *
     * <p>The transaction commits only when the transfer succeeds.
     * Voluntary payment preferences are not evaluated.</p>
     *
     * @param senderId    the source account owner's UUID
     * @param source      the source account type
     * @param receiverId  the destination account owner's UUID
     * @param destination the destination account type
     * @param amount      the positive transfer amount in minor units
     * @param context     transaction audit metadata
     * @return the transfer result
     * @throws SQLException if the database operation fails
     */
    public CompletableFuture<EconomyResult> transferAsync(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context) {
        return database.transactionAsync(transferTask(senderId, source, receiverId, destination, amount, context), EconomyResult::isSuccess);
    }

    public EconomyResult changeBalance(UUID playerId, AccountType type, long amount, Mutation mutation) throws SQLException {
        return changeBalanceDetailed(playerId, type, amount, mutation).result();
    }

    public EconomyResult changeBalance(UUID playerId, AccountType type, long amount, Mutation mutation, TransactionContext context) throws SQLException {
        return changeBalanceDetailed(playerId, type, amount, mutation, context).result();
    }

    public BalanceResult changeBalanceDetailed(UUID playerId, AccountType type, long amount, Mutation mutation) throws SQLException {
        return changeBalanceDetailed(playerId, type, amount, mutation, TransactionContext.api());
    }

    /**
     * Executes a monetary mutation within a managed SQL transaction.
     *
     * <p>Commits only when the mutation succeeds. Applicable fees,
     * debt recovery, and ledger entries are included in the transaction.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the affected account type
     * @param amount   the requested amount in minor currency units
     * @param mutation the monetary operation
     * @param context  transaction audit metadata
     * @return the operation result and resulting account balance
     * @throws SQLException if the database operation fails
     */
    public BalanceResult changeBalanceDetailed(UUID playerId, AccountType type, long amount, Mutation mutation, TransactionContext context) throws SQLException {
        return database.transaction(connection -> auditedMutation(connection, playerId, type, amount, mutation, context), BalanceResult::isSuccess);
    }

    public CompletableFuture<EconomyResult> changeBalanceAsync(UUID playerId, AccountType type, long amount, Mutation mutation) {
        return changeBalanceAsync(playerId, type, amount, mutation, TransactionContext.api());
    }

    /**
     * Asynchronously executes a transactional balance mutation.
     *
     * @param playerId the player's unique identifier
     * @param type     the affected account type
     * @param amount   the requested amount in minor currency units
     * @param mutation the monetary operation
     * @param context  transaction audit metadata
     * @return a future containing the operation result
     */
    public CompletableFuture<EconomyResult> changeBalanceAsync(UUID playerId, AccountType type, long amount, Mutation mutation, TransactionContext context) {
        return database.transactionAsync(connection -> auditedMutation(connection, playerId, type, amount, mutation, context), BalanceResult::isSuccess).thenApply(BalanceResult::result);
    }

    /**
     * Acquires the database lock required for modifying a player account.
     *
     * <p>Remote databases use SELECT FOR UPDATE to acquire an
     * exclusive account row lock.</p>
     *
     * <p>SQLite performs a no-op balance update before retrieving
     * the account, acquiring the database write transaction without
     * changing the stored balance.</p>
     *
     * <p>The supplied connection must belong to an active transaction.
     * The acquired lock is retained until that transaction completes.</p>
     *
     * @param connection the managed transactional connection
     * @param playerId   the player's unique identifier
     * @return the locked account snapshot, or an empty optional if absent
     * @throws SQLException if acquiring or reading the account fails
     */
    private Optional<PlayerAccount> lockAccount(Connection connection, UUID playerId) throws SQLException {
        if (database.getType().isRemote()) {
            String sql = """
                    SELECT player_uuid, balance,
                           checking_balance, savings_balance
                    FROM player_balance
                    WHERE player_uuid = ?
                    FOR UPDATE
                    """;

            try (var statement = connection.prepareStatement(sql)) {
                statement.setString(1, playerId.toString());

                try (var result = statement.executeQuery()) {
                    if (!result.next()) {
                        return Optional.empty();
                    }

                    return Optional.of(new PlayerAccount(UUID.fromString(result.getString("player_uuid")), result.getLong("balance"), result.getLong("checking_balance"), result.getLong("savings_balance")));
                }
            }
        }

        try (var statement = connection.prepareStatement("""
                UPDATE player_balance
                SET balance = balance
                WHERE player_uuid = ?
                """)) {
            statement.setString(1, playerId.toString());
            statement.executeUpdate();
        }

        return find(connection, playerId);
    }

    /**
     * Attempts to insert a new player account and its opening ledger entry.
     *
     * <p>Duplicate account creation is handled using backend-specific
     * conflict detection. Existing account balances are not overwritten.</p>
     *
     * <p>The account insertion and opening transaction record must
     * execute within the same managed SQL transaction.</p>
     *
     * @param connection      the managed transactional connection
     * @param playerId        the player's unique identifier
     * @param startingBalance the initial wallet balance in minor units
     * @return true if a new account was created
     * @throws IllegalArgumentException if the starting balance is negative
     * @throws SQLException             if account creation or ledger insertion fails
     */
    private boolean insertAccount(Connection connection, UUID playerId, long startingBalance) throws SQLException {
        if (startingBalance < 0) {
            throw new IllegalArgumentException("Starting balance cannot be negative.");
        }

        String sql = """
                INSERT INTO player_balance (player_uuid, balance) VALUES (?, ?)
                """;

        if (database.getType() == DatabaseType.SQLITE) {
            sql += " ON CONFLICT(player_uuid) DO NOTHING";
        }

        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());
            statement.setLong(2, startingBalance);

            if (statement.executeUpdate() == 0) {
                return false;
            }

        } catch (SQLException e) {
            if (database.getType().isRemote()
                    && e.getErrorCode() == 1062) {
                return false;
            }

            throw e;
        }

        transactions.append(connection, EconomyTransaction.create(TransactionType.OPENING, startingBalance, null, new EconomyTransaction.AccountChange(playerId, AccountType.WALLET, 0L, startingBalance), TransactionContext.system("Starting balance")));

        return true;
    }

    /**
     * Attempts account creation before retrieving the resulting account.
     *
     * <p>Existing accounts retain their original balances.
     * The supplied starting balance applies only to newly created accounts.</p>
     *
     * @throws SQLException if the account cannot be retrieved
     */
    private PlayerAccount getOrCreate(Connection connection, UUID playerId, long startingBalance) throws SQLException {
        insertAccount(connection, playerId, startingBalance);

        return find(connection, playerId).orElseThrow(() -> new SQLException("Failed to retrieve player account: " + playerId));
    }

    /**
     * Creates a player account within a managed transaction.
     *
     * <p>The transaction is committed only when a new account
     * and its corresponding opening ledger entry are created.</p>
     *
     * @param playerId        the player's unique identifier
     * @param startingBalance the initial wallet balance in minor units
     * @return true if a new account was created
     * @throws SQLException if the database operation fails
     */
    public boolean createAccount(UUID playerId, long startingBalance) throws SQLException {
        return database.transaction(connection -> insertAccount(connection, playerId, startingBalance), Boolean.TRUE::equals);
    }

    /**
     * Retrieves an existing account or creates one if absent.
     *
     * @param playerId        the player's unique identifier
     * @param startingBalance the initial wallet balance for new accounts
     * @return the resulting player account snapshot
     * @throws SQLException if the database operation fails
     */
    public PlayerAccount getOrCreate(UUID playerId, long startingBalance) throws SQLException {
        return database.transaction(connection -> getOrCreate(connection, playerId, startingBalance), account -> true);
    }

    /**
     * Asynchronously retrieves or creates a player account.
     *
     * @param playerId        the player's unique identifier
     * @param startingBalance the initial wallet balance for new accounts
     * @return a future containing the resulting account snapshot
     * @see #getOrCreate(UUID, long)
     */
    public CompletableFuture<PlayerAccount> getOrCreateAsync(UUID playerId, long startingBalance) {
        return database.transactionAsync(connection -> getOrCreate(connection, playerId, startingBalance), account -> true);
    }

    /**
     * Evaluates whether a proposed account debit is permitted.
     *
     * <p>Accounts with sufficient funds can be debited without
     * incurring an overdraft fee.</p>
     *
     * <p>Only checking accounts may incur negative balances,
     * and only when overdraft borrowing is enabled.</p>
     *
     * <p>The maximum overdraft limit is evaluated before applying
     * the configured fee. A successful overdraft may therefore
     * produce debt exceeding the configured soft limit.</p>
     *
     * <p>This method performs no database operations.</p>
     *
     * @param type    the account type being debited
     * @param balance the current account balance
     * @param amount  the requested positive debit amount
     * @return the evaluated debit plan
     */
    private DebitPlan planDebit(AccountType type, long balance, long amount) {
        if (amount <= 0) {
            return new DebitPlan(EconomyResult.INVALID_AMOUNT, balance, 0L);
        }

        if (balance >= amount) {
            return new DebitPlan(EconomyResult.SUCCESS, balance - amount, 0L);
        }

        if (type != AccountType.CHECKING || !checkingPolicy.allowOverdraft()) {
            return new DebitPlan(EconomyResult.INSUFFICIENT_FUNDS, balance, 0L);
        }

        if (balance < amount - checkingPolicy.maxOverdraft()) {
            return new DebitPlan(EconomyResult.OVERDRAFT_LIMIT, balance, 0L);
        }

        long after = balance - amount;

        return new DebitPlan(EconomyResult.SUCCESS, after, checkingPolicy.overdraftFee());
    }

    /**
     * Persists a new balance for a previously locked player account.
     *
     * <p>No database update is issued when the previous and resulting
     * balances are equal.</p>
     *
     * <p>The previous balance is used only to detect unchanged values.
     * It is not included in the SQL update condition. Consequently,
     * the caller must acquire the account lock before invoking this method.</p>
     *
     * <p>The caller is responsible for validating the resulting
     * balance and recording its associated ledger entry.</p>
     *
     * @param connection the managed transactional connection
     * @param playerId   the player's unique identifier
     * @param type       the affected account type
     * @param before     the previously observed balance
     * @param after      the new balance to persist
     * @throws SQLException if the update does not affect exactly one row
     */
    private void writeBalance(Connection connection, UUID playerId, AccountType type, long before, long after) throws SQLException {
        if (before == after) {
            return;
        }

        String sql = """
                UPDATE player_balance
                SET %s = ?
                WHERE player_uuid = ?
                """.formatted(getColumn(type));

        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, after);
            statement.setString(2, playerId.toString());

            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to update balance for " + playerId);
            }
        }
    }

    /**
     * Records a single-account monetary change in the transaction ledger.
     *
     * <p>A balance decrease is represented as a source account change.
     * A balance increase is represented as a destination account change.</p>
     *
     * <p>The ledger entry must be persisted using the same connection
     * as the associated balance update.</p>
     *
     * @param connection the managed transactional connection
     * @param type       the transaction type
     * @param amount     the amount of the change in minor units
     * @param change     the affected account's before-and-after balances
     * @param context    transaction audit metadata
     * @return the generated transaction identifier
     * @throws SQLException if ledger insertion fails
     */
    private UUID recordChange(Connection connection, TransactionType type, long amount, EconomyTransaction.AccountChange change, TransactionContext context) throws SQLException {
        var transaction = EconomyTransaction.create(type, amount, change.balanceAfter() < change.balanceBefore() ? change : null, change.balanceAfter() > change.balanceBefore() ? change : null, context);

        transactions.append(connection, transaction);

        return transaction.transactionId();
    }

    /**
     * Charges an applicable checking overdraft fee.
     *
     * <p>The fee is deducted from the checking balance after
     * the originating debit has been applied.</p>
     *
     * <p>A separate overdraft fee ledger entry is created containing
     * a reference to the originating transaction identifier.</p>
     *
     * @param connection        the managed transactional connection
     * @param playerId          the player's unique identifier
     * @param checkingBalance   the checking balance before the fee
     * @param fee               the fee amount in minor currency units
     * @param parentTransaction the originating transaction identifier
     * @return the checking balance after applying the fee
     * @throws SQLException        if persistence fails
     * @throws ArithmeticException if subtracting the fee exceeds long limits
     */
    private long applyOverdraftFee(Connection connection, UUID playerId, long checkingBalance, long fee, UUID parentTransaction) throws SQLException {
        if (fee == 0L) {
            return checkingBalance;
        }

        long after = Math.subtractExact(checkingBalance, fee);

        writeBalance(connection, playerId, AccountType.CHECKING, checkingBalance, after);

        recordChange(connection, TransactionType.OVERDRAFT_FEE, fee, new EconomyTransaction.AccountChange(playerId, AccountType.CHECKING, checkingBalance, after), TransactionContext.system("Overdraft fee for transaction " + parentTransaction));

        return after;
    }

    /**
     * Automatically repays outstanding checking debt using incoming wallet funds.
     *
     * <p>Collection occurs only when automatic debt recovery is enabled,
     * outstanding checking debt exists, and positive incoming wallet
     * funds are available.</p>
     *
     * <p>The collection amount cannot exceed any of the following:</p>
     *
     * <ul>
     *     <li>The outstanding checking debt.</li>
     *     <li>The current wallet balance.</li>
     *     <li>The amount of incoming wallet funds.</li>
     * </ul>
     *
     * <p>The collected amount is transferred from the wallet into
     * checking, and a separate debt recovery ledger entry is recorded.</p>
     *
     * <p>Both balance changes must execute within the originating
     * monetary transaction.</p>
     *
     * @param connection        the managed transactional connection
     * @param playerId          the player's unique identifier
     * @param walletBalance     the wallet balance after receiving funds
     * @param checkingBalance   the outstanding checking balance
     * @param incomingAmount    the incoming wallet amount
     * @param parentTransaction the originating transaction identifier
     * @return the wallet balance remaining after debt recovery
     * @throws SQLException if persistence fails
     */
    private long collectWalletDebt(Connection connection, UUID playerId, long walletBalance, long checkingBalance, long incomingAmount, UUID parentTransaction) throws SQLException {
        if (!checkingPolicy.autoCollect() || checkingBalance >= 0 || walletBalance <= 0 || incomingAmount <= 0) {
            return walletBalance;
        }

        long debt = checkingBalance == Long.MIN_VALUE ? Long.MAX_VALUE : -checkingBalance;
        long collection = Math.min(debt, Math.min(walletBalance, incomingAmount));

        if (collection <= 0L) {
            return walletBalance;
        }

        long walletAfter = walletBalance - collection;
        long checkingAfter = checkingBalance + collection;

        writeBalance(connection, playerId, AccountType.WALLET, walletBalance, walletAfter);
        writeBalance(connection, playerId, AccountType.CHECKING, checkingBalance, checkingAfter);

        var transaction = EconomyTransaction.create(TransactionType.DEBT_RECOVERY, collection,
                new EconomyTransaction.AccountChange(playerId, AccountType.WALLET, walletBalance, walletAfter),
                new EconomyTransaction.AccountChange(playerId, AccountType.CHECKING, checkingBalance, checkingAfter),
                TransactionContext.system("Automatic debt recovery for transaction " + parentTransaction));

        transactions.append(connection, transaction);

        return walletAfter;
    }

    /**
     * Asynchronously forgives a specified amount of checking debt.
     *
     * <p>The requested amount must be positive and cannot exceed
     * the player's outstanding debt.</p>
     *
     * <p>Debt forgiveness increases the checking balance toward zero
     * without withdrawing funds from the player's other accounts.</p>
     *
     * <p>The balance update and debt forgiveness ledger entry are
     * committed together.</p>
     *
     * @param playerId the player's unique identifier
     * @param amount   the debt amount to forgive in minor units
     * @param context  transaction audit metadata
     * @return a future containing the operation result
     */
    public CompletableFuture<EconomyResult> forgiveDebtAsync(UUID playerId, long amount, TransactionContext context) {
        return database.transactionAsync(c -> {
            if (amount <= 0L) {
                return EconomyResult.INVALID_AMOUNT;
            }

            var optional = lockAccount(c, playerId);

            if (optional.isEmpty()) {
                return EconomyResult.ACCOUNT_NOT_FOUND;
            }

            long before = optional.get().checkingBalance();

            if (before >= 0L) {
                return EconomyResult.INSUFFICIENT_DEBT;
            }

            long debt = before == Long.MIN_VALUE ? Long.MAX_VALUE : -before;

            if (amount > debt) {
                return EconomyResult.INSUFFICIENT_DEBT;
            }

            long after = before + amount;

            writeBalance(c, playerId, AccountType.CHECKING, before, after);

            recordChange(c, TransactionType.DEBT_FORGIVENESS, amount,
                    new EconomyTransaction.AccountChange(playerId, AccountType.CHECKING, before, after),
                    context);

            return EconomyResult.SUCCESS;

        }, EconomyResult::isSuccess);
    }

    /**
     * Retrieves the current database time as Unix epoch seconds.
     *
     * <p>Database-provided time allows persistent interest scheduling
     * to use the database's clock rather than independently supplied
     * application timestamps.</p>
     *
     * @param connection the managed database connection
     * @return the current database time in epoch seconds
     * @throws SQLException if the timestamp cannot be retrieved
     */
    private long databaseNow(Connection connection) throws SQLException {
        String sql = database.getType().isRemote() ? "SELECT UNIX_TIMESTAMP()" : """
                SELECT CAST(
                    strftime('%s', 'now') AS INTEGER
                )
                """;

        try (var statement = connection.createStatement();
             var result = statement.executeQuery(sql)) {

            if (!result.next()) {
                throw new SQLException("Unable to retrieve database time.");
            }

            long now = result.getLong(1);

            if (result.wasNull()) {
                throw new SQLException("Invalid database timestamp.");
            }

            return now;
        }
    }

    /**
     * Retrieves the player's most recent interest processing timestamp.
     *
     * <p>Remote databases lock the corresponding schedule record
     * using SELECT FOR UPDATE.</p>
     *
     * <p>The caller must already hold the player's account lock
     * to coordinate scheduling and monetary updates.</p>
     *
     * @param connection the managed transactional connection
     * @param playerId   the player's unique identifier
     * @return the stored epoch-second timestamp, or null if uninitialized
     * @throws SQLException if the schedule query fails
     */
    private Long getLastInterest(Connection connection, UUID playerId) throws SQLException {
        String sql = """
                SELECT last_processed_epoch
                FROM interest_schedule
                WHERE player_uuid = ?
                """;

        if (database.getType().isRemote()) {
            sql += " FOR UPDATE";
        }

        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());

            try (var result = statement.executeQuery()) {
                return result.next() ? result.getLong("last_processed_epoch") : null;
            }
        }
    }

    /**
     * Persists the most recent savings interest processing timestamp.
     *
     * <p>Creates a schedule record when absent, or updates
     * the existing schedule record.</p>
     *
     * <p>The timestamp must be saved within the same transaction
     * as any corresponding interest balance changes.</p>
     *
     * @param connection the managed transactional connection
     * @param playerId   the player's unique identifier
     * @param timestamp  the processing timestamp in epoch seconds
     * @param existing   whether a schedule record already exists
     * @throws SQLException if persistence fails
     */
    private void saveInterestTimestamp(Connection connection, UUID playerId, long timestamp, boolean existing) throws SQLException {
        String sql = existing
                ? """
                UPDATE interest_schedule
                SET last_processed_epoch = ?
                WHERE player_uuid = ?
                """ : """
                INSERT INTO interest_schedule (
                    last_processed_epoch,
                    player_uuid
                ) VALUES (?, ?)
                """;

        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, timestamp);
            statement.setString(2, playerId.toString());

            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to persist interest schedule.");
            }
        }
    }

    /**
     * Asynchronously retrieves a page of accounts requiring
     * savings interest schedule evaluation.
     *
     * <p>Includes accounts without an initialized schedule and
     * accounts whose previous processing timestamp is at least
     * one interest interval in the past.</p>
     *
     * <p>Results are ordered by stored player UUID. Pagination
     * uses the previous page's final UUID as an exclusive cursor.</p>
     *
     * <p>Permission and online-status eligibility are evaluated
     * separately by the interest service.</p>
     *
     * @param after           the exclusive UUID cursor, or an empty string initially
     * @param intervalSeconds the configured interest interval in seconds
     * @param limit           the maximum number of accounts to retrieve
     * @return a future containing an immutable list of account UUIDs
     */
    public CompletableFuture<List<UUID>> findDueInterestAccountsAsync(String after, long intervalSeconds, int limit) {
        return database.executeAsync(c -> {
            long now = databaseNow(c);

            String sql = """
                    SELECT p.player_uuid
                    FROM player_balance p
                    
                    LEFT JOIN interest_schedule s
                        ON p.player_uuid = s.player_uuid
                    
                    WHERE p.player_uuid > ?
                    
                    AND (
                        s.last_processed_epoch IS NULL
                        OR s.last_processed_epoch <= ?
                    )
                    
                    ORDER BY p.player_uuid
                    LIMIT ?
                    """;

            List<UUID> players = new ArrayList<>();

            try (var statement = c.prepareStatement(sql)) {
                statement.setString(1, after);
                statement.setLong(2, now - intervalSeconds);
                statement.setInt(3, limit);

                try (var result = statement.executeQuery()) {
                    while (result.next()) {
                        players.add(UUID.fromString(result.getString("player_uuid")));
                    }
                }
            }

            return List.copyOf(players);
        });
    }

    /**
     * Asynchronously evaluates and applies savings interest to a player.
     *
     * <p>The player account is locked before evaluating its persistent
     * interest schedule and current balances.</p>
     *
     * <p>When no schedule exists, the current database timestamp is
     * persisted without immediately awarding interest.</p>
     *
     * <p>When an interest interval is due, the configured savings policy
     * determines the amount allocated toward checking debt and savings.</p>
     *
     * <p>Only one interest allocation is calculated per processing
     * operation, regardless of how many intervals have elapsed.
     * Missed intervals are not accumulated or paid retroactively.</p>
     *
     * <p>The schedule advances after a due evaluation even when
     * no interest is awarded. Balance changes, ledger records,
     * and schedule updates share the same transaction.</p>
     *
     * <p>The caller is responsible for evaluating online-status
     * and permission eligibility before invoking this method.</p>
     *
     * @param playerId the player's unique identifier
     * @param policy   the configured savings interest rules
     * @return a future containing the calculated interest allocation
     */
    public CompletableFuture<SavingsPolicy.Allocation> applyInterestAsync(UUID playerId, SavingsPolicy policy) {
        if (!policy.enabled()) {
            return CompletableFuture.completedFuture(SavingsPolicy.Allocation.NONE);
        }

        return database.transactionAsync(c -> {
            var optional = lockAccount(c, playerId);

            if (optional.isEmpty()) {
                return SavingsPolicy.Allocation.NONE;
            }

            PlayerAccount account = optional.get();

            long now = databaseNow(c);

            Long lastProcessed = getLastInterest(c, playerId);

            if (lastProcessed == null) {
                saveInterestTimestamp(c, playerId, now, false);

                return SavingsPolicy.Allocation.NONE;
            }

            if (now - lastProcessed < policy.intervalSeconds()) {
                return SavingsPolicy.Allocation.NONE;
            }

            SavingsPolicy.Allocation allocation = policy.calculate(account.savingsBalance(), account.checkingBalance());

            if (allocation.debtPayment() > 0L) {
                long before = account.checkingBalance();
                long after = Math.addExact(before, allocation.debtPayment());

                writeBalance(c, playerId, AccountType.CHECKING, before, after);

                recordChange(c, TransactionType.INTEREST_DEBT_PAYMENT, allocation.debtPayment(), new EconomyTransaction.AccountChange(playerId, AccountType.CHECKING, before, after), TransactionContext.system("Savings interest applied to checking debt"));
            }

            if (allocation.savingsCredit() > 0L) {
                long before = account.savingsBalance();
                long after = Math.addExact(before, allocation.savingsCredit());

                writeBalance(c, playerId, AccountType.SAVINGS, before, after);

                recordChange(c, TransactionType.INTEREST, allocation.savingsCredit(), new EconomyTransaction.AccountChange(playerId, AccountType.SAVINGS, before, after), TransactionContext.system("Periodic savings interest"));
            }

            saveInterestTimestamp(c, playerId, now, true);

            return allocation;
        }, allocation -> true);
    }

    /**
     * Asynchronously retrieves a player's payment preference snapshot.
     *
     * <p>The account is locked while reading acceptance preferences,
     * ignored-player relationships, and the preferred payment account.</p>
     *
     * <p>Unset preferences use configured defaults. The selected
     * payment account is resolved against the supplied policy.</p>
     *
     * @param playerId the player's unique identifier
     * @param policy   the current payment policy
     * @return a future containing the preference snapshot,
     *         or an empty optional if the account does not exist
     */
    public CompletableFuture<Optional<PaymentPreferences>> getPaymentPreferencesAsync(UUID playerId, PaymentPolicy policy) {
        return database.transactionAsync(connection -> {
            if (lockAccount(connection, playerId).isEmpty()) {
                return Optional.<PaymentPreferences>empty();
            }

            boolean accepts = paymentPreferences.acceptsPayments(connection, playerId, policy.defaultAcceptPayments());

            var ignored = paymentPreferences.getIgnoredPlayers(connection, playerId);
            var preferred = paymentPreferences.getPaymentAccount(connection, playerId);

            return Optional.of(new PaymentPreferences(accepts, ignored, policy.sourceAccount(preferred)));
        }, result -> true);
    }

    /**
     * Atomically toggles a player's stored incoming payment preference.
     *
     * <p>The account lock ensures the current preference is read
     * and replaced within a single transaction.</p>
     *
     * <p>The caller must enforce whether player-controlled
     * acceptance preferences are permitted.</p>
     *
     * @param playerId              the player's unique identifier
     * @param defaultAcceptPayments the preference used when none is stored
     * @return a future containing the result and updated preference
     */
    public CompletableFuture<PaymentAPI.ToggleResult> togglePaymentsAsync(UUID playerId, boolean defaultAcceptPayments) {
        return database.transactionAsync(connection -> {

            if (lockAccount(connection, playerId).isEmpty()) {
                return new PaymentAPI.ToggleResult(EconomyResult.ACCOUNT_NOT_FOUND, false);
            }

            boolean current = paymentPreferences.acceptsPayments(connection, playerId, defaultAcceptPayments);

            boolean next = !current;

            paymentPreferences.setAcceptsPayments(connection, playerId, next);

            return new PaymentAPI.ToggleResult(EconomyResult.SUCCESS, next);

        }, PaymentAPI.ToggleResult::isSuccess);
    }

    /**
     * Persists an explicit incoming payment preference.
     *
     * <p>The caller is responsible for enforcing any server policy
     * restricting preference changes.</p>
     *
     * @param playerId        the player's unique identifier
     * @param acceptsPayments the acceptance preference to persist
     * @return a future containing the operation result
     */
    public CompletableFuture<EconomyResult> setAcceptPaymentsAsync(UUID playerId, boolean acceptsPayments) {
        return database.transactionAsync(connection -> {
            if (lockAccount(connection, playerId).isEmpty()) {
                return EconomyResult.ACCOUNT_NOT_FOUND;
            }

            paymentPreferences.setAcceptsPayments(connection, playerId, acceptsPayments);

            return EconomyResult.SUCCESS;

        }, EconomyResult::isSuccess);
    }

    /**
     * Asynchronously adds or removes an ignored-player relationship.
     *
     * <p>The owner must have an existing economy account.
     * A player cannot ignore themselves.</p>
     *
     * <p>Preference changes are performed while holding the
     * owner's account lock.</p>
     *
     * @param playerId the ignore list owner's unique identifier
     * @param targetId the affected player's unique identifier
     * @param ignored  whether the relationship should exist
     * @return a future containing the operation result
     */
    public CompletableFuture<EconomyResult> setIgnoredAsync(UUID playerId, UUID targetId, boolean ignored) {
        if (playerId.equals(targetId)) {
            return CompletableFuture.completedFuture(EconomyResult.SAME_ACCOUNT);
        }

        return database.transactionAsync(connection -> {
            if (lockAccount(connection, playerId).isEmpty()) {
                return EconomyResult.ACCOUNT_NOT_FOUND;
            }

            paymentPreferences.setIgnored(connection, playerId, targetId, ignored);

            return EconomyResult.SUCCESS;

        }, EconomyResult::isSuccess);
    }

    /**
     * Constructs an ordinary transfer without voluntary payment restrictions.
     *
     * <p>General account availability must be validated by the caller.</p>
     */
    private Task<EconomyResult> transferTask(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context) {
        return transferTask(senderId, source, receiverId, destination, amount, context, null);
    }

    /**
     * Evaluates payment restrictions using locked account snapshots.
     *
     * <p>Validates payment availability, self-payments, monetary limits,
     * incoming acceptance preferences, ignored-player relationships,
     * and payment-specific overdraft restrictions.</p>
     *
     * <p>Both participating accounts must already be locked to coordinate
     * preference validation with the resulting monetary transfer.</p>
     *
     * <p>This method does not modify account balances. Online-status
     * restrictions are evaluated separately by the payment service.</p>
     *
     * @param connection the managed transactional connection
     * @param sender     the locked sender account snapshot
     * @param receiver   the locked recipient account snapshot
     * @param source     the resolved payment account type
     * @param amount     the payment amount in minor units
     * @param policy     the configured payment restrictions
     * @return the payment validation result
     * @throws SQLException if preference retrieval fails
     */
    private EconomyResult validatePayment(Connection connection, PlayerAccount sender, PlayerAccount receiver, AccountType source, long amount, PaymentPolicy policy) throws SQLException {
        if (!policy.enabled()) {
            return EconomyResult.PAYMENTS_DISABLED;
        }

        if (sender.playerId().equals(receiver.playerId())) {
            return EconomyResult.SAME_ACCOUNT;
        }

        if (amount <= 0L) {
            return EconomyResult.INVALID_AMOUNT;
        }

        if (amount < policy.minimumPayment()) {
            return EconomyResult.PAYMENT_BELOW_MINIMUM;
        }

        if (policy.maximumPayment() != -1L && amount > policy.maximumPayment()) {
            return EconomyResult.PAYMENT_ABOVE_MAXIMUM;
        }

        if (policy.allowPlayerToggle()) {
            boolean accepts = paymentPreferences.acceptsPayments(connection, receiver.playerId(), policy.defaultAcceptPayments());

            if (!accepts) {
                return EconomyResult.PAYMENT_REJECTED;
            }
        }

        if (policy.honorIgnoredList() && paymentPreferences.isPaymentBlocked(connection, sender.playerId(), receiver.playerId())) {
            return EconomyResult.PAYMENT_REJECTED;
        }

        if (source == AccountType.CHECKING && !policy.allowOverdraftPayments() && sender.checkingBalance() < amount) {
            return EconomyResult.INSUFFICIENT_FUNDS;
        }

        return EconomyResult.SUCCESS;
    }

    /**
     * Asynchronously executes a voluntary player-to-player payment.
     *
     * <p>The sender's effective source account is resolved inside
     * the monetary transaction. Funds are credited to the recipient's wallet.</p>
     *
     * <p>Payment restrictions, balance changes, applicable overdraft fees,
     * debt recovery, and ledger records are evaluated or processed
     * within the same managed transaction.</p>
     *
     * <p>The caller is responsible for online-status restrictions
     * and any player-facing permission checks.</p>
     *
     * @param senderId   the sender's unique identifier
     * @param receiverId the recipient's unique identifier
     * @param amount     the positive payment amount in minor units
     * @param policy     the configured payment restrictions
     * @param context    transaction audit metadata
     * @return a future containing the payment result
     */
    public CompletableFuture<EconomyResult> payAsync(UUID senderId, UUID receiverId, long amount, PaymentPolicy policy, TransactionContext context) {
        return database.transactionAsync(transferTask(senderId, policy.sourceAccount(), receiverId, AccountType.WALLET, amount, context, policy), EconomyResult::isSuccess);
    }

    /**
     * Asynchronously persists a player's preferred payment account.
     *
     * <p>The requested account type must be enabled, and individual
     * account selection must be permitted by the supplied policy.</p>
     *
     * <p>The preference is persisted while holding the player's
     * account lock. Existing monetary balances remain unchanged.</p>
     *
     * @param playerId the player's unique identifier
     * @param type     the desired payment account
     * @param policy   the configured payment restrictions
     * @return a future containing the preference update result
     * @throws IllegalArgumentException if the account type is null
     */
    public CompletableFuture<EconomyResult> setPaymentAccountAsync(UUID playerId, AccountType type, PaymentPolicy policy) {
        if (type == null) {
            throw new IllegalArgumentException("Account type cannot be null.");
        }

        if (!policy.canChangeAccount()) {
            return CompletableFuture.completedFuture(EconomyResult.PREFERENCE_DISABLED);
        }

        if (!policy.isAccountEnabled(type)) {
            return CompletableFuture.completedFuture(EconomyResult.ACCOUNT_DISABLED);
        }

        return database.transactionAsync(connection -> {
            if (lockAccount(connection, playerId).isEmpty()) {
                return EconomyResult.ACCOUNT_NOT_FOUND;
            }

            paymentPreferences.setPaymentAccount(connection, playerId, type);

            return EconomyResult.SUCCESS;
        }, EconomyResult::isSuccess);
    }
}
