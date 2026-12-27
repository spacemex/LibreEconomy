# Commands

LibreEconomy provides commands for balance inspection,
personal banking, player payments, payment preferences,
and administrative economy management.

## Command Syntax

Throughout this documentation:

- `<argument>` represents a required argument.
- `[argument]` represents an optional argument.
- `|` separates alternative argument values.

Do not include the surrounding brackets when executing commands.

### Monetary Arguments

Command monetary amounts are expressed in major currency units.

Valid examples:

```text
10
10.5
10.50
2500.00
```

Invalid examples:

```text
-10
$10.00
1,000.00
10.555
1e3
```

Commands require unsigned decimal values with no more than
two fractional digits.

Monetary arguments have a maximum length of 32 characters
and must fit within the supported monetary representation.

Amounts must generally be positive. The administrative
set command additionally accepts zero.

### Player Targets

Player names are resolved against online players and
known offline players.

Ambiguous offline names are rejected.

Commands do not automatically create missing economy
accounts for their targets.

### Account Types

| Account | Description |
|---------|-------------|
| `wallet` | Primary spending balance |
| `checking` | Personal checking balance, potentially including debt |
| `savings` | Personal savings balance |

Account names are case-insensitive.

## Balance Commands

Base permission: `libre-economy.command.balance`

Aliases: `/bal`

| Command | Description |
|---------|-------------|
| `/balance` | View your wallet balance |
| `/balance <player>` | View a specified player's wallet balance |

Providing an explicit player target requires:

`libre-economy.command.balance.others`

Players may view their own wallet balance without
providing a target.

Console senders must provide a player target.

### Examples

```text
/balance
/bal
/balance Steve
```

## Banking Commands

Permission: `libre-economy.command.bank`

Alias: `/banking`

Banking commands are restricted to players and operate
on their own personal economy accounts.

### Main Commands

| Command | Description |
|---------|-------------|
| `/bank` | Open the banking GUI |
| `/bank balance` | Display enabled personal account balances |
| `/bank deposit <account> <amount>` | Transfer wallet funds into a banking account |
| `/bank withdraw <account> <amount>` | Transfer banking funds into the wallet |
| `/bank transfer <source> <destination> <amount>` | Transfer funds between personal accounts |
| `/bank history [account]` | Display up to ten recent transaction records |

When the banking GUI is unavailable, `/bank` displays
personal account balances instead.

### Depositing Funds

Transfer money from the wallet into checking:

```text
/bank deposit checking 100.00
```

Transfer money from the wallet into savings:

```text
/bank deposit savings 250.00
```

Bank deposits do not directly create currency.

### Withdrawing Funds

Transfer money from checking into the wallet:

```text
/bank withdraw checking 50.00
```

Transfer money from savings into the wallet:

```text
/bank withdraw savings 25.00
```

Checking withdrawals may incur overdraft debt and fees.

Savings withdrawals require sufficient stored funds.

### Personal Transfers

Transfer funds directly between account types:

```text
/bank transfer checking savings 100.00
/bank transfer savings checking 50.00
/bank transfer wallet savings 250.00
```

The source and destination must be different enabled
account types.

### Transaction History

View history across all account types:

```text
/bank history
```

Filter history by account type:

```text
/bank history wallet
/bank history checking
/bank history savings
```

Transaction history includes both incoming and outgoing
transactions involving the requested account.

Historical records remain accessible for disabled account types.

Only balance changes belonging to the requesting player
are displayed.

### Custom GUI Amounts

The banking GUI supports custom monetary input through
the following commands:

| Command | Description |
|---------|-------------|
| `/bank amount <amount>` | Submit the amount for a pending GUI transfer |
| `/bank cancel` | Cancel the pending custom transfer |

A player must first select a custom transfer amount
through the banking GUI.

Pending selections expire after one minute.

Example:

```text
/bank amount 125.50
```

Cancelling a pending selection does not reverse or cancel
an already submitted monetary transaction.

These commands are intentionally excluded from ordinary
banking subcommand suggestions.

## Player Payments

Base permission: `libre-economy.command.pay`

Player payments are restricted to players.

### Sending Money

| Command | Description |
|---------|-------------|
| `/pay <player> <amount>` | Send a payment |
| `/pay send <player> <amount>` | Send a payment using explicit command syntax |

Examples:

```text
/pay Steve 50.00
/pay send Alex 125.50
```

Payments use the sender's effective payment account.

Recipients receive payments into their wallets, subject
to automatic debt recovery.

Players cannot pay themselves.

Payments may be rejected because of:

