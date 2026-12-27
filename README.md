# LibreEconomy

[![Maven Central](https://img.shields.io/maven-central/v/io.github.spacemex/libreeconomy-api)](https://central.sonatype.com/artifact/io.github.spacemex/libreeconomy-api)
[![License](https://img.shields.io/github/license/spacemex/LibreEconomy)](LICENSE)
[![GitHub Release](https://img.shields.io/github/v/release/spacemex/LibreEconomy)](https://github.com/spacemex/LibreEconomy/releases)
[![Java](https://img.shields.io/badge/Java-25-orange)](https://openjdk.org/)
[![Build](https://github.com/spacemex/LibreEconomy/actions/workflows/build.yml/badge.svg?branch=master)](https://github.com/spacemex/LibreEconomy/actions/workflows/build.yml)

LibreEconomy is a standalone economy plugin for Minecraft servers,
providing personal banking, configurable financial policies,
player payments, and a native developer API.

Designed to operate independently of Vault, LibreEconomy also
provides optional Vault and PlaceholderAPI integrations for
compatibility with other plugins.

## Features

### Economy

- Persistent player wallet balances.
- Configurable starting balances.
- Customizable currency names and symbols.
- Integer-based monetary arithmetic.
- Transaction history and audit metadata.
- Administrative balance management.

### Personal Banking

- Personal checking and savings accounts.
- Independently configurable account availability.
- Deposits, withdrawals, and account transfers.
- Configurable checking overdrafts.
- Overdraft limits and fees.
- Automatic debt recovery.
- Administrative debt forgiveness.
- Periodic savings interest.
- Permission-based interest eligibility.

### Player Payments

- Direct player-to-player payments.
- Configurable minimum and maximum payment amounts.
- Optional offline payments.
- Player-selectable payment accounts.
- Configurable overdraft payment restrictions.
- Incoming payment preferences.
- Player ignore lists.
- Server-wide payment policy enforcement.

### Graphical Interface

- Configurable inventory-based banking menus.
- Preset and custom transfer amounts.
- Personal account balance displays.
- Paginated transaction history.
- Payment preference management.
- Configurable items, names, lore, and custom model data.
- Permission-based menu item visibility.

### Database Storage

- SQLite.
- MySQL.
- MariaDB.
- HikariCP connection pooling.
- Asynchronous database operations.
- Transactional balance updates.
- Persistent interest scheduling.
- Transaction audit ledger.

### Integrations

- Native LibreEconomy economy API.
- Native player payment API.
- Optional Vault economy compatibility.
- Optional PlaceholderAPI expansion.
- Extensible offline interest permission resolution.

## Requirements

| Requirement      | Value       |
|------------------|-------------|
| Minecraft        | 26.1        |
| Server API       | Spigot      |
| Java             | 25 or newer |
| Required plugins | None        |

LibreEconomy is compiled against the Spigot 26.1 API.

Compatibility with additional server implementations and Minecraft
versions should be verified before production use.

## Installation

1. Obtain or build the LibreEconomy plugin JAR.
2. Stop your Minecraft server.
3. Place the plugin JAR in the server's `plugins` directory.
4. Start the server to generate the default configuration files.
5. Review and customize the generated configuration.
6. Restart the server to apply configuration changes.

SQLite is enabled by default and does not require an external
database server.

Vault and PlaceholderAPI are optional and may be installed separately.

## Configuration

LibreEconomy generates its configuration files in the plugin
data directory.

| File           | Purpose                                                       |
|----------------|---------------------------------------------------------------|
| `config.yml`   | Economy, banking, payments, storage, and integration settings |
| `messages.yml` | Configurable messages and status labels                       |
| `guis.yml`     | Inventory layouts, items, buttons, and menu actions           |

When SQLite is selected, the plugin also creates a
`libre_economy.db` database file.

Monetary changes are persisted through database transactions rather
than periodic balance autosaving.

Restart the server after modifying configuration files.

## Commands

### General Commands

| Command                                          | Description                              |
|--------------------------------------------------|------------------------------------------|
| `/balance [player]`                              | View a wallet balance                    |
| `/bank`                                          | Open the personal banking interface      |
| `/bank balance`                                  | View enabled account balances            |
| `/bank deposit <account> <amount>`               | Deposit wallet funds into an account     |
| `/bank withdraw <account> <amount>`              | Withdraw account funds into the wallet   |
| `/bank transfer <source> <destination> <amount>` | Transfer funds between personal accounts |
| `/bank history [account]`                        | View recent transaction history          |

### Payment Commands

| Command                        | Description                                  |
|--------------------------------|----------------------------------------------|
| `/pay <player> <amount>`       | Send a player payment                        |
| `/pay send <player> <amount>`  | Explicit player payment                      |
| `/pay toggle`                  | Toggle incoming payments                     |
| `/pay ignore <player>`         | Ignore payments involving a player           |
| `/pay unignore <player\|uuid>` | Remove a player from the ignore list         |
| `/pay ignored [page]`          | View ignored players                         |
| `/pay settings`                | View payment preferences                     |
| `/pay account [account]`       | View or change the preferred payment account |

### Administrative Commands

| Command                          | Description                            |
|----------------------------------|----------------------------------------|
| `/eco give <player> <amount>`    | Deposit funds into a wallet            |
| `/eco take <player> <amount>`    | Withdraw funds from a wallet           |
| `/eco set <player> <amount>`     | Set an exact wallet balance            |
| `/eco reset <player>`            | Reset a wallet to the starting balance |
| `/eco debt <player>`             | Inspect outstanding checking debt      |
| `/eco forgive <player> <amount>` | Forgive outstanding checking debt      |

Command aliases:

- `/bal` — `/balance`
- `/banking` — `/bank`
- `/economy` — `/eco`

## Permissions

| Permission                               | Default  |
|------------------------------------------|----------|
| `libre-economy.command.balance`          | Everyone |
| `libre-economy.command.balance.others`   | Operator |
| `libre-economy.command.bank`             | Everyone |
| `libre-economy.command.pay`              | Everyone |
| `libre-economy.command.pay.preferences`  | Everyone |
| `libre-economy.command.eco.*`            | Operator |
| `libre-economy.banking.savings.interest` | False    |
| `libre-economy.*`                        | Operator |

Administrative commands also have individual permission nodes
under `libre-economy.command.eco`.

## Vault Compatibility

LibreEconomy can register itself as a Vault economy provider.

Vault-compatible plugins interact exclusively with player wallets.
Personal checking and savings accounts are available through
LibreEconomy's native banking system and API.

Vault named bank accounts are not implemented.

If another economy provider is already registered, LibreEconomy
does not replace it. Native economy functionality remains available.

Vault deposits report the gross processed monetary amount
and the resulting wallet balance.

Automatic checking debt recovery may reduce the net
increase in the player's wallet.

Vault operations are synchronous and use double-based
monetary values. Developers requiring asynchronous
execution or exact minor-unit arithmetic should use
LibreEconomy's native API.

## PlaceholderAPI

LibreEconomy includes an internal PlaceholderAPI expansion using
the `libreeconomy` identifier.

Example placeholders:

| Placeholder                        | Description                 |
|------------------------------------|-----------------------------|
| `%libreeconomy_balance%`           | Raw wallet balance          |
| `%libreeconomy_balance_formatted%` | Formatted wallet balance    |
| `%libreeconomy_checking%`          | Checking balance            |
| `%libreeconomy_savings%`           | Savings balance             |
| `%libreeconomy_debt%`              | Outstanding checking debt   |
| `%libreeconomy_net_worth%`         | Combined account balances   |
| `%libreeconomy_payment_account%`   | Effective payment account   |
| `%libreeconomy_accepts_payments%`  | Incoming payment preference |

Player-specific placeholders use asynchronously refreshed
snapshots and may temporarily display the configured unavailable
value.

Placeholder values are intended for presentation and must not
be used to authorize monetary transactions.

## Developer API

LibreEconomy provides native economy and payment interfaces
through Bukkit's ServicesManager.

```java
LibreEconomyAPI economy = Bukkit.getServicesManager()
        .load(LibreEconomyAPI.class);

PaymentAPI payments = Bukkit.getServicesManager()
        .load(PaymentAPI.class);
```

Both services are independent of Vault.

### Maven Central

The LibreEconomy API is available through Maven Central
as a standalone Java library.

#### Gradle Kotlin DSL

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    compileOnly("io.github.spacemex:libreeconomy-api:1.0.0")
}
```

#### Gradle Groovy DSL

```groovy
repositories {
    mavenCentral()
}

dependencies {
    compileOnly 'io.github.spacemex:libreeconomy-api:1.0.0'
}
```

#### Maven

```xml
<dependency>
    <groupId>io.github.spacemex</groupId>
    <artifactId>libreeconomy-api</artifactId>
    <version>1.0.0</version>
    <scope>provided</scope>
</dependency>
```

The API library contains no external library dependencies.

Do not shade or relocate the API into your plugin.

Install the LibreEconomy server plugin separately and
declare the appropriate plugin dependency in plugin.yml.

See the [Developer Guide](docs/api/GETTING_STARTED.md)
for integration instructions.

### Monetary Representation

All native API monetary amounts use minor currency units,
represented as signed Java `long` values.

| Major units | Minor units |
|-------------|-------------|
| 0.01        | 1L          |
| 1.00        | 100L        |
| 10.50       | 1050L       |
| 500.00      | 50000L      |

The `Money` utility provides conversion methods:

```java
long amount = Money.toMinor("25.50");

BigDecimal major = Money.toMajor(amount);

String formatted = Money.format(amount);
```

Asynchronous API operations are recommended when interacting
with the Minecraft server thread.

Asynchronous completion callbacks are not guaranteed to execute
on the server thread.

## Building from Source

A Java 25 JDK and an internet connection for dependency
resolution are required.

### Windows

```powershell
.\gradlew.bat clean build
```

### Linux and macOS

```bash
./gradlew clean build
```

Generated artifacts are located in `build/libs/`.

The plugin JAR can be installed directly on a compatible server.
The sources JAR is intended for development and reference,
not server installation.

### Generate JavaDoc

Windows:

```powershell
.\gradlew.bat javadoc
```

Linux and macOS:

```bash
./gradlew javadoc
```

Generated documentation is available at:

`build/docs/javadoc/index.html`

## Documentation

### Server Administrators

- [Installation Guide](docs/INSTALLATION.md)
- [Configuration Reference](docs/CONFIGURATION.md)
- [Command Reference](docs/COMMANDS.md)
- [Permission Reference](docs/PERMISSIONS.md)
- [Personal Banking](docs/BANKING.md)
- [PlaceholderAPI Reference](docs/PLACEHOLDERS.md)
- [Database Storage](docs/DATABASE.md)
- [Graphical Interface](docs/GUI.md)

### Developers

- [Architecture Overview](docs/ARCHITECTURE.md)
- [Getting Started](docs/api/GETTING_STARTED.md)
- [Economy API](docs/api/ECONOMY_API.md)
- [Payment API](docs/api/PAYMENT_API.md)
- [Transactions and Auditing](docs/api/TRANSACTIONS.md)
- [Thread Safety](docs/api/THREAD_SAFETY.md)

## Project Status

LibreEconomy 1.0.0 is the initial public release.

The standalone developer API is distributed through
Maven Central.

The server plugin includes the native API and does not
require administrators to install a separate API JAR.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for development
guidelines and contribution requirements.

## Security

See [SECURITY.md](SECURITY.md) for vulnerability reporting
guidelines and security considerations.

## Author

Developed by **Space_Mex**.

## License

LibreEconomy is licensed under the MIT License.

See the [LICENSE](LICENSE) file for details.

Third-party dependencies retain their respective licenses.