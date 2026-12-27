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

/**
 * Manages database connections, asynchronous execution,
 * and transactional database operations.
 *
 * <p>Connections are obtained from a HikariCP connection pool.
 * SQLite uses a single pooled connection, while remote databases
 * use the configured connection pool size.</p>
 *
 * <p>Asynchronous tasks are executed using a dedicated single-threaded
 * executor. Synchronous operations execute on the calling thread
 * and are not serialized by that executor.</p>
 *
 * <p>Instances must be closed during plugin shutdown to release
 * database connections and terminate the executor.</p>
 */
public final class DatabaseService implements AutoCloseable {

    private final DatabaseType type;
    private final HikariDataSource dataSource;
    private final ExecutorService executor;

    /**
     * Initializes the database connection pool and asynchronous executor.
     *
     * <p>SQLite uses write-ahead logging, foreign key enforcement,
     * and a configured busy timeout.</p>
     *
     * <p>MySQL and MariaDB connections use the MariaDB JDBC driver
     * and the supplied remote connection settings.</p>
     *
     * @param dataFolder directory containing local database files
     * @param config     validated database configuration
     * @throws SQLException if database connection settings cannot be initialized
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

    /**
     * Returns the configured database backend.
     *
     * @return the active database type
     */
    public DatabaseType getType() {
        return type;
    }

    /**
     * Executes a database task synchronously using a pooled connection.
     *
     * <p>The connection is automatically released when execution
     * completes, including when the task throws an exception.</p>
     *
     * <p>This method does not establish an explicit transaction boundary.
     * Use {@link #transaction(Task, Predicate)} when multiple operations
     * must commit or roll back together.</p>
     *
     * @param task the database operation
     * @param <T>  the result type
     * @return the operation result
     * @throws SQLException if the database operation fails
     */
    public <T> T execute(Task<T> task) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            return task.execute(connection);
        }
    }

    /**
     * Submits a database task to the dedicated database executor.
     *
     * <p>SQL failures complete the returned future exceptionally,
     * with the original exception retained as the cause.</p>
     *
     * <p>Completion callbacks are not guaranteed to execute on
     * the Minecraft server thread.</p>
     *
     * @param task the database operation
     * @param <T>  the result type
     * @return a future containing the operation result
     * @throws RejectedExecutionException if the executor rejects submission
     */
    public <T> CompletableFuture<T> executeAsync(Task<T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return execute(task);
            } catch (SQLException e) {
                throw new CompletionException(e);
            }
        }, executor);
    }

    /**
     * Determines whether the underlying connection pool is closed.
     *
     * @return true if the data source has been closed
     */
    public boolean isClosed() {
        return dataSource.isClosed();
    }

    /**
     * Shuts down the database executor and closes the connection pool.
     *
     * <p>Allows queued and running tasks up to 15 seconds to complete
     * before requesting immediate executor shutdown.</p>
     *
     * <p>If shutdown is interrupted, the executor is interrupted and
     * the calling thread's interrupted status is restored.</p>
     *
     * <p>The connection pool is closed regardless of the executor's
     * termination outcome.</p>
     *
     * @throws Exception if resource cleanup fails
     */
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

    /**
     * Executes a database task within a managed SQL transaction.
     *
     * <p>The supplied predicate determines whether the transaction
     * is committed or rolled back based on the task's result.</p>
     *
     * <p>Exceptions encountered during execution trigger an attempted
     * rollback before being propagated to the caller.</p>
     *
     * @param task         the transactional operation
     * @param shouldCommit predicate determining whether to commit
     * @param <T>          the result type
     * @return the operation result, including results that cause a rollback
     * @throws SQLException if the database operation fails
     */
    public <T> T transaction(Task<T> task, Predicate<? super T> shouldCommit) throws SQLException {
        return execute(connection -> runTransaction(connection, task, shouldCommit));
    }

    /**
     * Asynchronously executes a managed SQL transaction.
     *
     * <p>The operation uses the same commit and rollback rules as
     * the synchronous transaction method.</p>
     *
     * @param task         the transactional operation
     * @param shouldCommit predicate determining whether to commit
     * @param <T>          the result type
     * @return a future containing the transaction result
     * @throws RejectedExecutionException if the executor rejects submission
     * @see #transaction(Task, Predicate)
     */
    public <T> CompletableFuture<T> transactionAsync(Task<T> task, Predicate<? super T> shouldCommit) {
        return executeAsync(connection -> runTransaction(connection, task, shouldCommit));
    }

    /**
     * Manages the transaction lifecycle on the supplied connection.
     *
     * <p>Disables automatic commits, executes the task, and evaluates
     * the commit predicate. A rejected result triggers a rollback.</p>
     *
     * <p>If execution, predicate evaluation, or transaction completion
     * fails, a rollback is attempted. Any SQL exception raised during
     * that rollback is attached to the original failure as a
     * suppressed exception.</p>
     *
     * <p>Connection release remains the responsibility of the caller.</p>
     */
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
