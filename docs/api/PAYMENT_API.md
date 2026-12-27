# Payment API

The PaymentAPI interface provides voluntary player payments
and persistent payment preference management.

Unlike ordinary economy transfers, voluntary payments
respect the configured payment policy.

## Obtaining the Service

```java
PaymentAPI payments = Bukkit.getServicesManager()
        .load(PaymentAPI.class);
```

The returned service may be null when LibreEconomy
is unavailable.

## Interface Reference

| Method | Future Result |
|--------|---------------|
| `payAsync(UUID, UUID, long)` | EconomyResult |
| `getPreferencesAsync(UUID)` | Optional&lt;PaymentPreferences&gt; |
| `togglePaymentsAsync(UUID)` | ToggleResult |
| `setPaymentAccountAsync(UUID, AccountType)` | EconomyResult |
| `setIgnoredAsync(UUID, UUID, boolean)` | EconomyResult |

All PaymentAPI database operations are asynchronous.

However, payAsync must be invoked on the Minecraft
server thread.

## Sending a Payment

```java
payments.payAsync(
        senderId,
        receiverId,
        Money.toMinor("50.00")
);
```

The source account is determined by the sender's
effective payment preference and the server policy.

The destination is always the recipient's wallet.

Automatic debt recovery may reduce the recipient's
net wallet credit.

## Payment Restrictions

Voluntary payments enforce:

- Global payment availability.
- Positive monetary amounts.
- Minimum and maximum payment limits.
- Existing economy accounts.
- Enabled payment source accounts.
- Offline recipient restrictions.
- Incoming payment preferences.
- Ignored-player relationships.
- Overdraft payment restrictions.
- Checking account overdraft policies.

Players cannot send voluntary payments to themselves.

## Thread Requirements

The payAsync method must originate on the
Minecraft server thread.

Calls from another thread return an exceptionally
completed future containing IllegalStateException.

This requirement allows the service to perform
Bukkit-dependent recipient availability checks.

Database processing occurs asynchronously after
the preliminary validation.

Offline recipient availability is evaluated against
the local server when the payment is submitted.

## Retrieving Payment Preferences

```java
payments.getPreferencesAsync(playerId)
        .thenAccept(optional -> {
            optional.ifPresent(preferences -> {
                boolean accepting =
                        preferences.acceptsPayments();

                AccountType source =
                        preferences.paymentAccount();

                int ignoredCount =
                        preferences.ignoredPlayers().size();
            });
        });
```

The returned optional is empty when the economy
account does not exist.

PaymentPreferences is an immutable snapshot.

## PaymentPreferences

| Accessor | Return Type | Description |
|----------|-------------|-------------|
| `acceptsPayments()` | boolean | Stored or default incoming preference |
| `ignoredPlayers()` | List&lt;UUID&gt; | Immutable ignore list |
| `paymentAccount()` | AccountType | Effective payment source |

The acceptance accessor represents the stored or
default preference.

When individual acceptance preferences are disabled,
the payment service does not enforce that value.

The payment account is resolved against the current
server policy.

It may differ from the explicitly saved account choice.

## Toggling Incoming Payments

```java
payments.togglePaymentsAsync(playerId)
        .thenAccept(result -> {
            if (!result.isSuccess()) {
                return;
            }

            boolean accepting = result.acceptsPayments();
        });
```

The preference is toggled transactionally.

Use the returned ToggleResult instead of retrieving the
preference first and attempting to invert it manually.

### ToggleResult

| Accessor | Description |
|----------|-------------|
| `result()` | Underlying EconomyResult |
| `acceptsPayments()` | Resulting preference when successful |
| `isSuccess()` | Whether the preference change succeeded |

The acceptance value should not be interpreted as a
successful preference update when the operation fails.

If individual payment acceptance settings are disabled,
the operation returns PREFERENCE_DISABLED.

## Changing the Payment Account

```java
payments.setPaymentAccountAsync(
        playerId,
        AccountType.CHECKING
);
```

Supported account types:

- WALLET
- CHECKING
- SAVINGS

Account selection must be permitted by the server policy.

The selected account type must also be enabled.

Changing the preferred account does not transfer funds.

Mandatory checking payments override individual
account selection.

## Managing Ignored Players

Add an ignore relationship:

```java
payments.setIgnoredAsync(
        playerId,
        targetId,
        true
);
```

Remove an ignore relationship:

```java
payments.setIgnoredAsync(
        playerId,
        targetId,
        false
);
```

The preference owner must have an existing economy account.

An ignored target is stored by UUID and does not
independently require an economy account.

A player cannot ignore themselves.

When ignore enforcement is enabled, a relationship
in either direction prevents voluntary payments
between the two participants.

Ignore preferences remain stored when enforcement
is disabled.

## Payment Audit Metadata

Voluntary payments automatically receive
player-origin transaction metadata.

The sender's UUID is used as the initiator.

The transaction reason is:

`Player payment`

Custom transaction context is not currently accepted
by the public payment interface.

## Choosing Between Payments and Transfers

Use PaymentAPI when a player intentionally sends
money to another player.

Use LibreEconomyAPI when implementing trusted
server-controlled monetary operations.

Examples:

| Operation | Recommended Interface |
|-----------|-----------------------|
| Player sends money to a friend | PaymentAPI |
| Quest completion reward | LibreEconomyAPI |
| Shop purchase | LibreEconomyAPI |
| Jobs salary payment | LibreEconomyAPI |
| Personal bank transfer | LibreEconomyAPI |
| Payment preference management | PaymentAPI |

Do not use ordinary transfers to bypass a player's
payment preferences when implementing a voluntary
payment feature.

## Authorization

PaymentAPI does not automatically enforce the
player-facing command permission nodes.

Third-party plugins must verify that the initiating
player is authorized to use their payment feature.

The sender UUID must originate from trusted server-side
identity information, not an unverified client argument.

## Related Documentation

- [Economy API](ECONOMY_API.md)
- [Transactions](TRANSACTIONS.md)
- [Thread Safety](THREAD_SAFETY.md)
- [Configuration](../CONFIGURATION.md)