- Disabled payment functionality.
- Disabled account types.
- Missing economy accounts.
- Invalid payment amounts.
- Configured payment limits.
- Insufficient funds.
- Overdraft restrictions.
- Offline payment restrictions.
- Recipient acceptance preferences.
- Enforced ignore lists.

### Reserved Player Names

Some player names may conflict with payment subcommands.

Use the explicit send syntax to target these players.

For example, to pay a player named Account:

```text
/pay send Account 10.00
```

### Payment Preferences

Additional permission:

`libre-economy.command.pay.preferences`

| Command | Description |
|---------|-------------|
| `/pay toggle` | Toggle incoming payment acceptance |
| `/pay ignore <player>` | Add a player to your payment ignore list |
| `/pay unignore <player>` | Remove a player from your ignore list |
| `/pay unignore <uuid>` | Remove an ignore entry using a UUID |
| `/pay ignored [page]` | Display a page of ignored players |
| `/pay settings` | Display current payment settings |
| `/pay account [account]` | View settings or select a payment account |

### Incoming Payments

```text
/pay toggle
```

Toggles the player's stored incoming payment preference.

This command is unavailable when individual payment
acceptance settings are disabled by server policy.

Disabling incoming payments does not prevent the player
from sending payments.

Other payment restrictions may still apply.

### Ignoring Players

```text
/pay ignore Steve
```

When ignore enforcement is enabled, payments between the
two players are blocked in both directions.

Remove an ignore entry:

```text
/pay unignore Steve
```

When the player's name is unavailable, the UUID may
be used to remove the entry.

### Viewing Ignored Players

```text
/pay ignored
/pay ignored 2
```

Ignore lists are displayed in pages of ten entries.

Page numbering starts at one.

Unknown player names are displayed using their UUIDs.

### Payment Settings

```text
/pay settings
```

Displays:

- Effective incoming payment acceptance.
- Number of ignored players.
- Whether ignore enforcement is enabled.
- Effective payment account.

### Selecting a Payment Account

```text
/pay account wallet
/pay account checking
/pay account savings
```

The selected account must be enabled by server configuration.

Account selection must also be permitted by the
current payment policy.

Changing this preference does not move existing funds.

## Administrative Commands

Base command: `/eco`

Alias: `/economy`

Administrative commands may be executed by players
or other authorized command senders, including the console.

Each administrative action has its own permission.

| Command | Permission |
|---------|------------|
| `/eco give <player> <amount>` | `libre-economy.command.eco.give` |
| `/eco take <player> <amount>` | `libre-economy.command.eco.take` |
| `/eco set <player> <amount>` | `libre-economy.command.eco.set` |
| `/eco reset <player>` | `libre-economy.command.eco.reset` |
| `/eco debt <player>` | `libre-economy.command.eco.debt` |
| `/eco forgive <player> <amount>` | `libre-economy.command.eco.forgive` |

### Give

```text
/eco give Steve 100.00
```

Deposits funds into the player's wallet.

Automatic debt recovery may reduce the net wallet credit.

### Take

```text
/eco take Steve 50.00
```

Withdraws funds from the player's wallet.

Fails when the wallet contains insufficient funds.

### Set

```text
/eco set Steve 1000.00
```

Assigns the player's wallet an exact non-negative balance.

This operation does not trigger automatic debt recovery.

Setting a wallet balance to zero is supported:

```text
/eco set Steve 0
```

### Reset

```text
/eco reset Steve
```

Sets the player's wallet balance to the configured
starting wallet balance.

Checking and savings balances remain unchanged.

Outstanding checking debt is not forgiven.

### Debt

```text
/eco debt Steve
```

Displays the player's outstanding checking debt as
a non-negative monetary amount.

### Forgive

```text
/eco forgive Steve 100.00
```

Reduces outstanding checking debt by the specified amount
without withdrawing funds from another account.

The requested amount must be positive and cannot exceed
the player's outstanding debt.

Debt forgiveness remains available when checking
accounts are disabled.

## Administrative Auditing

Successful administrative monetary operations are logged
to the server console.

Monetary balance changes are also associated with
administrative transaction metadata.

A balance assignment that does not change the stored
balance may succeed without generating a new ledger entry.

Audit metadata identifies the initiating player or
command sender and the requested administrative action.

## Tab Completion

LibreEconomy provides context-sensitive command suggestions.

Suggestions may include:

- Online player names.
- Permitted administrative actions.
- Personal banking subcommands.
- Enabled account types.
- Payment preference subcommands.
- Permitted payment source accounts.

Offline players may still be valid command targets even
when their names are not suggested.

Tab completion is provided for convenience and does not
replace command permission checks or transaction validation.

## Related Documentation

- [Permissions](PERMISSIONS.md)
- [Configuration](CONFIGURATION.md)
- [Installation](INSTALLATION.md)