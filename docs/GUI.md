# Graphical Banking Interface

LibreEconomy provides configurable inventory-based menus
for personal banking and payment preference management.

The GUI is configured through:

`plugins/LibreEconomy/guis.yml`

Administrators may customize menu appearance and button
placement without recompiling the plugin.

## Opening the GUI

Players can open the banking interface using:

```text
/bank
```

Or its alias:

```text
/banking
```

Required permission:

`libre-economy.command.bank`

If GUI initialization fails, the banking command
displays personal account balances instead.

## Available Menus

LibreEconomy requires five predefined menu sections.

| Layout | Default Size | Purpose |
|--------|--------------|---------|
| `main` | 45 | Main banking navigation |
| `account` | 36 | Checking or savings management |
| `amount` | 36 | Transfer amount selection |
| `history` | 54 | Transaction history |
| `settings` | 27 | Payment preferences |

Layout identifiers are fixed by the implementation.

Additional custom menu identifiers are not automatically
loaded or made available.

Existing menus must retain their required configuration sections.

## Menu Properties

| Property | Required | Description |
|----------|----------|-------------|
| `size` | Yes | Number of inventory slots |
| `title` | No | Inventory title; defaults to LibreEconomy |
| `filler` | No | Decorative item placed in empty slots |
| `items` | Yes | Configured menu items and buttons |
| `entry-slots` | History only | Slots reserved for transaction entries |
| `entry` | History only | Transaction entry item template |

## Inventory Sizes

Supported inventory sizes are:

| Size | Rows |
|------|------|
| 9 | 1 |
| 18 | 2 |
| 27 | 3 |
| 36 | 4 |
| 45 | 5 |
| 54 | 6 |

Inventory sizes must be divisible by nine.

## Slot Indexing

Inventory slots use zero-based indexing.

A six-row inventory uses the following slot positions:

```text
 0   1   2   3   4   5   6   7   8
 9  10  11  12  13  14  15  16  17
18  19  20  21  22  23  24  25  26
27  28  29  30  31  32  33  34  35
36  37  38  39  40  41  42  43  44
45  46  47  48  49  50  51  52  53
```

The final valid slot is always the inventory size minus one.

Button slots must be unique within each layout.

History entry slots must not overlap configured button slots
or other history entry slots.

## Item Properties

Items support the following configuration properties:

| Property | Required | Description |
|----------|----------|-------------|
| `material` | Yes | Valid non-air Minecraft item material |
| `name` | No | Display name; defaults to a single space |
| `lore` | No | List of item description lines |
| `permission` | No | Additional permission requirement |
| `custom-model-data` | No | Numeric custom model data |
| `slot` | Buttons only | Zero-based inventory position |
| `action` | No | Menu action; defaults to NONE |
| `amount` | AMOUNT actions only | Positive preset transfer amount |

### Example Button

```yaml
deposit:
  slot: 11
  material: LIME_DYE
  name: "&aDeposit"
  lore:
    - "&7Transfer funds from your wallet."
    - "&eClick to continue."
  action: DEPOSIT
```

The item identifier, such as `deposit`, is used to
organize the configuration.

Its behavior is determined by the `action` property,
not the item identifier.

## Decorative Items

An item using the NONE action is non-interactive.

Example:

```yaml
summary:
  slot: 4
  material: PAPER
  name: "&eAccount Summary"
  lore:
    - "&7Wallet: &a{wallet}"
    - "&7Checking: &e{checking}"
    - "&7Savings: &b{savings}"
  action: NONE
```

Only placeholders available to the corresponding
menu will be replaced.

## Filler Items

A filler item is an optional decorative item used
to populate the inventory before buttons are rendered.

Example:

```yaml
filler:
  material: GRAY_STAINED_GLASS_PANE
  name: " "
```

Filler items do not require a slot or action.

Configured buttons and transaction entries replace
filler items at their assigned positions.

Filler items are not interactive.

The filler rendering path does not enforce
item-specific permission requirements.

## Custom Model Data

Items may define numeric custom model data:

```yaml
deposit:
  slot: 11
  material: PAPER
  custom-model-data: 1001.0
  name: "&aDeposit Funds"
  action: DEPOSIT
```

