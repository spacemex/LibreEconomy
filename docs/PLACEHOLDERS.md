# PlaceholderAPI Integration

LibreEconomy includes an internal PlaceholderAPI expansion
for displaying economy information in compatible plugins.

The expansion identifier is:

`libreeconomy`

## Requirements

- LibreEconomy.
- A compatible PlaceholderAPI installation.
- Enabled PlaceholderAPI integration.

No separate expansion download is required.

## Configuration

```yaml
Integrations:
  PlaceholderAPI:
    enabled: true
    refresh-seconds: 5
    maximum-cache-entries: 2048
    unavailable-value: "N/A"
```

Restart the server after changing integration settings.

## Wallet Placeholders

| Placeholder | Description | Example |
|-------------|-------------|---------|
| `%libreeconomy_balance%` | Raw wallet balance | `500.00` |
| `%libreeconomy_balance_formatted%` | Formatted wallet balance | `$500.00` |
| `%libreeconomy_wallet%` | Raw wallet balance | `500.00` |
| `%libreeconomy_wallet_formatted%` | Formatted wallet balance | `$500.00` |

The balance placeholders are aliases for the corresponding
wallet placeholders.

## Checking Placeholders

| Placeholder | Description | Example |
|-------------|-------------|---------|
| `%libreeconomy_checking%` | Raw checking balance | `-250.00` |
| `%libreeconomy_checking_formatted%` | Formatted checking balance | `-$250.00` |

Checking balances may be negative when outstanding debt exists.

## Savings Placeholders

| Placeholder | Description | Example |
|-------------|-------------|---------|
| `%libreeconomy_savings%` | Raw savings balance | `1000.00` |
| `%libreeconomy_savings_formatted%` | Formatted savings balance | `$1000.00` |

## Financial Status Placeholders

| Placeholder | Description | Example |
|-------------|-------------|---------|
| `%libreeconomy_debt%` | Outstanding checking debt | `250.00` |
| `%libreeconomy_has_debt%` | Whether checking debt exists | `true` |
| `%libreeconomy_net_worth%` | Combined account balances | `1250.00` |

### Debt

The debt placeholder returns a non-negative monetary amount.

A checking balance of -250.00 produces a debt value of 250.00.

A non-negative checking balance produces a debt value of 0.00.

### Net Worth

Net worth is calculated as:

`Wallet + Checking + Savings`

Stored balances from disabled account types are included.

## Payment Preference Placeholders

| Placeholder | Description | Example |
|-------------|-------------|---------|
| `%libreeconomy_payment_account%` | Effective payment source | `WALLET` |
| `%libreeconomy_accepts_payments%` | Effective incoming payment acceptance preference | `true` |
| `%libreeconomy_ignored_count%` | Number of ignored players | `3` |

Payment account values use uppercase account identifiers:

- `WALLET`
- `CHECKING`
- `SAVINGS`

The payment account placeholder represents the account
resolved against the current server payment policy.

It does not necessarily represent the player's
originally saved preference.

When individual incoming payment settings are disabled,
the acceptance placeholder returns true when preference
data is available.

This does not guarantee that a payment will succeed.
Global payment restrictions, account availability, payment
limits, and ignored-player relationships may still prevent it.

The ignored count represents stored entries even when
ignore enforcement is disabled.

## Global Configuration Placeholders

These placeholders do not require an associated player.

| Placeholder | Description | Default Example |
|-------------|-------------|-----------------|
| `%libreeconomy_checking_enabled%` | Whether checking accounts are enabled | `true` |
| `%libreeconomy_savings_enabled%` | Whether savings accounts are enabled | `true` |
| `%libreeconomy_payments_enabled%` | Whether voluntary payments are enabled | `true` |
| `%libreeconomy_currency_symbol%` | Configured currency symbol | `$` |
| `%libreeconomy_currency_singular%` | Singular currency name | `Dollar` |
| `%libreeconomy_currency_plural%` | Plural currency name | `Dollars` |

Global placeholders use the configuration captured
during plugin initialization.

They do not require a database query.

## Output Formatting

