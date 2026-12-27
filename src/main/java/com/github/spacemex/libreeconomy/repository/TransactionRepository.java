package com.github.spacemex.libreeconomy.repository;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.TransactionContext;
import com.github.spacemex.libreeconomy.api.TransactionType;
import com.github.spacemex.libreeconomy.database.DatabaseService;
import com.github.spacemex.libreeconomy.model.EconomyTransaction;
import com.github.spacemex.libreeconomy.model.EconomyTransaction.AccountChange;

import java.sql.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Persists and retrieves economy transaction records.
 *
 * <p>The transaction ledger records monetary changes, affected
 * accounts, before-and-after balances, timestamps, and audit metadata.</p>
 *
 * <p>Ledger entries are appended using the connection associated
 * with the originating monetary operation, allowing balance changes
 * and transaction records to commit or roll back together.</p>
 *
 * <p>Transaction records are append-only through this repository.
 * This repository does not independently modify player balances.</p>
 */
@SuppressWarnings("all")
public final class TransactionRepository {

    private final DatabaseService database;

    /**
     * Constructs the transaction repository.
     *
     * @param database the database service used for persistence and retrieval
     */
    public TransactionRepository(DatabaseService database) {
        this.database = database;
    }

    /**
     * Initializes the economy transaction ledger and history indexes.
     *
     * <p>Indexes support transaction history queries involving
     * either the source or destination account owner.</p>
     *
     * <p>Remote database indexes are declared during table creation.
     * SQLite indexes are initialized separately.</p>
     *
     * <p>Existing transaction records are preserved.</p>
     *
     * @throws SQLException if schema initialization fails
     */
    public void initialize() throws SQLException {
        database.execute(c -> {
            String indexes = database.getType().isRemote() ? """
                    , INDEX idx_economy_tx_source (source_uuid, created_at, transaction_id)
                    , INDEX idx_economy_tx_destination (destination_uuid, created_at, transaction_id)
                    """ : "";

            String sql = """
                    CREATE TABLE IF NOT EXISTS economy_transactions (
                        transaction_id VARCHAR(36) NOT NULL PRIMARY KEY,
                        transaction_type VARCHAR(24) NOT NULL,
                        amount BIGINT NOT NULL CHECK (amount >= 0),
                        source_uuid VARCHAR(36),
                        source_account VARCHAR(16),
                        source_before BIGINT,
                        source_after BIGINT,
                        destination_uuid VARCHAR(36),
                        destination_account VARCHAR(16),
                        destination_before BIGINT,
                        destination_after BIGINT,
                        origin VARCHAR(16) NOT NULL,
                        initiator VARCHAR(128) NOT NULL,
                        reason VARCHAR(255) NOT NULL,
                        created_at BIGINT NOT NULL
                        %s
                    )
                    """.formatted(indexes);

            if (database.getType().isRemote()) {
                sql += " ENGINE=InnoDB";
            }

            try (var statement = c.createStatement()) {
                statement.executeUpdate(sql);

                if (!database.getType().isRemote()) {
                    statement.executeUpdate("""
                            CREATE INDEX IF NOT EXISTS
                            idx_economy_tx_source
                            ON economy_transactions (source_uuid, created_at, transaction_id)
                            """);
                    statement.executeUpdate("""
                            CREATE INDEX IF NOT EXISTS
                            idx_economy_tx_destination
                            ON economy_transactions (destination_uuid, created_at, transaction_id)
                            """);
                }
            }

            return null;
        });
    }

