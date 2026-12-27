# Architecture

LibreEconomy uses a layered architecture that separates public
interfaces, business rules, database persistence, configuration,
and presentation.

## Gradle Modules

LibreEconomy consists of two Gradle projects.

| Module | Responsibility |
|--------|----------------|
| Root project | Minecraft server plugin implementation |
| api | Standalone public developer API |

The API module contains the public interfaces, shared
data models, transaction types, and Money utility.

It has no external library dependencies.

The root project embeds the compiled API classes into
the distributed server plugin JAR.

Only the API module is published to Maven Central.

Third-party plugins should consume the API using a
compile-only or provided dependency.

## Design Objectives

- Operate independently of optional economy integrations.
- Provide native interfaces for third-party developers.
- Preserve monetary precision through integer arithmetic.
- Maintain transactional consistency between balances and audit records.
- Separate financial policies from presentation.
- Avoid blocking the server thread where asynchronous execution is possible.
- Support multiple SQL storage backends.

## Package Structure

```text
com.github.spacemex.libreeconomy/
├── LibreEconomy.java
├── api/
├── command/
├── config/
│   └── policy/
├── database/
├── gui/
├── integration/
│   ├── placeholderapi/
│   └── vault/
├── listener/
├── model/
├── repository/
├── service/
└── util/
```

| Package | Responsibility |
|---------|----------------|
| `api` | Native integration interfaces and operation results |
| `command` | Command routing, validation, and permissions |
| `config` | Immutable startup configuration |
| `config.policy` | Financial policy definitions |
| `database` | Connections, execution, and SQL transactions |
| `gui` | Configurable inventory-based menus |
| `integration` | Optional third-party integrations |
| `listener` | Player account initialization |
| `model` | Account, preference, and transaction snapshots |
| `repository` | Persistent data access and transactional mutations |
| `service` | Economy, banking, payment, and interest coordination |
| `util` | Monetary conversion, formatting, and messages |

## Component Architecture

```mermaid
flowchart TD
    Commands[Commands]
    GUI[Banking GUI]
    Plugins[Third-party plugins]
    Vault[Vault bridge]
    PAPI[PlaceholderAPI expansion]
    Banking[BankingService]
    Economy[EconomyService]
    Payment[PaymentService]
    Interest[InterestService]
    Cache[Snapshot cache]
    Players[PlayerRepository]
    Ledger[TransactionRepository]
    Preferences[PaymentPreferenceRepository]
    Database[DatabaseService]
    SQL[(SQL Database)]

    Commands --> Economy
    Commands --> Banking
    Commands --> Payment
    GUI --> Banking
    GUI --> Payment
    Plugins --> Economy
    Plugins --> Payment
    Vault --> Economy
    PAPI --> Cache
    Cache --> Economy
    Cache --> Payment
    Banking --> Economy
    Economy --> Players
    Economy --> Ledger
    Payment --> Players
    Interest --> Players
    Players --> Ledger
    Players --> Preferences
    Players --> Database
    Ledger --> Database
    Database --> SQL
```

Repository operations participating in an existing transaction
share its database connection.

## Public Integration Interfaces

### LibreEconomyAPI

Provides:

- Account creation and retrieval.
- Balance queries.
- Deposits and withdrawals.
- Direct balance assignment.
- Account transfers.
- Transaction history.

### PaymentAPI

Provides:

- Policy-aware voluntary player payments.
- Incoming payment preference management.
- Ignored-player management.
- Payment account selection.

### OfflineInterestPermission

Allows third-party permission integrations to resolve
offline player eligibility for savings interest.

These interfaces are accessed through Bukkit's ServicesManager.

Third-party plugins should avoid depending directly on
internal repository and service implementations.

## Service Layer

### EconomyService

Implements the native economy API.

Coordinates account availability, account retrieval,
monetary mutations, and transaction history.

### BankingService

Provides personal banking operations by transferring funds
between accounts belonging to the same player.

### PaymentService

Coordinates voluntary player payments and persistent
payment preferences.

Applies preliminary payment validation before delegating
transactional execution to the player repository.

### InterestService

