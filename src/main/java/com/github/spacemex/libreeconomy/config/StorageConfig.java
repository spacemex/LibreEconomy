package com.github.spacemex.libreeconomy.config;

import com.github.spacemex.libreeconomy.database.DatabaseType;
import org.bukkit.configuration.file.FileConfiguration;
import org.jspecify.annotations.NonNull;

import java.util.Locale;
import java.util.Objects;

/**
 * Immutable database connection settings.
 *
 * <p>Remote connection settings are ignored when
 * SQLite is selected.</p>
 */
public record StorageConfig(DatabaseType type, String url, String username, String password, int poolSize) {

    public StorageConfig {
        Objects.requireNonNull(type);

        if (type.isRemote() && (url == null || url.isBlank())) {
            throw new IllegalArgumentException("Missing remote database URL.");
        }

        if (poolSize < 1) {
            throw new IllegalArgumentException("Database pool size must be positive.");
        }
    }

    public static StorageConfig load(FileConfiguration config) {
        DatabaseType type;

        try {
            type = DatabaseType.valueOf(config.getString("Storage.type", "SQLITE").trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid database type at Storage.type", e);
        }

        if (type == DatabaseType.SQLITE) {
            return new StorageConfig(type, null, null, null, 1);
        }

        return new StorageConfig(type, config.getString("Storage.mysql.url"), config.getString("Storage.mysql.username"), config.getString("Storage.mysql.password"), Math.max(1, config.getInt("Storage.mysql.pool-size", 4)));
    }

    /**
     * Prevents connection credentials from being
     * accidentally exposed in diagnostic logs.
     */
    @Override
    public @NonNull String toString() {
        return "StorageConfig[type=" + type + ", poolSize=" + poolSize + "]";
    }
}