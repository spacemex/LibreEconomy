package com.github.spacemex.libreeconomy.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.plugin.java.JavaPlugin;
import org.mariadb.jdbc.MariaDbDataSource;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.function.Predicate;

public final class DatabaseService implements AutoCloseable {

    private final DatabaseType type;
    private final HikariDataSource dataSource;
    private final ExecutorService executor;

    public DatabaseService(JavaPlugin plugin) throws SQLException {
        var config = plugin.getConfig();

        this.type = DatabaseType.valueOf(config.getString("Storage.type", "SQLITE").trim().toUpperCase(Locale.ROOT));

        HikariConfig hikari = new HikariConfig();

        hikari.setPoolName("LibreEconomy-Database");
        hikari.setConnectionTimeout(5000);
        hikari.setValidationTimeout(3000);
        hikari.setInitializationFailTimeout(5000);

        if (type == DatabaseType.SQLITE) {
            File databaseFile = new File(plugin.getDataFolder(), "libre_economy.db");

            SQLiteConfig sqLiteConfig = new SQLiteConfig();

            sqLiteConfig.setBusyTimeout(5000);
            sqLiteConfig.enforceForeignKeys(true);
            sqLiteConfig.setJournalMode(SQLiteConfig.JournalMode.WAL);

            SQLiteDataSource sqlite = new SQLiteDataSource(sqLiteConfig);

            sqlite.setUrl("jdbc:sqlite:" + databaseFile.getAbsolutePath());

            hikari.setDataSource(sqlite);
            hikari.setMaximumPoolSize(1);
            hikari.setMinimumIdle(1);
        } else {
            String url = config.getString("Storage.mysql.url");

            if (url == null || url.isBlank()) {
                throw new IllegalArgumentException("Missing remote database URL");
            }

            hikari.setDataSource(new MariaDbDataSource(url));
            hikari.setUsername(config.getString("Storage.mysql.username"));
            hikari.setPassword(config.getString("Storage.mysql.password"));
            hikari.setMaximumPoolSize(Math.max(1, config.getInt("Storage.mysql.pool-size", 4)));
            hikari.setMinimumIdle(1);
        }

        this.dataSource = new HikariDataSource(hikari);
        this.executor = Executors.newSingleThreadExecutor(r -> new Thread(r, "LibreEconomy-Database-Worker"));
    }

    public DatabaseType getType() {
        return type;
    }

    public <T> T execute(Task<T> task) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            return task.execute(connection);
        }
    }

    public <T> CompletableFuture<T> executeAsync(Task<T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return execute(task);
            } catch (SQLException e) {
                throw new CompletionException(e);
            }
        }, executor);
    }

    public boolean isClosed() {
        return dataSource.isClosed();
    }

    @Override
    public void close() throws Exception {
        executor.shutdown();

        try {
            if (!executor.awaitTermination(15, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        } finally {
            dataSource.close();
        }
    }

    public <T> T transaction(Task<T> task, Predicate<? super T> shouldCommit) throws SQLException {
        return execute(connection -> runTransaction(connection, task, shouldCommit));
    }

    public <T> CompletableFuture<T> transactionAsync(Task<T> task, Predicate<? super T> shouldCommit) {
        return executeAsync(connection -> runTransaction(connection, task, shouldCommit));
    }

    private <T> T runTransaction(Connection connection, Task<T> task, Predicate<? super T> shouldCommit) throws SQLException {
        connection.setAutoCommit(false);

        try {
            T result = task.execute(connection);

            if (shouldCommit.test(result)) {
                connection.commit();
            } else {
                connection.rollback();
            }

            return result;

        } catch (SQLException | RuntimeException | Error e) {
            try {
                connection.rollback();
            } catch (SQLException rollbackException) {
                e.addSuppressed(rollbackException);
            }

            throw e;
        }
    }
}
