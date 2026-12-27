# Configuration

LibreEconomy is configured through YAML files located in:

`plugins/LibreEconomy/`

Configuration settings are loaded during plugin initialization.
Restart the server after making changes.

## Monetary Values

All monetary values in configuration files use major currency units.

| Configuration Value | Internal Value |
|---------------------|----------------|
| 0.01 | 1 |
| 1.00 | 100 |
| 25.50 | 2550 |
| 500.00 | 50000 |

LibreEconomy internally stores monetary values as signed
64-bit integers representing minor currency units.

Configuration monetary values are rounded to two decimal
places using HALF_UP rounding.

Negative monetary configuration values are prohibited unless
a setting explicitly supports `-1` as an unlimited sentinel.

## Optional Integrations

### Vault

Configuration path: `Integrations.Vault`

```yaml
Integrations:
  Vault:
    enabled: true
```

| Setting | Default | Description |
|---------|---------|-------------|
| `enabled` | `true` | Enables registration of the Vault economy provider |

Disabling Vault does not disable native economy functionality.

LibreEconomy will not replace another registered Vault
economy provider.

### PlaceholderAPI

Configuration path: `Integrations.PlaceholderAPI`

```yaml
Integrations:
  PlaceholderAPI:
    enabled: true
    refresh-seconds: 5
    maximum-cache-entries: 2048
    unavailable-value: "N/A"
```

| Setting | Default | Description |
|---------|---------|-------------|
| `enabled` | `true` | Enables the internal PlaceholderAPI expansion |
| `refresh-seconds` | `5` | Minimum interval between player snapshot refresh attempts |
| `maximum-cache-entries` | `2048` | Maximum number of cached player snapshots |
| `unavailable-value` | `"N/A"` | Returned when required player data is unavailable |

The refresh interval must be between 1 and 3600 seconds.

The maximum cache size must be positive.

Snapshots are refreshed on demand when placeholders are requested.

Previously retrieved values may remain available while a refresh
is pending. The maximum permitted snapshot age is the greater
of 30 seconds or six times the refresh interval.

Placeholder snapshots are intended for display purposes and
must not be treated as authoritative transaction balances.

## Economy Settings

Configuration path: `Economy.Settings`

```yaml
Economy:
  Settings:
    savings: true
    checking: true
    first-join-balance: 500.00
```

| Setting | Default | Description |
|---------|---------|-------------|
| `savings` | `true` | Enables personal savings accounts |
| `checking` | `true` | Enables personal checking accounts |
| `first-join-balance` | `500.00` | Starting wallet balance for newly created accounts |

The wallet is always enabled.

Disabling checking or savings accounts does not delete
their existing balances.

Disabled accounts cannot participate in ordinary monetary
operations, but their stored balances and historical
transactions remain accessible.

Disabling checking accounts also disables overdrafts
and automatic debt recovery.

Disabling savings accounts also disables savings interest.

Changing the starting balance does not modify existing
player accounts.

## Currency Formatting

Configuration path: `Economy.Currency`

```yaml
Economy:
  Currency:
    symbol: "$"
    singular: "Dollar"
    plural: "Dollars"
    suffix: false
```

| Setting | Default | Description |
|---------|---------|-------------|
| `symbol` | `"$"` | Symbol displayed with formatted monetary values |
| `singular` | `"Dollar"` | Singular currency name |
| `plural` | `"Dollars"` | Plural currency name |
| `suffix` | `false` | Places the currency symbol after the amount |

Currency settings affect presentation only.

They do not change stored monetary values or the internal
two-decimal currency scale.

### Example: Coins

```yaml
Economy:
  Currency:
    symbol: " Coins"
    singular: "Coin"
    plural: "Coins"
    suffix: true
```

A balance of 125.50 will be displayed as:

`125.50 Coins`

## Player Payments

Configuration path: `Economy.Payments`

```yaml
Economy:
  Payments:
    enabled: true
    require-checking: false
    min-pay-amount: 0.01
    max-pay-amount: -1
    allow-offline-payments: true
    allow-overdraft-payments: true
    honor-ignored-list: true
    allow-player-toggle: true
    default-accept-payments: true
    allow-player-account-selection: true
    default-payment-account: WALLET
```

| Setting | Default | Description |
|---------|---------|-------------|
| `enabled` | `true` | Enables voluntary player payments |
| `require-checking` | `false` | Requires payments to originate from checking accounts |
| `min-pay-amount` | `0.01` | Minimum permitted payment amount |
| `max-pay-amount` | `-1` | Maximum payment amount; -1 means unlimited |
| `allow-offline-payments` | `true` | Allows payments to offline recipients |
| `allow-overdraft-payments` | `true` | Allows checking payments to incur overdraft debt |
| `honor-ignored-list` | `true` | Enforces player payment ignore lists |
| `allow-player-toggle` | `true` | Allows players to disable incoming payments |
| `default-accept-payments` | `true` | Default acceptance preference for players without a saved setting |
| `allow-player-account-selection` | `true` | Allows players to select their payment source |
| `default-payment-account` | `WALLET` | Default payment source when no valid preference applies |

