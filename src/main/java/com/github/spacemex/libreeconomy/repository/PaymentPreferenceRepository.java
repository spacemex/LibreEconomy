package com.github.spacemex.libreeconomy.repository;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.database.DatabaseService;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Handles SQL persistence of player payment preferences.
 *
 * <p>Preferences are stored independently across three tables:</p>
 *
 * <ul>
 *     <li>payment_preferences - incoming payment acceptance</li>
 *     <li>payment_ignored - ignored-player relationships</li>
 *     <li>payment_source - preferred payment account</li>
 * </ul>
 *
 * <p>Except during schema initialization, operations use a
 * connection supplied by the caller. This allows preference
 * changes and monetary transactions to share transaction boundaries.</p>
 *
 * <p>This repository does not independently enforce payment policies
 * or acquire player account locks. Those responsibilities belong
 * to the calling repository or service.</p>
 */
final class PaymentPreferenceRepository {

    private final DatabaseService database;

    /**
     * Constructs the payment preference repository.
     *
     * @param database the database service used for schema initialization
     */
    PaymentPreferenceRepository(DatabaseService database) {
        this.database = database;
    }

    /**
     * Creates the required payment preference tables if absent.
     *
     * <p>Remote databases use the InnoDB storage engine to support
     * transactional preference updates.</p>
     *
     * <p>Existing preference records are preserved. This method
     * does not migrate existing table definitions.</p>
     *
     * @throws SQLException if schema initialization fails
     */
    void initialize() throws SQLException {
        database.execute(connection -> {
            String engine = database.getType().isRemote() ? " ENGINE=InnoDB" : "";

            try (var statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS payment_preferences (
                            player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                            accepts_payments SMALLINT NOT NULL
                                CHECK (accepts_payments IN (0, 1))
                        )
                        """ + engine);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS payment_ignored (
                            owner_uuid VARCHAR(36) NOT NULL,
                            ignored_uuid VARCHAR(36) NOT NULL,
                            PRIMARY KEY (owner_uuid, ignored_uuid)
                        )
                        """ + engine);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS payment_source (
                            player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                            account_type VARCHAR(16) NOT NULL
                                CHECK (
                                    account_type IN (
                                        'WALLET',
                                        'CHECKING',
                                        'SAVINGS'
                                    )
                                )
                        )
                        """ + engine);
            }

            return null;
        });
    }

    /**
     * Retrieves a player's stored incoming payment preference.
     *
     * <p>The supplied default is returned when the player has not
     * explicitly configured a preference.</p>
     *
     * <p>This method does not evaluate whether incoming payment
     * preferences are enforced by server policy.</p>
     *
     * @param connection   the managed database connection
     * @param playerId     the player's unique identifier
     * @param defaultValue the default preference when no record exists
     * @return the stored or default acceptance preference
     * @throws SQLException if the database operation fails
     */
    boolean acceptsPayments(Connection connection, UUID playerId, boolean defaultValue) throws SQLException {
        String sql = """
                SELECT accepts_payments
                FROM payment_preferences
                WHERE player_uuid = ?
                """;

        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());

            try (var result = statement.executeQuery()) {
                return result.next() ? result.getInt("accepts_payments") == 1 : defaultValue;
            }
        }
    }

    /**
     * Persists a player's incoming payment preference.
     *
     * <p>The existing record is replaced using a delete followed
     * by an insert for compatibility across supported databases.</p>
     *
     * <p>Both statements must execute within the same transaction
     * while holding the player's account lock.</p>
     *
     * @param connection      the managed database connection
     * @param playerId        the player's unique identifier
     * @param acceptsPayments the preference to persist
     * @throws SQLException if the database operation fails
     */
    void setAcceptsPayments(Connection connection, UUID playerId, boolean acceptsPayments) throws SQLException {
        try (var statement = connection.prepareStatement("""
                DELETE FROM payment_preferences
                WHERE player_uuid = ?
                """)) {

            statement.setString(1, playerId.toString());
            statement.executeUpdate();
        }

        try (var statement = connection.prepareStatement("""
                INSERT INTO payment_preferences (
                    player_uuid,
                    accepts_payments
                ) VALUES (?, ?)
                """)) {

            statement.setString(1, playerId.toString());
            statement.setInt(2, acceptsPayments ? 1 : 0);

            statement.executeUpdate();
        }
    }

    /**
     * Checks whether an ignored-player relationship exists
     * between two players in either direction.
     *
     * <p>Although ignore relationships are stored directionally,
     * their enforcement prevents payments in both directions.</p>
     *
     * <p>The caller determines whether ignore-list enforcement
     * is enabled by the payment policy.</p>
     *
     * @param connection the managed database connection
     * @param senderId   the sender's unique identifier
     * @param receiverId the recipient's unique identifier
     * @return true if either player has ignored the other
     * @throws SQLException if the database operation fails
     */
    boolean isPaymentBlocked(Connection connection, UUID senderId, UUID receiverId) throws SQLException {
        String sql = """
                SELECT 1
                FROM payment_ignored
                WHERE
                    (owner_uuid = ? AND ignored_uuid = ?)
                    OR
                    (owner_uuid = ? AND ignored_uuid = ?)
                LIMIT 1
                """;

        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, senderId.toString());
            statement.setString(2, receiverId.toString());
            statement.setString(3, receiverId.toString());
            statement.setString(4, senderId.toString());

            try (var result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    /**
     * Adds or removes a directional ignored-player relationship.
     *
     * <p>Any existing relationship is deleted before optionally
     * inserting the requested relationship. Repeating the same
     * operation produces the same final preference state.</p>
     *
     * <p>The caller must hold the owner's account lock and execute
     * this operation within a managed transaction.</p>
     *
     * @param connection the managed database connection
     * @param ownerId    the ignore list owner's unique identifier
     * @param targetId   the affected player's unique identifier
     * @param ignored    true to ignore the player, false to remove the entry
     * @throws SQLException if the database operation fails
     */
    void setIgnored(Connection connection, UUID ownerId, UUID targetId, boolean ignored) throws SQLException {
        try (var statement = connection.prepareStatement("""
                DELETE FROM payment_ignored
                WHERE owner_uuid = ?
                  AND ignored_uuid = ?
                """)) {

            statement.setString(1, ownerId.toString());
            statement.setString(2, targetId.toString());

            statement.executeUpdate();
        }

        if (!ignored) {
            return;
        }

        try (var statement = connection.prepareStatement("""
                INSERT INTO payment_ignored (
                    owner_uuid,
                    ignored_uuid
                ) VALUES (?, ?)
                """)) {

            statement.setString(1, ownerId.toString());
            statement.setString(2, targetId.toString());

            statement.executeUpdate();
        }
    }

    /**
     * Retrieves the players explicitly ignored by the account owner.
     *
     * <p>This method returns outgoing ignore relationships only.
     * Players who have ignored the owner are not included unless
     * the owner has also ignored them.</p>
     *
     * @param connection the managed database connection
     * @param playerId   the ignore list owner's unique identifier
     * @return an immutable list ordered by stored UUID
     * @throws SQLException if the database operation fails
     */
    List<UUID> getIgnoredPlayers(Connection connection, UUID playerId) throws SQLException {
        String sql = """
                SELECT ignored_uuid
                FROM payment_ignored
                WHERE owner_uuid = ?
                ORDER BY ignored_uuid
                """;

        List<UUID> players = new ArrayList<>();

        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());

            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    players.add(UUID.fromString(result.getString("ignored_uuid")));
                }
            }
        }

        return List.copyOf(players);
    }

    /**
     * Retrieves a player's explicitly selected payment account.
     *
     * <p>The stored selection is returned without evaluating whether
     * the account type is currently enabled or permitted by policy.</p>
     *
     * <p>The caller must hold the player's account lock when
     * resolving preferences for a monetary transaction.</p>
     *
     * @param connection the managed database connection
     * @param playerId   the player's unique identifier
     * @return the stored account type, or null if no preference exists
     * @throws SQLException if the database operation fails
     */
    AccountType getPaymentAccount(Connection connection, UUID playerId) throws SQLException {
        String sql = """
                SELECT account_type
                FROM payment_source
                WHERE player_uuid = ?
                """;

        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerId.toString());

            try (var result = statement.executeQuery()) {
                return result.next() ? AccountType.valueOf(result.getString("account_type")) : null;
            }
        }
    }

    /**
     * Persists a player's explicitly selected payment account.
     *
     * <p>The existing selection is replaced using a delete followed
     * by an insert within the caller's transaction.</p>
     *
     * <p>The caller must validate account eligibility and acquire
     * the player's account lock before invoking this method.</p>
     *
     * <p>Changing this preference does not modify account balances,
     * incoming payment acceptance, or ignored-player relationships.</p>
     *
     * @param connection the managed database connection
     * @param playerId   the player's unique identifier
     * @param type       the account type to persist
     * @throws SQLException if the database operation fails
     */
    void setPaymentAccount(Connection connection, UUID playerId, AccountType type) throws SQLException {
        try (var statement = connection.prepareStatement("""
                DELETE FROM payment_source
                WHERE player_uuid = ?
                """)) {

            statement.setString(1, playerId.toString());
            statement.executeUpdate();
        }
        try (var statement = connection.prepareStatement("""
                INSERT INTO payment_source (
                    player_uuid,
                    account_type
                ) VALUES (?, ?)
                """)) {

            statement.setString(1, playerId.toString());
            statement.setString(2, type.name());
            statement.executeUpdate();
        }
    }
}