The supplied value is converted to a floating-point
custom model data component.

The value must be numeric and finite.

Custom model data alone does not change an item's appearance.

A compatible client resource pack must provide the
corresponding item model definition.

## Permissions

Individual buttons may require additional permissions.

Example:

```yaml
deposit:
  slot: 11
  material: LIME_DYE
  name: "&aVIP Deposit"
  permission: "example.banking.vip"
  action: DEPOSIT
```

Players without the specified permission do not
see the configured button.

The permission is checked again before the
interactive action executes.

An empty permission string indicates that no
additional item-specific permission is required.

History entry templates may also define permissions.

### Important

GUI item permissions do not automatically restrict
equivalent text commands or native API operations.

They should be treated as GUI presentation and
interaction restrictions rather than independent
financial authorization policies.

## Color Formatting

GUI titles, names, and lore support legacy Minecraft
color and formatting codes using ampersands.

Example:

```yaml
name: "&a&lDeposit"
lore:
  - "&7Current balance: &a{balance}"
```

Named placeholders are enclosed in braces.

Example:

`{wallet}`

These are LibreEconomy's internal GUI placeholders.

They are separate from PlaceholderAPI placeholders.

The GUI does not automatically resolve arbitrary
PlaceholderAPI expressions.

## Main Menu

Layout identifier: `main`

The main menu displays personal account balances and
provides access to other banking menus.

### Supported Actions

| Action | Description |
|--------|-------------|
| `NONE` | Decorative item |
| `CHECKING` | Open checking account management |
| `SAVINGS` | Open savings account management |
| `HISTORY` | Open transaction history |
| `SETTINGS` | Open payment preferences |
| `REFRESH` | Reload the main banking menu |
| `CLOSE` | Close the inventory |

### Item Placeholders

| Placeholder | Description |
|-------------|-------------|
| `{wallet}` | Formatted wallet balance |
| `{checking}` | Formatted checking balance or disabled label |
| `{savings}` | Formatted savings balance or disabled label |
| `{debt}` | Outstanding checking debt |

Checking and savings navigation buttons are hidden
when their corresponding account types are disabled.

The payment settings button is hidden when the player
does not possess the required payment permissions.

## Account Menu

Layout identifier: `account`

The same layout is used for checking and savings management.

### Supported Actions

| Action | Description |
|--------|-------------|
| `NONE` | Decorative item |
| `DEPOSIT` | Select an amount to transfer from wallet |
| `WITHDRAW` | Select an amount to transfer into wallet |
| `OTHER_BANK` | Transfer to the alternative banking account |
| `MAIN` | Return to the main banking menu |
| `CLOSE` | Close the inventory |

The OTHER_BANK action transfers between checking and savings.

It is hidden when the alternative account type is disabled.

### Item Placeholders

| Placeholder | Description |
|-------------|-------------|
| `{account}` | Selected account identifier |
| `{balance}` | Formatted selected account balance |
| `{wallet}` | Formatted wallet balance |
| `{checking}` | Formatted checking balance or disabled label |
| `{savings}` | Formatted savings balance or disabled label |
| `{debt}` | Outstanding checking debt |

Example account title:

```yaml
title: "&8Bank | {account}"
```

The selected account identifier is either CHECKING or SAVINGS.

## Amount Selection Menu

Layout identifier: `amount`

This menu allows players to select a transfer amount.

### Supported Actions

| Action | Description |
|--------|-------------|
| `NONE` | Decorative item |
| `AMOUNT` | Execute a preset transfer amount |
| `CUSTOM` | Request a custom transfer amount |
| `BACK` | Return to the originating account menu |
| `MAIN` | Return to the main banking menu |
| `CLOSE` | Close the inventory |

### Item Placeholders

| Placeholder | Description |
|-------------|-------------|
| `{source}` | Source account identifier |
| `{destination}` | Destination account identifier |
| `{wallet}` | Formatted wallet balance |
| `{checking}` | Formatted checking balance or disabled label |
| `{savings}` | Formatted savings balance or disabled label |
| `{debt}` | Outstanding checking debt |
| `{amount}` | Formatted preset amount for AMOUNT buttons |

