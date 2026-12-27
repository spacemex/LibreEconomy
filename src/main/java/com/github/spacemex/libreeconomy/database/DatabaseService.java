package com.github.spacemex.libreeconomy.database;

import com.github.spacemex.libreeconomy.config.StorageConfig;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.mariadb.jdbc.MariaDbDataSource;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.*;
import java.util.function.Predicate;

public final class DatabaseService implements AutoCloseable {

    private final DatabaseType type;
    private final HikariDataSource dataSource;
    private final ExecutorService executor;

    /**
     * Initializes the database connection pool and
     * asynchronous database executor.
     *
     * @param dataFolder directory containing local database files
     * @param config     validated database configuration
     */
    public DatabaseService(File dataFolder, StorageConfig config) throws SQLException {
        this.type = config.type();

        HikariConfig hikari = new HikariConfig();

        hikari.setPoolName("LibreEconomy-Database");
        hikari.setConnectionTimeout(5000);
        hikari.setValidationTimeout(3000);
        hikari.setInitializationFailTimeout(5000);

        if (type == DatabaseType.SQLITE) {
            File databaseFile = new File(dataFolder, "libre_economy.db");

            SQLiteConfig sqliteConfig = new SQLiteConfig();

            sqliteConfig.setBusyTimeout(5000);
            sqliteConfig.enforceForeignKeys(true);
            sqliteConfig.setJournalMode(SQLiteConfig.JournalMode.WAL);

            SQLiteDataSource sqlite = new SQLiteDataSource(sqliteConfig);

            sqlite.setUrl("jdbc:sqlite:" + databaseFile.getAbsolutePath());

            hikari.setDataSource(sqlite);
            hikari.setMaximumPoolSize(1);
            hikari.setMinimumIdle(1);

        } else {
            hikari.setDataSource(new MariaDbDataSource(config.url()));

            hikari.setUsername(config.username());
            hikari.setPassword(config.password());
            hikari.setMaximumPoolSize(config.poolSize());
            hikari.setMinimumIdle(1);
        }

        this.dataSource = new HikariDataSource(hikari);
        this.executor = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "LibreEconomy-Database-Worker"));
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
