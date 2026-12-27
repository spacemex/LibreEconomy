# Database Storage

LibreEconomy uses persistent SQL storage for player accounts,
transaction history, interest scheduling, and payment preferences.

All monetary changes are persisted directly through database
transactions rather than periodic balance autosaving.

## Supported Databases

| Backend | Storage Type | External Server Required |
|---------|--------------|--------------------------|
| SQLite | Local file | No |
| MySQL | Remote SQL database | Yes |
| MariaDB | Remote SQL database | Yes |

SQLite is the default storage backend.

## SQLite Setup

SQLite requires no external database installation.

Configure the following:

```yaml
Storage:
  type: SQLITE
```

The database is created automatically at:

`plugins/LibreEconomy/libre_economy.db`

SQLite uses:

- One pooled database connection.
- Write-ahead logging.
- Foreign key enforcement.
- A five-second busy timeout.

Do not manually delete SQLite journal, WAL, or shared-memory
files while the database is open.

## Remote Database Setup

LibreEconomy supports MySQL and MariaDB through the
MariaDB JDBC driver.

### Example Configuration

```yaml
Storage:
  type: MARIADB
  mysql:
    url: "jdbc:mariadb://localhost:3306/libreeconomy"
    username: "libreeconomy"
    password: "replace-with-your-password"
    pool-size: 4
```

The supplied credentials are examples.

Replace them with the credentials provided by your
database administrator or hosting provider.

The `mysql` configuration section is used for both
supported remote database types.

### Database Preparation

The database must exist before LibreEconomy initializes.

For example, a database administrator may create a
dedicated database using:

```sql
CREATE DATABASE libreeconomy;
```

Use a dedicated database user rather than the database
administrator or root account.

The plugin requires permission to create its tables
and indexes and perform its normal data operations.

These include:

- CREATE
- INDEX
- SELECT
- INSERT
- UPDATE
- DELETE

Additional privileges may be required for future migrations.

LibreEconomy creates its required tables automatically.

### Connection Security

Protect database credentials and restrict access to
the database server.

Do not commit production credentials to source control.

Use encrypted database connections when supported by
your hosting environment.

Configure connection security according to the MariaDB
JDBC driver and database server requirements.

## Connection Pooling

LibreEconomy uses HikariCP to manage database connections.

| Setting | Value |
|---------|-------|
| Pool name | LibreEconomy-Database |
| SQLite maximum pool size | 1 |
| Default remote maximum pool size | 4 |
| Minimum idle connections | 1 |
| Connection timeout | 5000 milliseconds |
| Validation timeout | 3000 milliseconds |
| Initialization failure timeout | 5000 milliseconds |

The remote connection pool size can be configured using:

`Storage.mysql.pool-size`

SQLite always uses a single pooled connection.

Increasing the remote connection pool size does not
increase the number of asynchronous database workers.

### Transaction Isolation

MySQL and MariaDB connections explicitly use the
REPEATABLE READ transaction isolation level.

Financial mutations additionally acquire account locks
before evaluating and modifying account balances.

SQLite retains its native transaction isolation behavior.

Database locking reduces concurrency conflicts but does
not eliminate every possible deadlock or execution failure.

Failed financial operations should not be automatically
retried when their original commit outcome is uncertain.

## Asynchronous Execution

LibreEconomy uses a dedicated single-threaded executor
for asynchronous database operations.

This executor processes submitted tasks without requiring
the Minecraft server thread to wait for SQL results.

Synchronous API operations execute on their calling thread.

Consequently, synchronous database operations may run
concurrently with asynchronous database operations when
the selected backend permits multiple connections.

Database locking and transaction management remain
responsible for financial consistency.

## Monetary Representation

All stored monetary balances use signed integer values
representing minor currency units.

| Monetary Amount | Stored Value |
|-----------------|--------------|
| 0.01 | 1 |
| 1.00 | 100 |
| 500.00 | 50000 |
| -250.00 | -25000 |

Monetary values are stored using SQL BIGINT columns.

The supported currency scale is fixed at two decimal places.

Changing currency names or symbols does not modify
stored monetary values.

Wallet and savings balances are constrained to
non-negative values.

Checking balances may be negative to represent debt.

## Database Schema

LibreEconomy currently maintains six database tables.

| Table | Purpose |
|-------|---------|
| `player_balance` | Player account balances |
| `economy_transactions` | Financial audit ledger |
| `interest_schedule` | Persistent interest timestamps |
| `payment_preferences` | Incoming payment preferences |
| `payment_ignored` | Player payment ignore relationships |
| `payment_source` | Preferred payment account |

Remote tables use the InnoDB storage engine.

The following schema reference is provided for
administration and development purposes.

Do not manually modify these tables during normal operation.

