package com.github.spacemex.libreeconomy.database;

public enum DatabaseType {
    SQLITE,
    MYSQL,
    MARIADB;

    public boolean isRemote() {
        return this != SQLITE;
    }
}
