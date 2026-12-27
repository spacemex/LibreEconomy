package com.github.spacemex.libreeconomy.repository;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.database.DatabaseService;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class PaymentPreferenceRepository {

    private final DatabaseService database;

    PaymentPreferenceRepository(DatabaseService database) {
        this.database = database;
    }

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
     * Reads the explicitly selected account, or null if unset.
     * <p>
     * The caller must hold the player's account lock when
     * resolving preferences for a monetary transaction.
     */
    AccountType getPaymentAccount(
            Connection connection,
            UUID playerId
    ) throws SQLException {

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