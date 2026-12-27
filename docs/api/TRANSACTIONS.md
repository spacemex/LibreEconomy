# Transactions and Auditing

LibreEconomy records financial activity through a
persistent transaction ledger.

Associated monetary changes and audit records are
committed within managed SQL transactions.

## Transaction Context

TransactionContext describes the origin, initiator,
and purpose of a financial operation.

```java
var context = new TransactionContext(
        TransactionContext.Origin.API,
        "ExamplePlugin",
        "Completed daily quest"
);
```

### Context Components

| Component | Type | Description |
|-----------|------|-------------|
| `origin` | Origin | Transaction origin category |
| `initiator` | String | Initiating player, plugin, or system |
| `reason` | String | Description of the operation |

All components must be non-null.

The initiator is limited to 128 characters.

The reason is limited to 255 characters.

### Transaction Origins

| Origin | Purpose |
|--------|---------|
| API | Native API integrations |
| VAULT | Vault-compatible economy operations |
| PLAYER | Player-initiated financial operations |
| ADMIN | Administrative economy operations |
| SYSTEM | Internal economy processes |

Context metadata is descriptive.

It does not establish authorization, ownership,
or additional privileges.

## Default Context Factories

```java
TransactionContext.api();
TransactionContext.vault();
TransactionContext.system("Interest payment");
```

Third-party plugins should preferably supply their
own API-origin context.

## Example Integration

```java
var context = new TransactionContext(
        TransactionContext.Origin.API,
        "ExampleJobs",
        "Mining job reward"
);

economy.depositAsync(
        playerId,
        AccountType.WALLET,
        Money.toMinor("5.00"),
        context
);
```

Meaningful initiator and reason values assist
administrators when investigating financial activity.

Do not include sensitive information or credentials
in transaction metadata.

## Transaction Types

| Type | Description |
|------|-------------|
| OPENING | Initial wallet funding |
| DEPOSIT | Direct account credit |
| WITHDRAW | Direct account debit |
| SET | Direct balance assignment |
| TRANSFER | Transfer between accounts |
| OVERDRAFT_FEE | Checking overdraft fee |
| DEBT_RECOVERY | Automatic checking debt repayment |
| DEBT_FORGIVENESS | Administrative debt removal |
| INTEREST | Savings interest credit |
| INTEREST_DEBT_PAYMENT | Interest applied toward checking debt |

Transaction types are stored in the database
using their enum names.

## EconomyTransaction

EconomyTransaction is an immutable representation
of a recorded financial event.

| Accessor | Return Type |
|----------|-------------|
| `transactionId()` | UUID |
| `type()` | TransactionType |
| `amount()` | long |
| `source()` | AccountChange |
| `destination()` | AccountChange |
| `context()` | TransactionContext |
| `createdAt()` | Instant |

Source and destination account changes may be null.

A deposit typically contains a destination change.

A withdrawal typically contains a source change.

A transfer contains both account changes.

The transaction amount represents the non-negative
monetary magnitude of the recorded financial event.

## AccountChange

An account change represents an individual account's
balance before and after a financial event.

| Accessor | Return Type |
|----------|-------------|
| `playerId()` | UUID |
| `accountType()` | AccountType |
| `balanceBefore()` | long |
| `balanceAfter()` | long |

Checking balance values may be negative.

## Retrieving Transaction History

Retrieve all recent transactions involving a player:

```java
economy.getTransactionHistoryAsync(playerId, 50);
```

Restrict results to a specific account:

```java
economy.getTransactionHistoryAsync(
        playerId,
        AccountType.WALLET,
        50
);
```

Synchronous equivalents are also available.

The maximum supported history limit is 100 records.

The returned list is immutable.

## History Ordering

History is ordered by:

1. Recorded creation timestamp, descending.
2. Transaction UUID, descending.

Transactions created within the same millisecond
do not have a guaranteed execution order.

Do not rely on UUID ordering as a chronological
sequence of financial mutations.

## Displaying Transaction Records

```java
economy.getTransactionHistoryAsync(playerId, 20)
        .thenAccept(transactions -> {
            for (var transaction : transactions) {
                getLogger().info(
                        transaction.type()
                                + " | "
                                + Money.format(transaction.amount())
                                + " | "
                                + transaction.createdAt()
                );
            }
        });
```

This example logs transaction types, amounts,
and timestamps.

## Protecting Transaction Privacy

A transaction involving a player may also contain
another participant's account information.

Player-facing transaction displays should verify
ownership before displaying individual account changes.

```java
private String describeChange(
        UUID viewerId,
        EconomyTransaction.AccountChange change
) {
    if (change == null
            || !viewerId.equals(change.playerId())) {
        return "N/A";
    }

    return change.accountType().name()
            + ": "
            + Money.format(change.balanceBefore())
            + " -> "
            + Money.format(change.balanceAfter());
}
```

Audit reasons and initiator information may also
contain data that should not be displayed to players.

Apply appropriate authorization before exposing
complete transaction records.

## Multiple Ledger Records

A single economy operation can generate multiple
financial records.

For example, a player receives a wallet deposit
of 100.00 while owing 60.00 in checking debt.

Initial balances:

| Account | Balance |
|---------|---------|
| Wallet | 200.00 |
| Checking | -60.00 |

The transaction may generate:

### Deposit Record

| Property | Value |
|----------|-------|
| Type | DEPOSIT |
| Amount | 100.00 |
| Wallet before | 200.00 |
| Wallet after | 300.00 |

### Debt Recovery Record

| Property | Value |
|----------|-------|
| Type | DEBT_RECOVERY |
| Amount | 60.00 |
| Wallet before | 300.00 |
| Wallet after | 240.00 |
| Checking before | -60.00 |
| Checking after | 0.00 |

Final balances:

| Account | Balance |
|---------|---------|
| Wallet | 240.00 |
| Checking | 0.00 |

The original deposit amount does not necessarily
equal the final increase in wallet balance.

Associated debt recovery and overdraft fee records
reference their parent transaction through system
audit reasons.

There is currently no separate structured parent
transaction identifier field.

## Atomicity

Associated financial balance changes and ledger records
execute within the same managed database transaction.

Successful monetary operations commit their changes.

Unsuccessful business-rule results roll back their
associated monetary changes.

Exceptions trigger an attempted rollback.

## No-Operation Results

A successful balance assignment does not necessarily
produce a transaction record.

For example, assigning a wallet its existing balance
may complete successfully without modifying financial data.

## Transaction Identifiers

Transaction UUIDs identify recorded ledger events.

They are generated internally.

The public monetary mutation methods do not return
the generated transaction UUIDs.

Transaction identifiers do not currently provide
caller-controlled idempotency.

## External Operations

LibreEconomy transactions do not automatically include:

- Inventory modifications.
- External database writes.
- Third-party plugin state.
- Item delivery.
- Permission changes.

These operations require coordination by the
integrating plugin.

Submitting the same deposit twice can award funds twice.

Integrations should implement appropriate duplicate
request protection.

Avoid automatically retrying failed operations when the
original commit outcome is uncertain.

## Related Documentation

- [Economy API](ECONOMY_API.md)
- [Payment API](PAYMENT_API.md)
- [Thread Safety](THREAD_SAFETY.md)
- [Database Storage](../DATABASE.md)