### Payment Amount Validation

The minimum payment amount must be positive.

The maximum payment amount must either be:

- `-1`, representing no configured maximum.
- An amount greater than or equal to the minimum.

### Payment Account Selection

Supported payment account types:

- `WALLET`
- `CHECKING`
- `SAVINGS`

The effective payment source is resolved in the following order:

1. Checking, when `require-checking` is enabled.
2. The player's saved preference, when individual selection
   is allowed and the selected account is enabled.
3. The configured default payment account, when enabled.
4. The wallet as a fallback.

If checking is mandatory but checking accounts are disabled,
payments will fail.

Mandatory checking payments override individual account selection.

Changing a player's payment preference does not transfer money
between accounts.

Recipients always receive payments into their wallets.

### Offline Payments

When offline payments are disabled, recipients must be online
on the local server when the payment is submitted.

A player must have an existing economy account to participate
in a payment.

### Overdraft Payments

Enabling overdraft payments does not independently enable
checking overdrafts.

The checking account policy must also permit overdrafts.

Applicable overdraft fees are charged according to the
checking policy.

### Incoming Payment Preferences

When `allow-player-toggle` is enabled, a recipient may
reject incoming voluntary payments.

When disabled, saved acceptance preferences are ignored.

The default acceptance preference applies only when the
player does not have an explicitly saved preference.

### Ignore Lists

When ignore enforcement is enabled, payments are blocked
if either participant has ignored the other.

Disabling enforcement does not delete saved ignore lists.

### Native API Operations

Payment settings apply to voluntary player payments.

Ordinary economy API transfers and Vault deposits or withdrawals
do not enforce these voluntary payment restrictions.

## Checking Accounts

Configuration path: `Economy.Banking.Checking`

```yaml
Economy:
  Banking:
    Checking:
      allow-overdraft: true
      max-overdraft: 10000.00
      overdraft-fee: 100.00
      attempt-auto-collect: true
```

| Setting | Default | Description |
|---------|---------|-------------|
| `allow-overdraft` | `true` | Allows checking accounts to incur debt |
| `max-overdraft` | `10000.00` | Maximum permitted debt before applying the overdraft fee |
| `overdraft-fee` | `100.00` | Fee charged for an applicable overdraft debit |
| `attempt-auto-collect` | `true` | Automatically repays checking debt using eligible incoming wallet funds |

### Overdraft Limits

The maximum overdraft is a soft limit.

The debt limit is evaluated before an applicable overdraft
fee is charged.

For example:

| Property | Amount |
|----------|--------|
| Starting checking balance | 0.00 |
| Maximum overdraft | 1000.00 |
| Requested withdrawal | 1000.00 |
| Overdraft fee | 100.00 |
| Resulting checking balance | -1100.00 |

The fee may cause outstanding debt to exceed the configured
maximum overdraft.

Additional debits are rejected when they would exceed the
permitted debt limit before fees.

### Overdraft Fees

An applicable checking debit that results in a negative balance
incurs the configured fee.

Set the fee to `0.00` to disable overdraft fees.

### Automatic Debt Recovery

When enabled, eligible incoming wallet funds are used to repay
outstanding checking debt.

Eligible operations include:

- Native API wallet deposits.
- Vault wallet deposits.
- Incoming player payments.
- Eligible transfers into the wallet.

Automatic debt recovery does not apply to:

- Direct balance assignment.
- Transfers from a player's own checking account into their wallet.

Recovery is limited by:

- Outstanding checking debt.
- Available wallet funds.
- The incoming monetary amount.

For example, receiving 50.00 while owing 200.00 may result
in the entire incoming payment being applied toward debt.

Existing wallet funds are not automatically collected beyond
the incoming amount by this operation.

## Savings Accounts

Configuration path: `Economy.Banking.Savings`

```yaml
Economy:
  Banking:
    Savings:
      allow-interest: true
      require-permission: true
      enforce-online-only: false
      rate: 0.3
      timer: 72000
      minimum-balance: 100.00
      maximum-eligible-balance: 100000.00
      maximum-interest-payment: 500.00
      apply-interest-to-debt: true
      disallow-with-debt: true
```

| Setting | Default | Description |
|---------|---------|-------------|
| `allow-interest` | `true` | Enables savings interest |
| `require-permission` | `true` | Requires the savings interest permission |
| `enforce-online-only` | `false` | Restricts interest eligibility to online players |
| `rate` | `0.3` | Percentage awarded per interest interval |
| `timer` | `72000` | Interest interval in nominal server ticks |
| `minimum-balance` | `100.00` | Minimum eligible savings balance |
| `maximum-eligible-balance` | `100000.00` | Maximum balance used to calculate interest |
| `maximum-interest-payment` | `500.00` | Maximum interest calculated per interval |
| `apply-interest-to-debt` | `true` | Allocates interest toward checking debt first |
| `disallow-with-debt` | `true` | Prevents savings credits when debt exists at the beginning of the calculation |

### Interest Interval

The configured timer uses nominal Minecraft server ticks.

