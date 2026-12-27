# Installation

This guide explains how to install, configure, update, and
troubleshoot LibreEconomy on a Minecraft server.

## Requirements

| Requirement | Value |
|-------------|-------|
| Minecraft | 26.1 |
| Server API | Spigot |
| Java | 25 or newer |
| Required plugins | None |
| External database | Optional |

LibreEconomy is compiled against the Spigot 26.1 API.

Compatibility with other server implementations and Minecraft
versions should be verified before production use.

### Optional Dependencies

| Plugin | Purpose |
|--------|---------|
| Vault | Compatibility with Vault-based economy plugins |
| PlaceholderAPI | Economy placeholders for other plugins |

Neither integration is required for LibreEconomy's native economy,
banking, payment commands, or developer API.

### Runtime Libraries

LibreEconomy declares the following runtime libraries through
its plugin descriptor:

- HikariCP
- SQLite JDBC
- MariaDB JDBC

The server must be able to resolve these dependencies when they
are not already available locally.

## Building from Source

Building requires a Java 25 JDK and access to the configured
dependency repositories.

Clone or obtain the project source before running the build.

### Windows

```powershell
.\gradlew.bat clean build
```

### Linux and macOS

```bash
./gradlew clean build
```

If necessary, grant execution permission to the Gradle wrapper:

```bash
chmod +x gradlew
```

Build artifacts are generated in `build/libs/`.

For version 1.0-Release targeting Minecraft 26.1, the expected
plugin artifact is:

`LibreEconomy-1.0-Release+26.1.jar`

Do not install the sources JAR on your Minecraft server.

## First Installation

1. Stop the Minecraft server.
2. Place the LibreEconomy plugin JAR in the `plugins/` directory.
3. Optionally install Vault or PlaceholderAPI.
4. Start the server.
5. Confirm that LibreEconomy initializes successfully.
6. Stop the server before editing its configuration.
7. Customize the generated configuration files.
8. Start the server again.

SQLite is enabled by default and requires no external database.

## Generated Files

The default plugin data directory is:

```text
plugins/
└── LibreEconomy/
    ├── config.yml
    ├── messages.yml
    ├── guis.yml
    └── libre_economy.db
```

The database file is generated when SQLite storage is selected.

SQLite may also create temporary journal, WAL, or shared-memory
files alongside the database.

| File | Description |
|------|-------------|
| `config.yml` | Economy and plugin settings |
| `messages.yml` | Customizable messages |
| `guis.yml` | Banking inventory layouts |
| `libre_economy.db` | Local economy database |

## Initial Verification

Join the server and execute:

```text
/balance
/bank
/bank balance
/pay settings
```

With the default configuration, newly created accounts receive
a wallet balance of 500.00. Checking and savings balances
initially start at zero.

Existing economy accounts retain their stored balances.

### Verify Banking

Execute the following commands using an account with
sufficient funds:

```text
/bank deposit savings 100.00
/bank balance
/bank withdraw savings 50.00
/bank history
```

These operations should transfer funds between the wallet
and savings account without directly creating new funds.

Applicable debt recovery rules may affect wallet credits
when outstanding checking debt exists.

## Configuring Vault

Install a compatible Vault version and ensure the following
setting is enabled:

```yaml
Integrations:
  Vault:
    enabled: true
```

Restart the server.

LibreEconomy registers a Vault economy provider only when
another provider is not already registered.

If another provider is detected, LibreEconomy skips Vault
registration. Native LibreEconomy functionality remains active.

Vault-compatible plugins access the player's wallet, not
personal checking or savings balances.

Named Vault bank accounts are not implemented.

## Configuring PlaceholderAPI

Install a compatible PlaceholderAPI version and enable:

```yaml
Integrations:
  PlaceholderAPI:
    enabled: true
```

Restart the server.

LibreEconomy registers its internal expansion automatically.
No separate expansion download is required.

Example placeholder:

```text
%libreeconomy_wallet_formatted%
```

Player placeholders may temporarily return `N/A` while
their account snapshots are being loaded.

## Using an External Database

LibreEconomy supports MySQL and MariaDB storage.

Before enabling remote storage:

1. Create an empty database.
2. Create a dedicated database user.
3. Grant the user the permissions needed to create the plugin
   tables and indexes and read, insert, update, and delete data.
4. Configure the connection settings in `config.yml`.
5. Restart the server.

See [Configuration](CONFIGURATION.md) for connection settings.

Changing storage backends does not automatically migrate
existing balances or transaction history.

## Updating LibreEconomy

1. Stop the server completely.
2. Back up the plugin data directory.
3. Back up the external database, if applicable.
4. Review the release changelog.
5. Replace the existing plugin JAR.
6. Compare customized configuration files with the new defaults.
7. Start the server.
8. Verify account balances, transactions, and integrations.

Do not delete the database during a normal plugin update.

### Configuration Updates

Existing customized files are not automatically overwritten.

Missing message entries can inherit bundled message defaults.

GUI layouts do not automatically merge with bundled defaults.
New or changed GUI definitions may need to be added manually.

Automatic database schema migration is not currently provided.

## Backups

Economy transactions are persisted directly to the database.

For SQLite, the simplest reliable backup procedure is to stop
the server and copy the plugin data directory.

Do not copy only the main database file while SQLite is actively
using write-ahead logging.

For MySQL and MariaDB, use an appropriate database backup tool
and retain a separate backup of the plugin configuration.

## Troubleshooting

### Plugin Fails to Enable

Check the server console for:

- Unsupported Java versions.
- Missing runtime dependencies.
- Invalid configuration values.
- Database initialization failures.
- Incorrect connection credentials.
- Incompatible server API versions.

### Banking GUI Is Unavailable

Check `guis.yml` for:

- Invalid materials.
- Invalid inventory sizes.
- Duplicate inventory slots.
- Unsupported menu actions.
- Invalid preset transfer amounts.
- Missing required configuration sections.

Text-based banking commands remain available when GUI
initialization fails.

### Vault Uses Another Economy Provider

Check whether another economy plugin has registered a
Vault provider.

LibreEconomy does not replace an existing provider.

### Placeholders Display N/A

Possible causes include:

- Account data is still loading.
- The player does not have an economy account.
- Cached data has expired.
- A database refresh failed.
- Payment preference data is unavailable.
- The snapshot cache cannot allocate another entry.

Check the server console for refresh errors.

### Savings Interest Is Not Being Awarded

Verify that:

- Savings accounts are enabled.
- Savings interest is enabled.
- The player meets the minimum savings balance.
- The configured interest interval has elapsed.
- The player satisfies permission requirements.
- Online-only restrictions are satisfied.
- Outstanding debt does not prevent savings credits.

When offline interest requires permissions, an offline permission
resolver must be available to verify an offline player's eligibility.

## Related Documentation

- [Configuration](CONFIGURATION.md)
- [Commands](COMMANDS.md)
- [Permissions](PERMISSIONS.md)
- [Project README](../README.md)