## player_balance

Stores the three personal account balances belonging
to each player.

| Column | SQL Type | Description |
|--------|----------|-------------|
| `player_uuid` | VARCHAR(36) | Player identifier and primary key |
| `balance` | BIGINT | Wallet balance |
| `checking_balance` | BIGINT | Signed checking balance |
| `savings_balance` | BIGINT | Savings balance |

All balance columns default to zero.

The configured starting wallet balance is supplied
when creating an economy account.

Wallet and savings balances have non-negative constraints.

## economy_transactions

Stores individual financial ledger records.

### Transaction Identification

| Column | SQL Type | Description |
|--------|----------|-------------|
| `transaction_id` | VARCHAR(36) | Unique transaction identifier and primary key |
| `transaction_type` | VARCHAR(24) | Financial activity type |
| `amount` | BIGINT | Non-negative transaction amount |

### Source Account

| Column | SQL Type | Description |
|--------|----------|-------------|
| `source_uuid` | VARCHAR(36) | Source account owner |
| `source_account` | VARCHAR(16) | Source account type |
| `source_before` | BIGINT | Balance before the transaction |
| `source_after` | BIGINT | Balance after the transaction |

### Destination Account

| Column | SQL Type | Description |
|--------|----------|-------------|
| `destination_uuid` | VARCHAR(36) | Destination account owner |
| `destination_account` | VARCHAR(16) | Destination account type |
| `destination_before` | BIGINT | Balance before the transaction |
| `destination_after` | BIGINT | Balance after the transaction |

Source and destination columns are nullable.

Not every financial operation involves two accounts.

For example, an ordinary deposit has a destination
account change but no source account change.

### Audit Metadata

| Column | SQL Type | Description |
|--------|----------|-------------|
| `origin` | VARCHAR(16) | Transaction origin category |
| `initiator` | VARCHAR(128) | Initiating player, plugin, or system identifier |
| `reason` | VARCHAR(255) | Transaction description |
| `created_at` | BIGINT | Creation timestamp in Unix epoch milliseconds |

### Transaction Origins

Supported origin identifiers:

- `API`
- `VAULT`
- `PLAYER`
- `ADMIN`
- `SYSTEM`

Audit metadata is descriptive and does not independently
grant authorization.

### Transaction Indexes

The ledger defines the following indexes:

| Index | Columns |
|-------|---------|
| `idx_economy_tx_source` | source_uuid, created_at, transaction_id |
| `idx_economy_tx_destination` | destination_uuid, created_at, transaction_id |

These indexes support transaction history retrieval
for individual players.

History results are ordered by creation timestamp,
newest first, with transaction UUID as a secondary
ordering value.

Records created within the same millisecond are not
guaranteed to reflect their exact execution order.

## interest_schedule

Stores the most recent processed interest timestamp
for each initialized interest schedule.

| Column | SQL Type | Description |
|--------|----------|-------------|
| `player_uuid` | VARCHAR(36) | Player identifier and primary key |
| `last_processed_epoch` | BIGINT | Last processed timestamp in Unix epoch seconds |

Interest scheduling uses database-provided time.

This differs from transaction creation timestamps,
which are generated by the application.

Persistent scheduling prevents a normal server restart
from resetting every player's interest interval.

An account without a schedule receives an initial
timestamp without an immediate payout.

## payment_preferences

Stores explicitly selected incoming payment preferences.

| Column | SQL Type | Description |
|--------|----------|-------------|
| `player_uuid` | VARCHAR(36) | Player identifier and primary key |
| `accepts_payments` | SMALLINT | Incoming payment preference |

Supported acceptance values:

- `0` — Incoming payments disabled.
- `1` — Incoming payments enabled.

When no preference exists, the configured default is used.

The stored value may be ignored when individual incoming
payment preferences are disabled by server policy.

## payment_ignored

Stores player payment ignore relationships.

| Column | SQL Type | Description |
|--------|----------|-------------|
| `owner_uuid` | VARCHAR(36) | Ignore list owner |
| `ignored_uuid` | VARCHAR(36) | Ignored player |

The combination of both columns forms the primary key.

Ignore relationships are stored directionally.

However, voluntary payments are blocked in both directions
when either relationship exists and enforcement is enabled.

## payment_source

Stores an explicitly selected payment account.

| Column | SQL Type | Description |
|--------|----------|-------------|
| `player_uuid` | VARCHAR(36) | Player identifier and primary key |
| `account_type` | VARCHAR(16) | Preferred payment account |

Supported account values:

- `WALLET`
- `CHECKING`
- `SAVINGS`

The stored preference is evaluated against the current
server payment policy.

A disabled or otherwise unavailable preference may
fall back to another effective account.

