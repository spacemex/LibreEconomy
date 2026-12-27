# Economy API

The LibreEconomyAPI interface provides direct access to
player economy accounts and monetary operations.

## Obtaining the Service

```java
LibreEconomyAPI economy = Bukkit.getServicesManager()
        .load(LibreEconomyAPI.class);
```

Always verify that the returned service is not null.

## Monetary Units

All monetary amounts use long values representing
minor currency units.

```java
long amount = Money.toMinor("125.50");
```

The resulting value is 12550L.

Monetary deposits, withdrawals, and transfers require
positive amounts.

Direct balance assignment accepts zero.

## Account Types

```java
public enum AccountType {
    WALLET,
    CHECKING,
    SAVINGS
}
```

| Account | Description |
|---------|-------------|
| WALLET | Primary spending account |
| CHECKING | Personal checking account with optional overdrafts |
| SAVINGS | Personal savings account with optional interest |

Wallet accounts are always enabled.

Checking and savings accounts are configurable.

## Account Availability

```java
boolean enabled = economy.isAccountEnabled(
        AccountType.CHECKING
);
```

This operation does not query the database.

Stored balances remain readable when an account type
is disabled, but ordinary monetary mutations are rejected.

## Account Management

| Method | Return Type |
|--------|-------------|
| `hasAccount(UUID)` | boolean |
| `createAccount(UUID)` | boolean |
| `findAccount(UUID)` | Optional&lt;PlayerAccount&gt; |
| `findAccountAsync(UUID)` | CompletableFuture&lt;Optional&lt;PlayerAccount&gt;&gt; |
| `getOrCreateAccount(UUID)` | PlayerAccount |
| `getOrCreateAccountAsync(UUID)` | CompletableFuture&lt;PlayerAccount&gt; |
| `getStartingBalance()` | long |

Synchronous database methods declare SQLException.

### Checking Account Existence

```java
boolean exists = economy.hasAccount(playerId);
```

This checks whether the player has an economy account,
not whether an individual account type is enabled.

### Creating an Account

```java
boolean created = economy.createAccount(playerId);
```

Returns true when a new account is created.

Existing accounts are not overwritten or reset.

### Retrieving an Account Snapshot

```java
economy.findAccountAsync(playerId).thenAccept(optional -> {
    if (optional.isEmpty()) {
        return;
    }

    var account = optional.get();

    long wallet = account.balance();
    long checking = account.checkingBalance();
    long savings = account.savingsBalance();

    boolean hasDebt = account.hasDebt();
});
```

PlayerAccount is an immutable snapshot.

It provides the following accessors:

| Method | Return Type |
|--------|-------------|
| `playerId()` | UUID |
| `balance()` | long |
| `checkingBalance()` | long |
| `savingsBalance()` | long |
| `getBalance(AccountType)` | long |
| `hasDebt()` | boolean |

The snapshot does not automatically reflect future
database changes.

### Retrieving or Creating an Account

```java
economy.getOrCreateAccountAsync(playerId);
```

Creates the account only when it does not already exist.

New accounts receive the configured starting wallet balance.

## Balance Operations

| Method | Description |
|--------|-------------|
| `getBalance(UUID)` | Retrieve wallet balance |
| `getBalance(UUID, AccountType)` | Retrieve a specific account balance |
| `getBalanceAsync(UUID)` | Asynchronously retrieve wallet balance |
| `getBalanceAsync(UUID, AccountType)` | Asynchronously retrieve a specific balance |
| `has(UUID, long)` | Check available wallet funds |
| `has(UUID, AccountType, long)` | Check available funds in an account |

### Retrieving a Balance

```java
economy.getBalanceAsync(playerId, AccountType.SAVINGS)
        .thenAccept(balance -> {
            String formatted = Money.format(balance);
        });
```

Balance queries return zero when no economy account exists.

Use findAccountAsync when it is necessary to distinguish
a missing account from an existing zero-balance account.

### Checking Available Funds

```java
boolean affordable = economy.has(
        playerId,
        AccountType.WALLET,
        Money.toMinor("50.00")
);
```

The has method checks stored funds only.

It does not include checking overdraft capacity.

It returns false for disabled account types, missing
accounts, or negative requested amounts.

A successful balance check does not reserve funds.

Another operation may modify the balance before a
subsequent withdrawal is executed.

## Transaction Context

Account-specific monetary methods accept transaction
audit metadata.

```java
var context = new TransactionContext(
        TransactionContext.Origin.API,
        "ExamplePlugin",
        "Quest completion reward"
);
```

Transaction context describes the operation but does not
grant additional privileges.

## Deposits

### Wallet Convenience Methods

```java
EconomyResult result = economy.deposit(
        playerId,
        Money.toMinor("100.00")
);
```

Asynchronous equivalent:

```java
economy.depositAsync(
        playerId,
        Money.toMinor("100.00")
);
```

### Account-Specific Deposits

```java
economy.depositAsync(
        playerId,
        AccountType.SAVINGS,
        Money.toMinor("100.00"),
        context
);
```

The synchronous account-specific method uses the
same parameters without the Async suffix.

Deposits create funds in the destination account.

Wallet deposits may trigger automatic checking
debt recovery.

The net wallet credit may therefore be smaller
than the requested deposit.

## Withdrawals

### Wallet Convenience Methods

```java
economy.withdrawAsync(
        playerId,
        Money.toMinor("25.00")
);
```

### Account-Specific Withdrawals

```java
economy.withdrawAsync(
        playerId,
        AccountType.CHECKING,
        Money.toMinor("25.00"),
        context
);
```

Withdrawals remove funds from the selected account.

Wallet and savings accounts cannot become negative.

