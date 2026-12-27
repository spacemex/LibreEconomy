# Permissions

LibreEconomy uses Bukkit permission nodes to control access
to economy commands, banking, payment preferences,
administrative operations, and savings interest.

Permissions can be managed using the server's permission
system or a compatible permissions plugin.

## Permission Defaults

| Default | Meaning |
|---------|---------|
| `true` | Granted to all players by default |
| `false` | Not granted directly by default |
| `op` | Granted to server operators by default |

Permissions may also be inherited from parent permission nodes.

For example, savings interest has a default of false,
but is included in the LibreEconomy administrator wildcard.

## General Permissions

| Permission | Default | Description |
|------------|---------|-------------|
| `libre-economy.command.balance` | `true` | Access wallet balance commands |
| `libre-economy.command.balance.others` | `op` | Query explicitly targeted player balances |
| `libre-economy.command.bank` | `true` | Access personal banking commands and menus |

The balance permission is required to access the
balance command.

The additional balance.others permission is required
when explicitly specifying a player target.

## Player Payment Permissions

| Permission | Default | Description |
|------------|---------|-------------|
| `libre-economy.command.pay` | `true` | Access voluntary player payment commands |
| `libre-economy.command.pay.preferences` | `true` | View and manage personal payment preferences |

The base payment permission is required to access
the payment command.

The preferences permission additionally controls:

- Incoming payment toggling.
- Ignoring players.
- Removing ignored players.
- Viewing ignored players.
- Viewing payment settings.
- Changing the payment account.

Access to payment preferences through the banking GUI
requires banking permission and both payment permissions.

## Savings Interest Permission

| Permission | Default | Description |
|------------|---------|-------------|
| `libre-economy.banking.savings.interest` | `false` | Allows the player to receive savings interest |

This permission is enforced when:

```yaml
Economy:
  Banking:
    Savings:
      require-permission: true
```

Receiving interest also depends on account balance,
interest scheduling, online restrictions, outstanding debt,
and other configured savings policies.

Possessing the permission does not guarantee a payout.

### Offline Interest Permissions

Bukkit permission checks are used for online players.

When permission enforcement is enabled, offline players
require an offline permission provider registered through
LibreEconomy's OfflineInterestPermission interface.

Installing a permission plugin alone does not guarantee
offline interest permission resolution.

An appropriate integration must supply that native service.

## Administrative Permissions

| Permission | Default | Description |
|------------|---------|-------------|
| `libre-economy.command.eco.give` | `op` | Deposit funds into player wallets |
| `libre-economy.command.eco.take` | `op` | Withdraw funds from player wallets |
| `libre-economy.command.eco.set` | `op` | Assign exact wallet balances |
| `libre-economy.command.eco.reset` | `op` | Reset wallet balances |
| `libre-economy.command.eco.debt` | `op` | Inspect outstanding player debt |
| `libre-economy.command.eco.forgive` | `op` | Forgive outstanding checking debt |

Administrative actions should be granted only to
trusted server administrators.

Give, set, reset, and forgive operations can increase
the total amount of money represented by player balances.

Take and applicable overdraft fees remove currency
from player balances.

## Wildcard Permissions

### Economy Administration

Permission:

`libre-economy.command.eco.*`

Default: `op`

Grants the following child permissions:

```text
libre-economy.command.eco.*
├── libre-economy.command.eco.give
├── libre-economy.command.eco.take
├── libre-economy.command.eco.set
├── libre-economy.command.eco.reset
├── libre-economy.command.eco.debt
└── libre-economy.command.eco.forgive
```

This wildcard grants access to all administrative
economy actions.

### Full LibreEconomy Access

Permission:

`libre-economy.*`

Default: `op`

Grants all currently declared LibreEconomy permissions
through the following child hierarchy:

```text
libre-economy.*
├── libre-economy.command.balance
├── libre-economy.command.balance.others
├── libre-economy.command.bank
├── libre-economy.command.pay
├── libre-economy.command.pay.preferences
├── libre-economy.banking.savings.interest
└── libre-economy.command.eco.*
    ├── libre-economy.command.eco.give
    ├── libre-economy.command.eco.take
    ├── libre-economy.command.eco.set
    ├── libre-economy.command.eco.reset
    ├── libre-economy.command.eco.debt
    └── libre-economy.command.eco.forgive
```

Avoid granting this wildcard to ordinary players.

## Recommended Permission Groups

The following groups are examples for server administrators.

LibreEconomy does not automatically create these groups.

### Default Player

```text
libre-economy.command.balance
libre-economy.command.bank
libre-economy.command.pay
libre-economy.command.pay.preferences
```

Allows normal economy and personal banking functionality.

These permissions are already granted by default.

### Interest-Eligible Player

Inherits the default player permissions and receives:

```text
libre-economy.banking.savings.interest
```

Allows the player to receive savings interest when
other eligibility requirements are satisfied.

### Economy Moderator

Inherits the default player permissions and receives:

```text
libre-economy.command.balance.others
libre-economy.command.eco.debt
```

Allows inspection of wallet balances and outstanding
checking debt without granting balance mutation permissions.

### Economy Administrator

Inherits the default player permissions and receives:

```text
libre-economy.command.balance.others
libre-economy.command.eco.*
```

Allows administrative economy management without
requiring the complete LibreEconomy wildcard.

### Full Administrator

```text
libre-economy.*
```

Grants all currently declared plugin permissions.

## GUI Permissions

Individual GUI items may specify an additional permission
requirement in `guis.yml`.

Example item permission:

```yaml
permission: "example.banking.vip"
```

An empty permission string indicates that no additional
item-specific permission is required.

GUI item permissions are evaluated when items are rendered
and again before interactive actions execute.

### Important

GUI item permissions control GUI item visibility and
interaction only.

They do not automatically restrict equivalent text commands
or native API operations.

For example, hiding a savings transfer button behind a
custom permission does not independently prevent a player
from using the equivalent banking command.

Use server-wide account configuration and command permissions
when enforcing access restrictions.

## Configuration Restrictions

Permissions do not override server economy policies.

For example:

- Banking permission does not enable disabled account types.
- Payment permission does not enable disabled payments.
- Payment preference permission does not override disabled
  account selection.
- Savings interest permission does not override disabled interest.
- Administrative withdrawal permission does not allow
  negative wallet balances.

Business rules remain enforced by the underlying economy
implementation.

## Native Developer API

Native economy API methods are intended for trusted
server-side plugin integrations.

The API does not automatically enforce the command permissions
associated with player-facing commands.

Third-party developers are responsible for performing appropriate
authorization checks before exposing monetary operations
to players.

## Related Documentation

- [Commands](COMMANDS.md)
- [Configuration](CONFIGURATION.md)
- [Installation](INSTALLATION.md)