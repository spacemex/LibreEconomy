package com.github.spacemex.libreeconomy.database;

/**
 * Supported database storage backends.
 */
public enum DatabaseType {

    /**
     * Local file-based SQLite database.
     */
    SQLITE,

    /**
     * Remote MySQL database.
     */
    MYSQL,

    /**
     * Remote MariaDB database.
     */
    MARIADB;

    /**
     * Determines whether this backend uses remote database configuration.
     *
     * @return true for MySQL or MariaDB
     */
    public boolean isRemote() {
        return this != SQLITE;
    }
}