Checking accounts may incur debt and applicable fees
according to the configured checking policy.

The operation fails when the requested withdrawal
violates the relevant account restrictions.

## Direct Balance Assignment

Set operations replace the stored account balance.

```java
economy.setBalanceAsync(
        playerId,
        AccountType.WALLET,
        Money.toMinor("1000.00"),
        context
);
```

Zero is permitted:

```java
economy.setBalanceAsync(
        playerId,
        AccountType.WALLET,
        0L,
        context
);
```

Direct balance assignment:

- Requires a non-negative target balance.
- Does not trigger automatic wallet debt recovery.
- Does not apply overdraft fees.
- Does not modify other account types.
- May succeed without a ledger entry if nothing changes.

Use deposits and withdrawals for ordinary rewards
and purchases.

Reserve direct balance assignment for operations that
intentionally replace an account's stored balance.

## Transfers

Transfers atomically move funds between two accounts.

### Wallet-to-Wallet Transfer

```java
economy.transferAsync(
        senderId,
        receiverId,
        Money.toMinor("50.00")
);
```

### Account-Specific Transfer

```java
economy.transferAsync(
        senderId,
        AccountType.CHECKING,
        receiverId,
        AccountType.WALLET,
        Money.toMinor("50.00"),
        context
);
```

### Personal Banking Transfer

The same player UUID may be used for both participants
when the source and destination account types differ.

```java
economy.transferAsync(
        playerId,
        AccountType.WALLET,
        playerId,
        AccountType.SAVINGS,
        Money.toMinor("250.00"),
        context
);
```

Transfers require existing economy accounts and
enabled source and destination account types.

Transfers between identical accounts are rejected.

Associated fees and debt recovery may affect the
resulting balances.

### Payment Policy

Ordinary economy transfers do not enforce voluntary
player payment restrictions.

Use PaymentAPI for voluntary player-to-player payments.

## Handling Results

Every ordinary monetary mutation returns EconomyResult
or CompletableFuture&lt;EconomyResult&gt;.

```java
economy.withdrawAsync(playerId, amount)
        .whenComplete((result, error) -> {
            if (error != null) {
                getLogger().log(
                        java.util.logging.Level.SEVERE,
                        "Withdrawal failed.",
                        error
                );

                return;
            }

            if (!result.isSuccess()) {
                getLogger().warning(
                        "Withdrawal rejected: " + result
                );

                return;
            }

            getLogger().info("Withdrawal committed.");
        });
```

Expected business-rule failures are returned as
EconomyResult values.

Database failures complete asynchronous operations
exceptionally.

## Economy Results

| Result | Description |
|--------|-------------|
| SUCCESS | Operation completed successfully |
| ACCOUNT_NOT_FOUND | A required economy account is missing |
| ACCOUNT_DISABLED | A required account type is disabled |
| INVALID_AMOUNT | The requested amount is invalid |
| INSUFFICIENT_FUNDS | Available funds are insufficient |
| BALANCE_LIMIT | The operation exceeds monetary limits |
| SAME_ACCOUNT | The requested account relationship is invalid |
| OVERDRAFT_LIMIT | The requested debit exceeds permitted debt |
| INSUFFICIENT_DEBT | Requested forgiveness exceeds outstanding debt |
| PAYMENTS_DISABLED | Voluntary payments are disabled |
| PAYMENT_REJECTED | Payment preferences or ignore restrictions reject the payment |
| PAYMENT_BELOW_MINIMUM | Payment is below the configured minimum |
| PAYMENT_ABOVE_MAXIMUM | Payment exceeds the configured maximum |
| OFFLINE_PAYMENT_DISABLED | The recipient must be online |
| PREFERENCE_DISABLED | The requested preference change is prohibited |
| CONFLICT | The operation could not complete due to a conflict |

Only SUCCESS returns true from isSuccess().

Not every result applies to every operation.

## Transaction History

Retrieve recent transaction records:

```java
economy.getTransactionHistoryAsync(playerId, 20);
```

Filter by account type:

```java
economy.getTransactionHistoryAsync(
        playerId,
        AccountType.CHECKING,
        20
);
```

Supported history limits range from 1 to 100.

History results are immutable lists ordered by recorded
creation time, newest first.

See [Transactions](TRANSACTIONS.md) for the record structure.

## Example: Charging for a Purchase

The following method submits a wallet charge and returns
the operation result to the calling shop implementation.

```java
public CompletableFuture<EconomyResult> chargePurchase(
        UUID playerId,
        long price
) {
    var context = new TransactionContext(
            TransactionContext.Origin.API,
            "ExampleShop",
            "Shop purchase"
    );

    return economy.withdrawAsync(
            playerId,
            AccountType.WALLET,
            price,
            context
    );
}
```

The caller must inspect the result before delivering
the purchased item.

Do not grant the item merely because the returned
future completed normally.

Do not rely on a separate balance check to authorize
the purchase.

The withdrawal itself performs the authoritative
funds validation.

Item delivery and the economy transaction are separate
operations. LibreEconomy does not automatically make
inventory changes atomic with database transactions.

Shop implementations must handle inventory capacity,
disconnects, delivery failures, duplicate requests,
and any necessary compensation.

## API Boundaries

Some internal service methods, including detailed
balance mutations and administrative debt forgiveness,
are not exposed through LibreEconomyAPI.

Third-party integrations should not assume that internal
service or repository methods form a stable public contract.

Prefer the declared native interfaces.

## Related Documentation

- [Getting Started](GETTING_STARTED.md)
- [Payment API](PAYMENT_API.md)
- [Transactions](TRANSACTIONS.md)
- [Thread Safety](THREAD_SAFETY.md)