It is converted to elapsed seconds using 20 ticks per second,
rounded upward to the next whole second when necessary.

| Timer | Interval |
|-------|----------|
| `1200` | 1 minute |
| `6000` | 5 minutes |
| `12000` | 10 minutes |
| `36000` | 30 minutes |
| `72000` | 1 hour |
| `1728000` | 24 hours |

Interest scheduling is persisted in the database.

An account without an existing interest timestamp receives an
initial timestamp before becoming eligible for an interest payout.

Missed intervals do not accumulate multiple catch-up payments.

### Interest Calculation

Interest is calculated using the eligible savings balance:

`Interest = Eligible Balance × Rate ÷ 100`

The calculated amount is rounded down to whole minor currency
units and restricted by the configured maximum payment.

For example:

| Eligible Balance | Rate | Interest |
|------------------|------|----------|
| 100.00 | 0.3% | 0.30 |
| 1000.00 | 0.3% | 3.00 |
| 10000.00 | 0.3% | 30.00 |
| 100000.00 | 0.3% | 300.00 |

Set `maximum-eligible-balance` to `-1` to remove the eligible
balance limit.

Set `maximum-interest-payment` to `-1` to remove the configured
interest payment limit.

Internal monetary representation limits still apply.

### Interest Permissions

When `require-permission` is enabled, players require:

`libre-economy.banking.savings.interest`

Online players are evaluated through Bukkit permission checks.

Offline players require an available implementation of the
native OfflineInterestPermission service.

If offline permission verification is unavailable, offline
players cannot receive permission-restricted interest.

### Interest and Debt

The following table describes interest allocation when
outstanding checking debt exists:

| Apply Interest to Debt | Disallow with Debt | Behavior |
|------------------------|--------------------|----------|
| `true` | `true` | Repay debt; discard any excess interest |
| `true` | `false` | Repay debt; credit remaining interest to savings |
| `false` | `true` | No interest awarded |
| `false` | `false` | Credit interest to savings without repaying debt |

When savings credits are prohibited due to debt, the decision
is based on debt at the beginning of the calculation.

Completely repaying the debt during that calculation does
not make the remaining interest eligible for a savings credit.

## Database Storage

Configuration path: `Storage`

### SQLite

```yaml
Storage:
  type: SQLITE
```

SQLite is the default backend.

It stores economy data in:

`plugins/LibreEconomy/libre_economy.db`

SQLite uses a single pooled database connection, foreign key
enforcement, and write-ahead logging.

Remote database connection settings are ignored.

### MySQL and MariaDB

Supported remote storage types:

- `MYSQL`
- `MARIADB`

Both use the MariaDB JDBC driver.

Example remote database configuration:

```yaml
Storage:
  type: MARIADB
  mysql:
    url: "jdbc:mariadb://localhost:3306/libreeconomy"
    username: "libreeconomy"
    password: "replace-with-your-password"
    pool-size: 4
```

The connection credentials above are examples and must be
replaced with your actual database settings.

| Setting | Default | Description |
|---------|---------|-------------|
| `type` | `SQLITE` | Database backend |
| `mysql.url` | Server-specific | Remote JDBC connection URL |
| `mysql.username` | Server-specific | Database username |
| `mysql.password` | Server-specific | Database password |
| `mysql.pool-size` | `4` | Maximum number of pooled remote connections |
| `autosave-interval` | `30` | Reserved for future functionality |

The remote connection URL must not be empty.

Remote connection pool sizes are restricted to a minimum of one.

Although remote storage supports multiple connections,
LibreEconomy's asynchronous database executor uses a single
worker thread.

Synchronous operations may use separate pooled connections.

### Autosaving

The `autosave-interval` setting is currently reserved and
does not control monetary persistence.

Monetary operations are committed directly through database
transactions.

### Changing Storage Backends

Changing the configured backend does not transfer data
between databases.

Back up your existing database and arrange a compatible
data migration before switching storage backends.

Never delete your original database until the transferred
data has been verified.

## Customizing Messages

Messages are configured in `messages.yml`.

Supported formatting includes:

- Legacy Minecraft color codes using ampersands.
- Named placeholders enclosed in braces.
- A configurable message prefix.

Example:

```yaml
prefix: "&8[&aLibreEconomy&8] "
```

Retain the expected placeholder names when customizing messages.

Missing message entries inherit bundled defaults when available.

## Customizing GUI Layouts

Inventory menus are configured in `guis.yml`.

Supported customization includes:

- Inventory titles.
- Inventory sizes.
- Item materials.
- Item names and lore.
- Button positions.
- Permission requirements.
- Custom model data.
- Preset monetary amounts.
- History entry positions.

Inventory sizes must be between 9 and 54 slots and divisible
by 9.

Slots use zero-based indexing and must be unique within
their layout.

Actions must be supported by the corresponding menu.

Invalid GUI configurations may prevent GUI initialization.
Text-based banking commands remain available.

## Related Documentation

- [Installation](INSTALLATION.md)
- [Commands](COMMANDS.md)
- [Permissions](PERMISSIONS.md)