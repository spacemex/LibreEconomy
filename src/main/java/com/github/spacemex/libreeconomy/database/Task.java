package com.github.spacemex.libreeconomy.database;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Represents an operation executed using a database connection.
 *
 * <p>The supplied connection is managed by the caller.
 * Implementations must not close the connection or retain
 * it beyond the execution of the task.</p>
 *
 * <p>When executed inside a managed transaction, implementations
 * must not independently commit, roll back, or change the
 * connection's transaction settings.</p>
 *
 * <p>Statements and result sets created by the task remain
 * the responsibility of the task implementation.</p>
 *
 * @param <T> the result type produced by the operation
 * @see DatabaseService
 */
@FunctionalInterface
public interface Task<T> {

    /**
     * Executes the database operation.
     *
     * @param connection the managed database connection
     * @return the operation result
     * @throws SQLException if the database operation fails
     */
    T execute(Connection connection) throws SQLException;
}