## Transaction Management

Financial operations execute within managed SQL transactions.

Associated balance updates, fees, debt recovery, and
transaction records share the same database connection.

A successful operation commits its associated changes.

An unsuccessful business result causes the corresponding
monetary transaction to roll back.

Exceptions encountered during transactional execution
trigger an attempted rollback.

Interest scheduling and account retrieval operations
may use different commit predicates according to their
specific persistence requirements.

## Account Locking

LibreEconomy locks player accounts before coordinated
financial operations.

### SQLite

SQLite acquires its write transaction through a
no-operation account update before reading the
account's balances.

### MySQL and MariaDB

Remote databases use locking account queries with
SELECT FOR UPDATE.

### Multiple Accounts

When an operation involves two different players,
account locks are acquired in a consistent UUID order.

This reduces the likelihood of database deadlocks
during concurrent transfers.

It does not guarantee that database contention or
deadlocks can never occur.

## Transaction History and Retention

Transaction records are append-only through the current
repository implementation.

The plugin does not currently provide automatic
transaction retention or ledger pruning.

The transaction ledger will grow as financial operations
are performed.

Administrators should monitor database storage usage
and maintain appropriate backups.

Do not delete historical records without considering
audit and recovery requirements.

## Read-Only Database Inspection

Administrators may inspect balances using read-only SQL.

For example:

```sql
SELECT
    player_uuid,
    balance,
    checking_balance,
    savings_balance
FROM player_balance;
```

Inspect recent transaction records:

```sql
SELECT
    transaction_id,
    transaction_type,
    amount,
    origin,
    initiator,
    reason,
    created_at
FROM economy_transactions
ORDER BY created_at DESC, transaction_id DESC
LIMIT 20;
```

Monetary columns contain minor currency units.

Restrict access to account information and audit records.

These records may contain private player financial data.

## Manual Database Modification

Directly modifying account balances is not recommended.

Manual SQL updates bypass:

- Native economy validation.
- Account availability restrictions.
- Overdraft rules.
- Automatic debt recovery.
- Transaction audit recording.
- Application-level transaction coordination.

Use administrative commands or the native economy API
for ordinary balance management.

## Backup Procedures

### SQLite

The simplest recommended backup procedure is:

1. Stop the Minecraft server completely.
2. Copy the entire LibreEconomy data directory.
3. Store the backup in a separate secure location.
4. Verify that the backup contains the database and configuration.

Alternatively, use a SQLite-compatible online backup tool
that supports consistent database snapshots.

Copying only the active main database file may omit
recent changes contained in the WAL file.

### MySQL and MariaDB

Use an appropriate database backup utility.

For example, with the MariaDB command-line utilities:

```bash
mariadb-dump --single-transaction -u libreeconomy -p libreeconomy > libreeconomy-backup.sql
```

The database username and name must match your environment.

The account performing the backup must have sufficient
backup privileges.

Store configuration backups separately because database
backups do not contain plugin YAML files.

### Restoring Backups

Stop every server instance accessing the affected database
before performing a restoration.

Preserve the current database before replacing it.

Restore the database and compatible configuration files,
then verify balances, preferences, and transaction history.

Restoring an earlier backup discards changes made
after that backup was created.

## Storage Migration

Changing `Storage.type` does not automatically migrate data.

A complete migration must preserve:

- Player UUIDs.
- All account balances.
- Transaction records.
- Interest scheduling timestamps.
- Payment acceptance preferences.
- Ignored-player relationships.
- Preferred payment accounts.

Automatic storage migration is not currently implemented.

## Shared Database Deployments

Multiple server instances may be able to access a
shared remote database.

However, shared database storage alone does not provide
complete network-wide player coordination.

Current limitations include:

- Online player checks are local to each server.
- Payment notifications are local to each server.
- Placeholder caches are local to each plugin instance.
- Offline permission resolution requires an appropriate provider.

Multi-server deployments should be independently tested
before production use.

Do not assume shared database support provides full
cross-server economy synchronization.

## Shutdown

During normal shutdown, LibreEconomy stops its asynchronous
database executor before closing the connection pool.

The executor is given up to fifteen seconds to finish
queued and running operations.

If this period expires, immediate executor shutdown
is requested.

Always stop the server gracefully to reduce the risk
of interrupted operations.

New database operations are rejected after shutdown begins.

Asynchronous submissions rejected by the executor complete
exceptionally. Operations removed from the executor before
execution during forced shutdown also complete exceptionally.

Running database operations are not automatically reported
as failed merely because interruption has been requested.
Their final transaction outcome depends on database execution.

## Related Documentation

- [Installation](INSTALLATION.md)
- [Configuration](CONFIGURATION.md)
- [Personal Banking](BANKING.md)