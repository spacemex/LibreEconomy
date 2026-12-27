# Thread Safety and Asynchronous Operations

LibreEconomy provides synchronous and asynchronous
database operations.

Asynchronous operations are recommended when executing
economy functionality on the Minecraft server thread.

## Execution Model

LibreEconomy uses:

- The Minecraft server thread for Bukkit-dependent operations.
- A dedicated single-threaded database executor.
- A pooled database connection provider.
- SQL transactions and account locking.

Synchronous database operations execute on the
calling thread.

They do not pass through the asynchronous executor.

## Thread Requirements

| Operation | Requirement |
|-----------|-------------|
| Account availability checks | No database operation |
| Synchronous balance queries | May block the caller |
| Synchronous monetary mutations | May block the caller |
| Asynchronous economy operations | Recommended from the server thread |
| PaymentAPI.payAsync | Must originate on the server thread |
| Payment preference operations | Asynchronous database execution |
| OfflineInterestPermission | Called on the server thread |
| Bukkit inventory operations | Server thread |
| Bukkit player interactions | Server thread |

## Avoid Blocking the Server Thread

Do not wait for asynchronous database results using:

```java
economy.getBalanceAsync(playerId).join();
```

Or:

```java
economy.getBalanceAsync(playerId).get();
```

Although the database operation executes asynchronously,
waiting for its result blocks the calling thread.

Use completion handlers instead.

```java
economy.getBalanceAsync(playerId)
        .thenAccept(balance -> {
            getLogger().info(Money.format(balance));
        });
```

## Completion Threads

CompletableFuture callbacks are not guaranteed to
execute on the Minecraft server thread.

Depending on the operation and completion timing,
callbacks may execute on the database worker or
another thread.

Some validation failures may return already
completed futures.

Do not assume that all callbacks execute on
the same thread.

## Returning to the Server Thread

Use the Bukkit scheduler before performing
Bukkit-dependent operations.

The following example is intended for a method
inside a JavaPlugin implementation.

```java
public void rewardPlayer(UUID playerId) {
    var context = new TransactionContext(
            TransactionContext.Origin.API,
            getName(),
            "Example reward"
    );

    economy.depositAsync(
            playerId,
            AccountType.WALLET,
            Money.toMinor("25.00"),
            context
    ).whenComplete((result, error) -> {
        try {
            getServer().getScheduler().runTask(this, () -> {
                if (!isEnabled()) {
                    return;
                }

                if (error != null) {
                    getLogger().log(
                            java.util.logging.Level.SEVERE,
                            "Reward operation failed.",
                            error
                    );

                    return;
                }

                var player = getServer().getPlayer(playerId);

                if (player == null || !player.isOnline()) {
                    return;
                }

                if (result.isSuccess()) {
                    player.sendMessage("Reward processed.");
                } else {
                    player.sendMessage(
                            "Reward rejected: " + result.name()
                    );
                }
            });
        } catch (org.bukkit.plugin.IllegalPluginAccessException ignored) {
            // Plugin disabled before completion could be scheduled.
        }
    });
}
```

The player is retrieved again on the server thread.

This avoids assuming that a previously captured Player
object remains online when the operation completes.

A disconnected player may still receive the monetary
reward if the database operation succeeds.

## Handling Exceptional Completion

Database failures complete asynchronous operations
exceptionally.

Expected financial failures complete normally with
an unsuccessful EconomyResult.

Both conditions must be handled independently.

```java
future.whenComplete((result, error) -> {
    if (error != null) {
        // Unexpected execution failure.
        return;
    }

    if (!result.isSuccess()) {
        // Expected business-rule rejection.
        return;
    }

    // Successful monetary operation.
});
```

Some invalid arguments or executor submission failures
may throw before a future is returned.

Applications should validate their inputs and account
for submission failures.

## Composing Asynchronous Operations

Use thenCompose to sequence dependent operations.

For example, initialize an account before awarding funds:

```java
economy.getOrCreateAccountAsync(playerId)
        .thenCompose(account ->
                economy.depositAsync(
                        account.playerId(),
                        Money.toMinor("10.00")
                )
        )
        .whenComplete((result, error) -> {
            if (error != null) {
                getLogger().log(
                        java.util.logging.Level.SEVERE,
                        "Operation failed.",
                        error
                );

                return;
            }

            getLogger().info("Result: " + result);
        });
```

Composing futures does not combine their database
operations into one SQL transaction.

Account creation and the subsequent deposit remain
separate operations.

Only create accounts for authorized, validated player
identities. Account initialization may award the
configured starting balance.

## Payment API Thread Restrictions

The following pattern is not appropriate:

```java
CompletableFuture.runAsync(() ->
        payments.payAsync(senderId, receiverId, amount)
);
```

Payment submission requires the server thread.

Submit the payment directly from a server-thread
command handler or scheduled Bukkit task.

```java
payments.payAsync(senderId, receiverId, amount)
        .whenComplete((result, error) -> {
            // Schedule Bukkit-dependent completion handling.
        });
```

The payment service handles database execution
asynchronously after preliminary validation.

## Concurrent Monetary Operations

Account snapshots and balance checks do not reserve funds.

Consider a wallet containing 100.00.

Two plugins may independently check whether the
player can afford an 80.00 purchase.

Both checks may return true.

Only the subsequent authoritative withdrawal determines
whether the transaction can succeed.

LibreEconomy's database transaction management
coordinates concurrent monetary changes.

Do not implement financial mutations using a separate
balance read followed by direct balance assignment.

Prefer atomic deposit, withdrawal, and transfer operations.

## Database Worker Responsibilities

Avoid performing expensive work inside completion
callbacks that may execute on the database worker.

Examples include:

- Long-running computations.
- Blocking network requests.
- Waiting for other queued economy operations.
- Large file operations.

Blocking the database worker delays subsequent
asynchronous operations.

Waiting for another operation queued on the same
single-threaded executor may cause a deadlock.

## Cached Data

PlayerAccount and PaymentPreferences represent
retrieved snapshots.

They are not live mutable account objects.

PlaceholderAPI snapshots are also cached and may be stale.

Do not use cached data as an authoritative substitute
for transaction validation.

## Offline Interest Permission Providers

LibreEconomy exposes the OfflineInterestPermission
interface for optional offline permission integrations.

```java
@FunctionalInterface
public interface OfflineInterestPermission {
    boolean hasPermission(UUID playerId, String permission);
}
```

This interface is called on the Minecraft server thread.

Implementations must avoid blocking database queries
and network requests.

Return false when the requested permission cannot
be reliably verified.

### Registering a Provider

The following example demonstrates a provider backed
by previously loaded permission information.

Add these fields to your integrating JavaPlugin:

```java
private static final String INTEREST_PERMISSION =
        "libre-economy.banking.savings.interest";

private final Map<UUID, Boolean> interestPermissions =
        new ConcurrentHashMap<>();

private OfflineInterestPermission interestProvider;
```

Required imports:

```java
import com.github.spacemex.libreeconomy.api.OfflineInterestPermission;
import org.bukkit.plugin.ServicePriority;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
```

Register the service during plugin initialization:

```java
interestProvider = (playerId, permission) ->
        INTEREST_PERMISSION.equals(permission)
                && Boolean.TRUE.equals(
                        interestPermissions.get(playerId)
                );

getServer().getServicesManager().register(
        OfflineInterestPermission.class,
        interestProvider,
        this,
        ServicePriority.Normal
);
```

Your integration is responsible for asynchronously
loading authoritative permission information into the
cache and invalidating it when permissions change.

The example intentionally denies unknown players.

It does not implement a complete permission plugin
integration or permission hierarchy resolver.

### Unregistering the Provider

During plugin shutdown:

```java
if (interestProvider != null) {
    getServer().getServicesManager().unregister(
            OfflineInterestPermission.class,
            interestProvider
    );
}

interestPermissions.clear();
```

### Offline Eligibility

The provider is consulted when:

- Offline interest is allowed.
- Permission enforcement is enabled.
- The player is not online on the local server.

Online players use normal Bukkit permission checks.

If no offline provider is registered, permission-restricted
offline interest is not awarded.

## Plugin Shutdown

Do not assume asynchronous operations finish before
the integrating plugin is disabled.

Pending financial operations may still complete after
a player disconnects or an inventory closes.

Skip Bukkit-dependent completion handling when
your plugin is no longer active.

LibreEconomy allows its database executor a limited
grace period during shutdown before requesting
immediate termination.

Completion of every queued operation is not guaranteed
during forced shutdown.

## Recommended Practices

- Prefer asynchronous monetary operations.
- Inspect every EconomyResult.
- Handle exceptional completion separately.
- Return to the server thread for Bukkit operations.
- Avoid blocking the database worker.
- Treat retrieved account data as snapshots.
- Do not use balance checks as fund reservations.
- Do not assume composed operations are atomic.
- Protect against duplicate requests.
- Coordinate external item delivery separately.
- Respect plugin lifecycle boundaries.

## Related Documentation

- [Getting Started](GETTING_STARTED.md)
- [Economy API](ECONOMY_API.md)
- [Payment API](PAYMENT_API.md)
- [Transactions](TRANSACTIONS.md)
- [Architecture](../ARCHITECTURE.md)