Coordinates periodic savings interest processing.

Performs Bukkit-dependent eligibility checks on the
server thread and delegates database operations
asynchronously.

## Configuration and Policies

Configuration is captured during plugin initialization.

| Component | Responsibility |
|-----------|----------------|
| `EconomyConfig` | Economy and banking settings |
| `StorageConfig` | Database connection settings |
| `IntegrationConfig` | Optional integration settings |
| `CheckingPolicy` | Overdraft and debt recovery rules |
| `SavingsPolicy` | Interest calculation and allocation |
| `PaymentPolicy` | Voluntary payment restrictions |

Configuration snapshots are not automatically reloaded.

## Repository Layer

### PlayerRepository

Responsible for:

- Account initialization.
- Account locking.
- Monetary validation.
- Balance mutations.
- Transfers.
- Overdraft fees.
- Debt recovery.
- Debt forgiveness.
- Interest processing.
- Transactional payment enforcement.

### TransactionRepository

Responsible for appending and retrieving financial
audit records.

Transaction history records may contain both source
and destination account changes.

### PaymentPreferenceRepository

Responsible for persistent:

- Incoming payment acceptance.
- Ignored-player relationships.
- Preferred payment accounts.

Preference operations participate in the account
coordination performed by PlayerRepository.

## Monetary Representation

All monetary values are represented internally using
signed 64-bit integers in minor currency units.

The fixed currency scale is two decimal places.

```java
long amount = Money.toMinor("25.50");
```

The resulting value is 2550.

Financial operations use integer arithmetic where possible.
Decimal arithmetic is used for monetary conversion and
interest calculations.

## Transaction Boundaries

A monetary transaction may include:

1. Account locking.
2. Monetary and policy validation.
3. Balance updates.
4. Transaction audit records.
5. Applicable overdraft fees.
6. Applicable debt recovery.
7. Commit or rollback.

Associated financial changes use the same database
transaction.

A single monetary operation may generate multiple
audit records.

## Database Execution

DatabaseService provides pooled database connections
and a dedicated asynchronous worker.

SQLite uses a single pooled connection.

Remote databases support configurable connection pool sizes.

Asynchronous database operations use a single-threaded
executor regardless of the selected backend.

Synchronous operations execute on the calling thread.

Account locking and SQL transactions are responsible for
maintaining consistency between concurrent operations.

## Presentation Layer

Commands and graphical menus delegate financial operations
to the service layer.

Presentation components are not responsible for authorizing
transactions based on cached balances.

Graphical menus maintain local interaction state to prevent
overlapping GUI-initiated operations.

Asynchronous menu callbacks verify that the original
inventory remains current before rendering results.

## Optional Integrations

### Vault

Adapts wallet operations to the Vault economy interface.

Vault operates using major currency units represented as
double values. LibreEconomy converts these values into
minor currency units before processing monetary operations.

### PlaceholderAPI

Provides display-oriented economy information using
asynchronously refreshed account and preference snapshots.

Cached snapshots are not authoritative financial data.

## Plugin Lifecycle

Initialization order:

1. Configuration.
2. Database and repositories.
3. Economy service.
4. Banking service.
5. Payment service.
6. Messages, GUI, and commands.
7. Native API registration.
8. Optional integrations.
9. Player connection listeners.
10. Interest processing.

Shutdown order:

1. Close banking menus.
2. Stop interest processing.
3. Remove PlaceholderAPI integration.
4. Remove Vault integration.
5. Unregister plugin services.
6. Shut down asynchronous database execution.
7. Close database connections.

## Extension Boundaries

Third-party developers should use native interfaces
rather than directly modifying database tables.

Command permissions do not automatically apply to
native API operations.

Developers exposing economy operations to players
are responsible for their own authorization checks.

Optional integrations must not assume that cached
information represents a current account balance.

## Related Documentation

- [Database Storage](DATABASE.md)
- [Personal Banking](BANKING.md)
- [Developer Getting Started](api/GETTING_STARTED.md)
- [Thread Safety](api/THREAD_SAFETY.md)
- [Transactions](api/TRANSACTIONS.md)