Raw monetary placeholders return decimal amounts in
major currency units.

Example:

`1250.50`

Formatted monetary placeholders apply the configured
currency symbol and placement.

Example:

`$1250.50`

When suffix formatting is enabled, an amount may appear as:

`1250.50 Coins`

Raw monetary placeholders do not contain grouping separators
or currency symbols.

Boolean placeholders return lowercase string values:

- `true`
- `false`

## Disabled Accounts

Disabling checking or savings accounts does not erase
their stored balances.

The corresponding balance placeholders continue
to display those stored values.

Use the global account availability placeholders to
determine whether an account type is currently enabled.

## Snapshot Cache

Player-specific placeholders use an asynchronously refreshed
snapshot cache instead of waiting for synchronous SQL queries.

### Refresh Interval

The `refresh-seconds` setting determines the minimum interval
between refresh attempts for an individual player.

Refreshes occur on demand when placeholders are requested.

There is no periodic refresh of every stored player account.

Supported values range from 1 to 3600 seconds.

### Maximum Cache Size

The `maximum-cache-entries` setting limits the number
of retained player snapshots.

When the cache reaches its capacity, the least recently
accessed entry that is not currently loading may be removed.

If every existing entry is loading, a new request may
temporarily return the unavailable value.

### Snapshot Expiration

The maximum permitted snapshot age is calculated as:

`max(30 seconds, refresh-seconds × 6)`

| Refresh Interval | Maximum Snapshot Age |
|------------------|----------------------|
| 1 second | 30 seconds |
| 5 seconds | 30 seconds |
| 10 seconds | 60 seconds |
| 30 seconds | 180 seconds |
| 60 seconds | 360 seconds |

Previously retrieved values may remain available
during refresh attempts.

Failed refreshes retain the previous snapshot until
its maximum permitted age is reached.

### Consistency

Account balances and payment preferences are retrieved
through separate database operations.

A snapshot does not represent a single atomic database read.

Placeholder values may temporarily differ from the
current stored account state.

## Unavailable Values

The configured unavailable value is returned when a
recognized placeholder cannot obtain its required data.

The default is:

`N/A`

Possible causes include:

- No associated player.
- Initial snapshot loading.
- Missing economy account.
- Expired snapshot data.
- Database refresh failure.
- Missing payment preference data.
- Cache capacity restrictions.

Unknown placeholder identifiers are not resolved by
LibreEconomy.

## Example Display

The following lines illustrate placeholders that may be used
in compatible scoreboard, menu, or hologram plugins:

```text
Wallet: %libreeconomy_wallet_formatted%
Checking: %libreeconomy_checking_formatted%
Savings: %libreeconomy_savings_formatted%
Debt: %libreeconomy_debt%
Net Worth: %libreeconomy_net_worth%
Payment Account: %libreeconomy_payment_account%
```

The exact configuration format depends on the plugin
displaying the placeholders.

### Partial Refresh Failures

Account balances and payment preferences are retrieved
through separate asynchronous database operations.

If account retrieval succeeds but payment preference
retrieval fails, the account snapshot remains available.

Payment preference placeholders return the configured
unavailable value until a subsequent successful refresh.

This behavior prevents payment preference retrieval
failures from unnecessarily invalidating balance displays.

## Important Limitations

Placeholder values are intended for display purposes.

Do not use them to:

- Authorize purchases.
- Verify sufficient funds.
- Determine whether a withdrawal will succeed.
- Enforce payment restrictions.
- Perform authoritative financial calculations.

Use LibreEconomy's native API or its Vault economy
provider for monetary operations.

## Troubleshooting

If placeholders are unavailable, verify that:

1. PlaceholderAPI is installed and enabled.
2. The LibreEconomy integration is enabled.
3. Expansion registration succeeded.
4. The placeholder identifier is correct.
5. The player has an existing economy account.
6. Database operations are completing successfully.

Check the server console for registration and
snapshot refresh errors.

## Related Documentation

- [Configuration](CONFIGURATION.md)
- [Personal Banking](BANKING.md)
- [Graphical Interface](GUI.md)