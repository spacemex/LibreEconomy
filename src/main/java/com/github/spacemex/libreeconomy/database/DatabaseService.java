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
            hikari.setTransactionIsolation("TRANSACTION_REPEATABLE_READ");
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
     * <p>New synchronous operations are rejected after database
     * shutdown begins.</p>
     *
     * @param task the database operation
     * @param <T>  the result type
     * @return the operation result
     * @throws SQLException if the database is shutting down
     *                      or the operation fails
     */
    public <T> T execute(Task<T> task) throws SQLException {
        if (isClosed()) {
            throw new SQLException("Database service is shutting down or closed.");
        }

        return executeTask(task);
    }

    /**
     * Submits a database task to the dedicated database executor.
     *
     * <p>Execution failures, rejected submissions, and operations
     * abandoned during executor shutdown complete the returned
     * future exceptionally.</p>
     *
     * <p>Completion callbacks are not guaranteed to execute on
     * the Minecraft server thread.</p>
     *
     * @param task the database operation
     * @param <T>  the result type
     * @return a future containing the operation result
     */
    public <T> CompletableFuture<T> executeAsync(Task<T> task) {
        var operation = new DatabaseOperation<>(task);

        try {
            executor.execute(operation);
        } catch (RejectedExecutionException e) {
            operation.reject(e);
        }

        return operation.future;
    }

    /**
     * Determines whether the database service is unavailable
     * for new operations.
     *
     * @return true if executor shutdown has begun or the
     *         underlying connection pool is closed
     */
    public boolean isClosed() {
        return executor.isShutdown() || dataSource.isClosed();
    }

    /**
     * Shuts down the database executor and closes the connection pool.
     *
     * <p>Allows queued and running operations up to fifteen seconds
     * to complete before requesting immediate executor shutdown.</p>
     *
     * <p>Operations abandoned before execution are completed
     * exceptionally. Running operations remain responsible for
     * reporting their actual execution outcome.</p>
     *
     * <p>The connection pool is closed regardless of the executor's
     * termination outcome.</p>
     *
     * @throws Exception if resource cleanup fails
     */
    @Override
    public void close() throws Exception {
        executor.shutdown();

        boolean interrupted = false;

        try {
            if (!executor.awaitTermination(15, TimeUnit.SECONDS)) {
                stopExecutorNow();
            }
        } catch (InterruptedException e) {
            interrupted = true;

            stopExecutorNow();
        } finally {
            try {
                dataSource.close();
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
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
     * <p>Execution failures and rejected submissions complete
     * the returned future exceptionally.</p>
     *
     * @param task         the transactional operation
     * @param shouldCommit predicate determining whether to commit
     * @param <T>          the result type
     * @return a future containing the transaction result
     * @see #transaction(Task, Predicate)
     */
    public <T> CompletableFuture<T> transactionAsync(Task<T> task, Predicate<? super T> shouldCommit) {
        return executeAsync(connection -> runTransaction(connection, task, shouldCommit));
    }

    /**
     * Requests immediate executor shutdown and rejects operations
     * that have not started executing.
     *
     * <p>Running operations retain responsibility for completing
     * their own futures because their transaction outcomes
     * may not yet be known.</p>
     */
    private void stopExecutorNow() {
        var abandoned = executor.shutdownNow();

        for (Runnable runnable : abandoned) {
            if (runnable instanceof DatabaseOperation<?> operation) {
                operation.reject(new RejectedExecutionException(
                        "Database operation abandoned during shutdown."
                ));
            }
        }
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

    /**
     * Associates a queued database operation with its completion future.
     *
     * <p>Allows operations removed from the executor during shutdown
     * to be completed exceptionally without executing their SQL tasks.</p>
     *
     * @param <T> the operation result type
     */
    private final class DatabaseOperation<T> implements Runnable {

        private final Task<T> task;
        private final CompletableFuture<T> future;

        private DatabaseOperation(Task<T> task) {
            this.task = task;
            this.future = new CompletableFuture<>();
        }

        @Override
        public void run() {
            if (future.isDone()) {
                return;
            }

            try {
                future.complete(executeTask(task));
            } catch (Throwable error) {
                future.completeExceptionally(error);
            }
        }

        /**
         * Completes an operation exceptionally when it cannot be executed.
         *
         * @param error the reason execution was rejected
         */
        private void reject(Throwable error) {
            future.completeExceptionally(error);
        }
    }

    /**
     * Executes a database operation using a pooled connection.
     *
     * <p>Previously accepted asynchronous operations may continue
     * using this method during graceful executor shutdown.</p>
     *
     * @param task the database operation
     * @param <T>  the result type
     * @return the operation result
     * @throws SQLException if the database operation fails
     */
    private <T> T executeTask(Task<T> task) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            return task.execute(connection);
        }
    }
}
