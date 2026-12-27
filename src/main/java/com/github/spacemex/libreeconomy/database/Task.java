package com.github.spacemex.libreeconomy.database;

import java.sql.Connection;
import java.sql.SQLException;

@FunctionalInterface
public interface Task<T> {

    T execute(Connection connection) throws SQLException;
}