### Preset Amounts

Preset amounts are expressed in major currency units.

They must be positive and exactly representable using
the two-decimal monetary scale.

Example:

```yaml
small:
  slot: 10
  material: GOLD_NUGGET
  name: "&a{amount}"
  lore:
    - "&7Click to transfer immediately."
  action: AMOUNT
  amount: 25.00
```

Preset buttons submit their monetary operation immediately.

There is no additional confirmation menu.

The default preset amounts are:

- 10.00
- 50.00
- 100.00
- 500.00
- 1000.00

These are configurable values, not fixed transaction limits.

### Custom Amounts

The CUSTOM action closes the inventory and stores
the selected transfer.

The player can then execute:

```text
/bank amount 125.50
```

Or cancel the selection using:

```text
/bank cancel
```

Custom selections expire after one minute.

Disconnecting or reopening the main banking menu
clears the player's pending selection.

A successfully submitted selection is consumed.

Pending custom transfers retain the additional permission
requirement of their originating GUI button.

The permission is evaluated again when the player submits
their custom amount.

If the permission has been revoked, the pending selection
is discarded.

Already submitted financial operations are not cancelled
by subsequent permission changes.

## Transaction History Menu

Layout identifier: `history`

The history menu retrieves up to one hundred recent
transaction records for the viewing player.

### Supported Actions

| Action | Description |
|--------|-------------|
| `NONE` | Decorative item |
| `PREVIOUS` | Navigate to the previous page |
| `NEXT` | Navigate to the next page |
| `MAIN` | Return to the main banking menu |
| `CLOSE` | Close the inventory |

Previous and next navigation buttons are hidden
when their destination pages are unavailable.

### Navigation Item Placeholders

| Placeholder | Description |
|-------------|-------------|
| `{page}` | Current page number |
| `{pages}` | Total number of pages |

### History Entry Slots

The `entry-slots` list determines both the positions
and number of transaction entries displayed per page.

Example:

```yaml
entry-slots:
  - 10
  - 11
  - 12
  - 13
  - 14
  - 15
  - 16
  - 19
  - 20
  - 21
  - 22
  - 23
  - 24
  - 25
```

This example displays fourteen entries per page.

At least one history entry slot is required.

The default history layout contains twenty-one entry slots.

### Transaction Entry Template

The `entry` configuration controls the appearance
of individual transaction records.

Example:

```yaml
entry:
  material: PAPER
  name: "&e{type} &8| &a{amount}"
  lore:
    - "&7Date: {date}"
    - "&7Source: {source-change}"
    - "&7Destination: {destination-change}"
    - "&7Reason: {reason}"
```

### Entry Placeholders

| Placeholder | Description |
|-------------|-------------|
| `{type}` | Transaction type |
| `{amount}` | Formatted transaction amount |
| `{date}` | Transaction timestamp in ISO-8601 format |
| `{source-change}` | Source account balance change |
| `{destination-change}` | Destination account balance change |
| `{reason}` | Transaction audit reason |

History entries are non-interactive.

Account changes belonging to other players are
replaced with the configured not-applicable label.

Administrators should consider the contents of
transaction audit reasons before displaying them
to players.

### History Pagination

Navigation reuses the originally retrieved
transaction snapshot.

Changing pages does not perform another history query.

Reopening the history menu retrieves a new snapshot.

## Payment Settings Menu

Layout identifier: `settings`

The settings menu allows players to inspect and
modify personal payment preferences.

Access requires:

- `libre-economy.command.bank`
- `libre-economy.command.pay`
- `libre-economy.command.pay.preferences`

### Supported Actions

| Action | Description |
|--------|-------------|
| `NONE` | Decorative item |
| `TOGGLE` | Toggle incoming payment acceptance |
| `CHANGE_SOURCE` | Cycle available payment account types |
| `MAIN` | Return to the main banking menu |
| `CLOSE` | Close the inventory |

The TOGGLE action is hidden when individual incoming
payment preferences are disabled.

The CHANGE_SOURCE action may remain visible when
payment account selection is disabled.

In that situation, clicking the button reports
that the preference cannot be modified.

