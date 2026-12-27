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
 *
 * <p>Instances may contain sensitive database credentials
 * and should not be exposed through public interfaces.</p>
 *
 * @param type     the configured database backend
 * @param url      the remote JDBC connection URL
 * @param username the remote database username
 * @param password the remote database password
 * @param poolSize the maximum number of pooled connections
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

    /**
     * Loads database connection settings from the plugin configuration.
     *
     * <p>SQLite uses a single pooled connection. Remote databases
     * use the configured pool size, with a minimum of one connection.</p>
     *
     * @param config the plugin configuration
     * @return the validated storage configuration
     * @throws IllegalArgumentException if storage settings are invalid
     */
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
     * Returns a diagnostic representation that excludes
     * connection URLs and database credentials.
     *
     * @return a credential-free configuration summary
     */
    @Override
    public @NonNull String toString() {
        return "StorageConfig[type=" + type + ", poolSize=" + poolSize + "]";
    }
}