    /**
     * Appends an economy transaction record to the ledger.
     *
     * <p>The supplied connection must belong to the transaction
     * responsible for the associated monetary changes.</p>
     *
     * <p>This method does not commit the transaction or close
     * the supplied connection.</p>
     *
     * @param connection  the managed transactional connection
     * @param transaction the transaction record to persist
     * @throws SQLException if the insert fails or does not affect exactly one row
     */
    void append(Connection connection, EconomyTransaction transaction) throws SQLException {
        String sql = """
                INSERT INTO economy_transactions (
                    transaction_id,
                    transaction_type,
                    amount,
                    source_uuid,
                    source_account,
                    source_before,
                    source_after,
                    destination_uuid,
                    destination_account,
                    destination_before,
                    destination_after,
                    origin,
                    initiator,
                    reason,
                    created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, transaction.transactionId().toString());
            statement.setString(2, transaction.type().name());
            statement.setLong(3, transaction.amount());

            bindAccount(statement, 4, transaction.source());
            bindAccount(statement, 8, transaction.destination());

            statement.setString(12, transaction.context().origin().name());
            statement.setString(13, transaction.context().initiator());
            statement.setString(14, transaction.context().reason());
            statement.setLong(15, transaction.createdAt().toEpochMilli());

            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to record economy transaction.");
            }
        }
    }

    /**
     * Binds an optional account change to four consecutive SQL parameters.
     *
     * <p>The parameters represent the account owner's UUID, account type,
     * previous balance, and resulting balance.</p>
     *
     * <p>When the account change is absent, all four parameters
     * are bound as SQL NULL values.</p>
     *
     * @param statement the prepared statement
     * @param index     the starting parameter index
     * @param account   the account change, or null if absent
     * @throws SQLException if parameter binding fails
     */
    private void bindAccount(PreparedStatement statement, int index, AccountChange account) throws SQLException {
        if (account == null) {
            statement.setNull(index, Types.VARCHAR);
            statement.setNull(index + 1, Types.VARCHAR);
            statement.setNull(index + 2, Types.BIGINT);
            statement.setNull(index + 3, Types.BIGINT);

            return;
        }

        statement.setString(index, account.playerId().toString());
        statement.setString(index + 1, account.accountType().name());
        statement.setLong(index + 2, account.balanceBefore());
        statement.setLong(index + 3, account.balanceAfter());
    }

    /**
     * Retrieves recent transactions involving a player.
     *
     * <p>Both source and destination account changes are searched,
     * regardless of account type.</p>
     *
     * @param playerId the player's unique identifier
     * @param limit    the maximum number of records, from 1 to 100
     * @return an immutable list of recent transaction records
     * @throws IllegalArgumentException if the limit is invalid
     * @throws SQLException             if the database query fails
     */
    public List<EconomyTransaction> findByPlayer(UUID playerId, int limit) throws SQLException {
        return database.execute(connection -> findByPlayer(connection, playerId, limit));
    }

    /**
     * Asynchronously retrieves recent transactions involving a player.
     *
     * @param playerId the player's unique identifier
     * @param limit    the maximum number of records, from 1 to 100
     * @return a future containing an immutable list of transaction records
     * @see #findByPlayer(UUID, int)
     */
    public CompletableFuture<List<EconomyTransaction>> findByPlayerAsync(UUID playerId, int limit) {
        return database.executeAsync(connection -> findByPlayer(connection, playerId, limit));
    }

    private List<EconomyTransaction> findByPlayer(Connection connection, UUID playerId, int limit) throws SQLException {
        return findByPlayer(connection, playerId, null, limit);
    }

    /**
     * Executes a transaction history query using the supplied connection.
     *
     * <p>When an account type is supplied, both the account owner's
     * UUID and account type must match the corresponding transaction side.</p>
     *
     * <p>Records are ordered by descending creation timestamp, with
     * descending transaction UUID used as a deterministic tie-breaker.</p>
     *
     * <p>The UUID tie-breaker does not establish the actual execution
     * order of transactions recorded within the same millisecond.</p>
     *
     * @param connection the managed database connection
     * @param playerId   the player's unique identifier
     * @param type       the account type, or null for all account types
     * @param limit      the maximum number of records, from 1 to 100
     * @return an immutable list of matching transaction records
     * @throws SQLException if the database query fails
     */
    private List<EconomyTransaction> findByPlayer(Connection connection, UUID playerId, AccountType type, int limit) throws SQLException {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Limit must be between 1 and 100.");
        }

        String condition = type == null ? """
                source_uuid = ?
                OR destination_uuid = ?
                """ : """
                (source_uuid = ? AND source_account = ?)
                OR
                (destination_uuid = ? AND destination_account = ?)
                """;

        String sql = """
                SELECT *
                FROM economy_transactions
                WHERE %s
                ORDER BY created_at DESC, transaction_id DESC
                LIMIT ?
                """.formatted(condition);

        List<EconomyTransaction> transactions = new ArrayList<>();

        try (var statement = connection.prepareStatement(sql)) {
            int index = 1;

            statement.setString(index++, playerId.toString());

            if (type != null) {
                statement.setString(index++, type.name());
            }

            statement.setString(index++, playerId.toString());

            if (type != null) {
                statement.setString(index++, type.name());
            }

            statement.setInt(index, limit);

            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    transactions.add(readTransaction(result));
                }
            }
        }

        return List.copyOf(transactions);
    }

    /**
     * Reconstructs an economy transaction from the current result set row.
     *
     * <p>Persisted identifiers, enum names, monetary values, and
     * epoch-millisecond timestamps are converted into their
     * corresponding Java model representations.</p>
     *
     * @param result the result set positioned at a transaction record
     * @return the reconstructed economy transaction
     * @throws SQLException if reading the result set fails
     */
    private EconomyTransaction readTransaction(ResultSet result) throws SQLException {
        return new EconomyTransaction(UUID.fromString(result.getString("transaction_id")), TransactionType.valueOf(result.getString("transaction_type")), result.getLong("amount"), readAccount(result, "source"),
                readAccount(result, "destination"), new TransactionContext(TransactionContext.Origin.valueOf(result.getString("origin")), result.getString("initiator"), result.getString("reason")),
                Instant.ofEpochMilli(result.getLong("created_at")));
    }

    /**
     * Reconstructs an optional account change from a transaction record.
     *
     * @param result the result set positioned at a transaction record
     * @param prefix the account column prefix, either source or destination
     * @return the reconstructed account change, or null if absent
     * @throws SQLException if reading the result set fails
     */
    private AccountChange readAccount(ResultSet result, String prefix) throws SQLException {
        String uuid = result.getString(prefix + "_uuid");

        if (uuid == null) {
            return null;
        }

        return new AccountChange(UUID.fromString(uuid), AccountType.valueOf(result.getString(prefix + "_account")), result.getLong(prefix + "_before"), result.getLong(prefix + "_after"));
    }

    /**
     * Retrieves recent transactions involving a specific player account.
     *
     * @param playerId the player's unique identifier
     * @param type     the account type, or null for all account types
     * @param limit    the maximum number of records, from 1 to 100
     * @return an immutable list of recent transaction records
     * @throws IllegalArgumentException if the limit is invalid
     * @throws SQLException             if the database query fails
     */
    public List<EconomyTransaction> findByPlayer(UUID playerId, AccountType type, int limit) throws SQLException {
        return database.execute(connection -> findByPlayer(connection, playerId, type, limit));
    }

    /**
     * Asynchronously retrieves recent transactions for a player account.
     *
     * @param playerId the player's unique identifier
     * @param type     the account type, or null for all account types
     * @param limit    the maximum number of records, from 1 to 100
     * @return a future containing an immutable list of transaction records
     * @see #findByPlayer(UUID, AccountType, int)
     */
    public CompletableFuture<List<EconomyTransaction>> findByPlayerAsync(UUID playerId, AccountType type, int limit) {
        return database.executeAsync(connection -> findByPlayer(connection, playerId, type, limit));
    }
}