### Item Placeholders

| Placeholder | Description |
|-------------|-------------|
| `{accepting}` | Formatted incoming payment acceptance status |
| `{ignored-count}` | Number of stored ignored players |
| `{ignore-enforcement}` | Formatted ignore enforcement status |
| `{source}` | Effective payment account identifier |

Ignore lists are managed using the corresponding
payment commands.

The current GUI displays ignore list information
but does not provide an interactive ignore list editor.

## Inventory Title Placeholders

Inventory titles are formatted when the inventory
is initially opened.

Only placeholders available at that time can
be used reliably.

| Layout | Available Title Placeholders |
|--------|-----------------------------|
| `main` | None |
| `account` | `{account}` |
| `amount` | `{source}`, `{destination}` |
| `history` | `{page}`, `{pages}` |
| `settings` | None |

The initial history inventory may display a question
mark for the total page count while data is loading.

Its title is not updated automatically after the
first history snapshot arrives.

Balance placeholders are intended for item names
and lore rather than inventory titles.

## Interaction Behavior

LibreEconomy-managed inventories prevent ordinary
item movement while open.

Supported menu actions use ordinary left-clicks.

The GUI also cancels inventory dragging and
other inventory movement interactions.

Button actions are deferred until a subsequent
server tick.

Menu ownership and interaction state are checked
before the action executes.

## Loading and Busy States

Database-backed menus initially display a loading indicator.

Menu actions remain unavailable while the account
or payment preference data is being retrieved.

Submitted GUI mutations place their originating
menu into a busy state.

Additional GUI mutations for the same player are
rejected while another GUI mutation remains pending.

Closing an inventory does not cancel an already
submitted financial operation.

Asynchronous completion handlers verify that an
inventory remains current before refreshing it.

## Customization Example

The following example replaces the `main` section
with a compact twenty-seven-slot layout.

Retain the other four required menu sections.

```yaml
main:
  size: 27
  title: "&8Personal Banking"

  filler:
    material: BLACK_STAINED_GLASS_PANE
    name: " "

  items:
    wallet:
      slot: 11
      material: EMERALD
      name: "&aWallet"
      lore:
        - "&7Balance: &a{wallet}"
      action: NONE

    checking:
      slot: 13
      material: GOLD_INGOT
      name: "&6Checking"
      lore:
        - "&7Balance: &e{checking}"
        - "&7Debt: &c{debt}"
      action: CHECKING

    savings:
      slot: 15
      material: DIAMOND
      name: "&bSavings"
      lore:
        - "&7Balance: &b{savings}"
      action: SAVINGS

    history:
      slot: 18
      material: PAPER
      name: "&eTransaction History"
      action: HISTORY

    settings:
      slot: 20
      material: BOOK
      name: "&ePayment Settings"
      action: SETTINGS

    refresh:
      slot: 22
      material: CLOCK
      name: "&aRefresh"
      action: REFRESH

    close:
      slot: 26
      material: BARRIER
      name: "&cClose"
      action: CLOSE
```

## Validation Errors

GUI initialization may fail when:

- A required menu section is missing.
- An inventory size is invalid.
- A material does not represent a valid non-air item.
- A slot is outside the inventory bounds.
- Multiple items use the same slot.
- A history entry overlaps a configured button.
- An unsupported action is specified.
- A preset amount is invalid.
- Custom model data is non-numeric or non-finite.
- Required history configuration is missing.

Validation errors include the affected configuration path
to assist with troubleshooting.

## Applying Configuration Changes

1. Stop the Minecraft server.
2. Back up `guis.yml`.
3. Modify the existing configuration.
4. Verify YAML indentation and slot assignments.
5. Start the server.
6. Check the console for validation errors.
7. Open and test the modified banking menus.

Existing GUI configurations are not automatically
merged with new bundled layouts.

Compare customized files against new defaults
when updating LibreEconomy.

## Related Documentation

- [Installation](INSTALLATION.md)
- [Configuration](CONFIGURATION.md)
- [Personal Banking](BANKING.md)
- [Commands](COMMANDS.md)
- [Permissions](PERMISSIONS.md)