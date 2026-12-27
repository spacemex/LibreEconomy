# Getting Started with the LibreEconomy API

LibreEconomy provides native interfaces for integrating
economy functionality into other Minecraft plugins.

Vault is not required when using the native API.

## Requirements

- Java 25.
- A compatible Spigot server API.
- A compatible LibreEconomy plugin JAR.
- A server-side plugin development environment.

## Adding the Dependency

LibreEconomy is not currently distributed through a
public Maven repository.

Build LibreEconomy from source and copy its compiled
plugin JAR into your project's `libs` directory.

```text
ExamplePlugin/
├── build.gradle.kts
├── libs/
│   └── LibreEconomy-1.0-Release+26.1.jar
└── src/
    └── main/
```

### Gradle Kotlin DSL

Add the following to your existing dependencies block:

```kotlin
dependencies {
    compileOnly(
        files("libs/LibreEconomy-1.0-Release+26.1.jar")
    )
}
```

Adjust the filename to match the LibreEconomy version
you are developing against.

Do not shade or relocate LibreEconomy into your plugin.

LibreEconomy must be installed separately on the
Minecraft server.

Bundling another copy of its interfaces may cause
class identity and service lookup problems.

## Declaring the Plugin Dependency

If your plugin requires LibreEconomy, add the
following to your plugin.yml:

```yaml
depend:
  - LibreEconomy
```

If the economy integration is optional, use:

```yaml
softdepend:
  - LibreEconomy
```

For optional integrations, isolate code referencing
LibreEconomy classes and load it only when LibreEconomy
is available.

## Obtaining the Native API

Use Bukkit's ServicesManager to obtain the registered
economy interface.

```java
import com.github.spacemex.libreeconomy.api.LibreEconomyAPI;

LibreEconomyAPI economy = getServer()
        .getServicesManager()
        .load(LibreEconomyAPI.class);
```

The service lookup returns null when no corresponding
provider is registered.

Always check the returned value.

## Example Plugin

The following plugin requires LibreEconomy.

```java
package com.example.exampleplugin;

import com.github.spacemex.libreeconomy.api.LibreEconomyAPI;
import com.github.spacemex.libreeconomy.api.PaymentAPI;
import org.bukkit.plugin.java.JavaPlugin;

public final class ExamplePlugin extends JavaPlugin {

    private LibreEconomyAPI economy;
    private PaymentAPI payments;

    @Override
    public void onEnable() {
        var services = getServer().getServicesManager();

        economy = services.load(LibreEconomyAPI.class);
        payments = services.load(PaymentAPI.class);

        if (economy == null || payments == null) {
            getLogger().severe(
                    "LibreEconomy services are unavailable."
            );

            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getLogger().info("LibreEconomy integration initialized.");
    }
}
```

Corresponding plugin.yml:

```yaml
name: ExamplePlugin
version: "1.0.0"
main: com.example.exampleplugin.ExamplePlugin
api-version: "26.1"

depend:
  - LibreEconomy
```

If your integration only requires the economy API,
checking for the payment service is unnecessary.

## Understanding Monetary Units

The native API does not use doubles for monetary amounts.

It uses long values representing minor currency units.

| Major Currency Units | API Value |
|----------------------|-----------|
| 0.01 | 1L |
| 1.00 | 100L |
| 25.50 | 2550L |
| 100.00 | 10000L |
| 1000.00 | 100000L |

Use the Money utility when converting decimal amounts.

```java
import com.github.spacemex.libreeconomy.util.Money;

long amount = Money.toMinor("25.50");

String formatted = Money.format(amount);
```

Prefer decimal strings or BigDecimal values when the
original input is a decimal monetary amount.

Money.format returns a decimal string without applying
the configured currency symbol.

## Retrieving an Account

Accounts are identified using player UUIDs.

```java
economy.findAccountAsync(playerId).thenAccept(optional -> {
    optional.ifPresent(account -> {
        getLogger().info(
                "Wallet: " + Money.format(account.balance())
        );
    });
});
```

Account snapshots are immutable and do not automatically
update when balances change.

The find operation does not create missing accounts.

## Creating an Account

```java
economy.getOrCreateAccountAsync(playerId)
        .thenAccept(account -> {
            getLogger().info(
                    "Account ready: " + account.playerId()
            );
        });
```

New accounts receive the configured starting wallet balance.

Existing accounts retain their balances.

## Depositing Funds

```java
long amount = Money.toMinor("100.00");

economy.depositAsync(playerId, amount)
        .whenComplete((result, error) -> {
            if (error != null) {
                getLogger().severe("Economy operation failed.");
                return;
            }

            if (!result.isSuccess()) {
                getLogger().warning(
                        "Deposit rejected: " + result.name()
                );
                return;
            }

            getLogger().info("Deposit completed.");
        });
```

A normally completed future does not necessarily
represent a successful financial operation.

Always inspect the returned EconomyResult.

## Transaction Audit Metadata

Third-party plugins should provide meaningful
transaction audit metadata when possible.

```java
import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.TransactionContext;

var context = new TransactionContext(
        TransactionContext.Origin.API,
        "ExamplePlugin",
        "Daily login reward"
);

economy.depositAsync(
        playerId,
        AccountType.WALLET,
        Money.toMinor("50.00"),
        context
);
```

Audit metadata is recorded with the financial operation.

It should not contain passwords, credentials, or
other sensitive information.

## Thread Safety

Asynchronous API operations are recommended when
working on the Minecraft server thread.

Completion callbacks may execute outside the server thread.

Schedule Bukkit-dependent operations back onto the
server thread before accessing players, inventories,
or other server state.

Do not block the server thread using CompletableFuture
get or join methods.

See [Thread Safety](THREAD_SAFETY.md).

## Choosing the Correct API

| Operation | Interface |
|-----------|-----------|
| Reward a player | LibreEconomyAPI |
| Charge for a purchase | LibreEconomyAPI |
| Transfer funds between accounts | LibreEconomyAPI |
| Voluntary player payment | PaymentAPI |
| Manage payment preferences | PaymentAPI |
| Resolve offline interest permissions | OfflineInterestPermission |

Ordinary economy transfers do not enforce voluntary
payment preferences.

Use PaymentAPI when the operation represents a
voluntary player-to-player payment.

## API Lifecycle

The registered economy services are available while
LibreEconomy is enabled.

Do not continue submitting operations through retained
service references after LibreEconomy has been disabled.

The current API is not distributed as a separate
standalone Maven artifact.

Compatibility should be verified when upgrading
LibreEconomy.

## Related Documentation

- [Economy API](ECONOMY_API.md)
- [Payment API](PAYMENT_API.md)
- [Transactions](TRANSACTIONS.md)
- [Thread Safety](THREAD_SAFETY.md)
- [Architecture](../ARCHITECTURE.md)