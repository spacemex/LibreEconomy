package com.github.spacemex.libreeconomy.repository;

import com.github.spacemex.libreeconomy.api.*;
import com.github.spacemex.libreeconomy.database.DatabaseService;
import com.github.spacemex.libreeconomy.database.DatabaseType;
import com.github.spacemex.libreeconomy.database.Task;
import com.github.spacemex.libreeconomy.model.*;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@SuppressWarnings("all")
public final class PlayerRepository {

    public enum Mutation {
        DEPOSIT,
        WITHDRAW,
        SET
    }

    private final DatabaseService database;
    private final TransactionRepository transactions;
    private final CheckingPolicy checkingPolicy;
    private final PaymentPreferenceRepository paymentPreferences;

    public PlayerRepository(DatabaseService database, TransactionRepository transactions, CheckingPolicy checkingPolicy) {
        this.database = database;
        this.transactions = transactions;
        this.checkingPolicy = checkingPolicy;
        this.paymentPreferences = new PaymentPreferenceRepository(database);
    }

    private record DebitPlan(EconomyResult result, long balanceAfter, long fee) {

        boolean isSuccess() {
            return result.isSuccess();
        }
    }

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

    public void initializePayments() throws SQLException {
        paymentPreferences.initialize();
    }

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

                return Optional.of(new PlayerAccount(
                        UUID.fromString(result.getString("player_uuid")),
                        result.getLong("balance"),
                        result.getLong("checking_balance"),
                        result.getLong("savings_balance")
                ));
            }
        }
    }

    public CompletableFuture<Optional<PlayerAccount>> findAsync(UUID playerId) {
        return database.executeAsync(c -> find(c, playerId));
    }

    private String getColumn(AccountType type) {
        return switch (type) {
            case WALLET -> "balance";
            case CHECKING -> "checking_balance";
            case SAVINGS -> "savings_balance";
        };
    }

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

        UUID transactionId = recordChange(connection, transactionType, changed,
                new EconomyTransaction.AccountChange(playerId, accountType, before, after), context);

        if (accountType == AccountType.CHECKING && mutation == Mutation.WITHDRAW && fee > 0L) {
            after = applyOverdraftFee(connection, playerId, after, fee, transactionId);
        }

        if (accountType == AccountType.WALLET && mutation == Mutation.DEPOSIT) {
            after = collectWalletDebt(connection, playerId, after, account.checkingBalance(), amount, transactionId);
        }

        return new BalanceResult(EconomyResult.SUCCESS, after);
    }

    private Task<EconomyResult> transferTask(UUID senderId, AccountType requestedSource, UUID receiverId, AccountType destination, long amount,
                                             TransactionContext context, PaymentPolicy paymentPolicy) {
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

            var transaction = EconomyTransaction.create(TransactionType.TRANSFER, amount,
                    new EconomyTransaction.AccountChange(senderId, source, sourceBefore, sourceAfter),
                    new EconomyTransaction.AccountChange(receiverId, destination, destinationBefore, destinationAfter),
                    context);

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

    public CompletableFuture<EconomyResult> transferAsync(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount) {
        return transferAsync(senderId, source, receiverId, destination, amount, TransactionContext.api());
    }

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

    public BalanceResult changeBalanceDetailed(UUID playerId, AccountType type, long amount, Mutation mutation, TransactionContext context) throws SQLException {
        return database.transaction(connection -> auditedMutation(connection, playerId, type, amount, mutation, context
        ), BalanceResult::isSuccess);
    }

    public CompletableFuture<EconomyResult> changeBalanceAsync(UUID playerId, AccountType type, long amount, Mutation mutation) {
        return changeBalanceAsync(playerId, type, amount, mutation, TransactionContext.api());
    }

    public CompletableFuture<EconomyResult> changeBalanceAsync(UUID playerId, AccountType type, long amount, Mutation mutation, TransactionContext context) {
        return database.transactionAsync(connection -> auditedMutation(connection, playerId, type, amount, mutation, context
        ), BalanceResult::isSuccess).thenApply(BalanceResult::result);
    }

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

                    return Optional.of(new PlayerAccount(
                            UUID.fromString(result.getString("player_uuid")),
                            result.getLong("balance"),
                            result.getLong("checking_balance"),
                            result.getLong("savings_balance")
                    ));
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

        transactions.append(connection, EconomyTransaction.create(TransactionType.OPENING, startingBalance, null,
                new EconomyTransaction.AccountChange(playerId, AccountType.WALLET, 0L, startingBalance),
                TransactionContext.system("Starting balance")
        ));

        return true;
    }

    private PlayerAccount getOrCreate(Connection connection, UUID playerId, long startingBalance) throws SQLException {
        insertAccount(connection, playerId, startingBalance);

        return find(connection, playerId).orElseThrow(() -> new SQLException("Failed to retrieve player account: " + playerId));
    }

    public boolean createAccount(UUID playerId, long startingBalance) throws SQLException {
        return database.transaction(connection -> insertAccount(connection, playerId, startingBalance), Boolean.TRUE::equals);
    }

    public PlayerAccount getOrCreate(UUID playerId, long startingBalance) throws SQLException {
        return database.transaction(connection -> getOrCreate(connection, playerId, startingBalance), account -> true);
    }

    public CompletableFuture<PlayerAccount> getOrCreateAsync(UUID playerId, long startingBalance) {
        return database.transactionAsync(connection -> getOrCreate(connection, playerId, startingBalance), account -> true);
    }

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

    private UUID recordChange(Connection connection, TransactionType type, long amount, EconomyTransaction.AccountChange change, TransactionContext context) throws SQLException {
        var transaction = EconomyTransaction.create(type, amount, change.balanceAfter() < change.balanceBefore() ? change : null,
                change.balanceAfter() > change.balanceBefore() ? change : null, context);

        transactions.append(connection, transaction);

        return transaction.transactionId();
    }

    private long applyOverdraftFee(Connection connection, UUID playerId, long checkingBalance, long fee, UUID parentTransaction) throws SQLException {
        if (fee == 0L) {
            return checkingBalance;
        }

        long after = Math.subtractExact(checkingBalance, fee);

        writeBalance(connection, playerId, AccountType.CHECKING, checkingBalance, after);

        recordChange(connection, TransactionType.OVERDRAFT_FEE, fee,
                new EconomyTransaction.AccountChange(playerId, AccountType.CHECKING, checkingBalance, after),
                TransactionContext.system("Overdraft fee for transaction " + parentTransaction));

        return after;
    }

    private long collectWalletDebt(Connection connection, UUID playerId, long walletBalance, long checkingBalance, long incomingAmount, UUID parentTransaction) throws SQLException {
        if (!checkingPolicy.autoCollect() || checkingBalance >= 0 || walletBalance <= 0 || incomingAmount <= 0) {
            return walletBalance;
        }

        long debt = Math.negateExact(checkingBalance);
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

            long debt = Math.negateExact(before);

            if (amount > debt) {
                return EconomyResult.INSUFFICIENT_DEBT;
            }

            long after = before + amount;

            writeBalance(c, playerId, AccountType.CHECKING, before, after);
            recordChange(c, TransactionType.DEBT_FORGIVENESS, amount,
                    new EconomyTransaction.AccountChange(playerId, AccountType.CHECKING, before, after), context);

            return EconomyResult.SUCCESS;

        }, EconomyResult::isSuccess);
    }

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

                recordChange(c, TransactionType.INTEREST_DEBT_PAYMENT, allocation.debtPayment(),
                        new EconomyTransaction.AccountChange(playerId, AccountType.CHECKING, before, after),
                        TransactionContext.system("Savings interest applied to checking debt"));
            }

            if (allocation.savingsCredit() > 0L) {
                long before = account.savingsBalance();
                long after = Math.addExact(before, allocation.savingsCredit());

                writeBalance(c, playerId, AccountType.SAVINGS, before, after);

                recordChange(c, TransactionType.INTEREST, allocation.savingsCredit(),
                        new EconomyTransaction.AccountChange(playerId, AccountType.SAVINGS, before, after),
                        TransactionContext.system("Periodic savings interest"));
            }

            saveInterestTimestamp(c, playerId, now, true);

            return allocation;
        }, allocation -> true);
    }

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

    public CompletableFuture<EconomyResult> setAcceptPaymentsAsync(UUID playerId, boolean acceptsPayments) {
        return database.transactionAsync(connection -> {
            if (lockAccount(connection, playerId).isEmpty()) {
                return EconomyResult.ACCOUNT_NOT_FOUND;
            }

            paymentPreferences.setAcceptsPayments(connection, playerId, acceptsPayments);

            return EconomyResult.SUCCESS;

        }, EconomyResult::isSuccess);
    }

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

    private Task<EconomyResult> transferTask(UUID senderId, AccountType source, UUID receiverId, AccountType destination, long amount, TransactionContext context) {
        return transferTask(senderId, source, receiverId, destination, amount, context, null);
    }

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

    public CompletableFuture<EconomyResult> payAsync(UUID senderId, UUID receiverId, long amount, PaymentPolicy policy, TransactionContext context) {
        return database.transactionAsync(transferTask(senderId, policy.sourceAccount(), receiverId, AccountType.WALLET, amount, context, policy), EconomyResult::isSuccess);
    }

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
