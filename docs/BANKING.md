# Personal Banking

LibreEconomy provides a personal banking system consisting of
wallet, checking, and savings accounts.

Each player owns an independent set of balances associated
with their unique player identifier.

## Account Types

| Account | Can Be Disabled | Supports Debt | Supports Interest |
|---------|-----------------|---------------|-------------------|
| Wallet | No | No | No |
| Checking | Yes | Configurable | No |
| Savings | Yes | No | Configurable |

### Wallet

The wallet represents the player's primary spending balance.

It is used by:

- Vault-compatible plugins.
- Administrative economy commands.
- Incoming player payments.
- The default player payment source.

Wallet balances cannot become negative.

### Checking

Checking accounts provide an optional borrowing mechanism
through configurable overdraft policies.

A negative checking balance represents outstanding debt.

Players may transfer funds between checking, savings,
and their wallet.

### Savings

Savings accounts allow players to store funds separately
from their primary spending balance.

When enabled, savings accounts may earn periodic interest
according to the server's savings policy.

Savings balances cannot become negative.

## Account Initialization

Newly created economy accounts receive the configured
starting wallet balance.

The default starting balances are:

| Account | Balance |
|---------|---------|
| Wallet | 500.00 |
| Checking | 0.00 |
| Savings | 0.00 |

Existing accounts are not reset when a player reconnects.

Changing the configured starting balance affects only
newly created accounts and administrative reset operations.

## Personal Transfers

Personal banking transfers move funds between accounts
belonging to the same player.

Supported transfer directions include:

- Wallet to checking.
- Wallet to savings.
- Checking to wallet.
- Checking to savings.
- Savings to wallet.
- Savings to checking.

Both account types must be enabled.

Transfers between identical account types are rejected.

Transfers do not directly create or destroy currency.
However, associated fees may reduce the player's net worth.

## Checking Overdrafts

An overdraft allows a checking account to spend more
than its currently available balance.

Overdraft behavior is controlled by:

```yaml
Economy:
  Banking:
    Checking:
      allow-overdraft: true
      max-overdraft: 10000.00
      overdraft-fee: 100.00
      attempt-auto-collect: true
```

### Example: Ordinary Checking Withdrawal

| Property | Amount |
|----------|--------|
| Initial checking balance | 500.00 |
| Withdrawal | 200.00 |
| Overdraft fee | 0.00 |
| Final checking balance | 300.00 |

No overdraft fee is charged because the resulting
checking balance is not negative.

### Example: Overdraft Withdrawal

| Property | Amount |
|----------|--------|
| Initial checking balance | 50.00 |
| Withdrawal | 200.00 |
| Balance before fee | -150.00 |
| Overdraft fee | 100.00 |
| Final checking balance | -250.00 |

The destination account receives the requested 200.00.

The checking account incurs 250.00 in outstanding debt.

### Soft Overdraft Limit

The configured maximum overdraft is evaluated before
applying the overdraft fee.

For example:

| Property | Amount |
|----------|--------|
| Initial checking balance | 0.00 |
| Maximum overdraft | 1000.00 |
| Withdrawal | 1000.00 |
| Overdraft fee | 100.00 |
| Final checking balance | -1100.00 |

The final balance may exceed the configured debt limit
because the fee is applied after debit validation.

Further checking debits are rejected when the resulting
balance would exceed the allowed debt before fees.

### Repeated Overdraft Fees

An additional applicable fee is charged whenever an
eligible checking debit results in a negative balance.

The fee is not limited to the first transaction that
creates outstanding debt.

Set `overdraft-fee` to `0.00` to disable these fees.

## Debt Recovery

Checking debt may be repaid through direct account
transfers or automatic debt recovery.

### Manual Repayment

Players may transfer funds from their wallet into
their checking account:

```text
/bank deposit checking 100.00
```

If the checking account contains outstanding debt,
the deposit reduces that debt.

For example:

| Property | Amount |
|----------|--------|
| Initial checking balance | -250.00 |
| Wallet deposit | 100.00 |
| Final checking balance | -150.00 |

### Automatic Debt Recovery

When automatic collection is enabled, eligible incoming
wallet funds are redirected toward outstanding checking debt.

Eligible operations include:

- Native API wallet deposits.
- Vault wallet deposits.
- Incoming player payments.
- Eligible transfers into the wallet.

The collection amount is calculated as the smallest of:

- Outstanding checking debt.
- Available wallet funds after the incoming credit.
- The incoming monetary amount.

### Example: Partial Debt Repayment

| Property | Amount |
|----------|--------|
| Initial wallet balance | 100.00 |
| Initial checking balance | -200.00 |
| Incoming wallet payment | 50.00 |
| Automatic debt repayment | 50.00 |
| Final wallet balance | 100.00 |
| Final checking balance | -150.00 |

The entire incoming amount is used to repay debt.

### Example: Complete Debt Repayment

| Property | Amount |
|----------|--------|
| Initial wallet balance | 100.00 |
| Initial checking balance | -200.00 |
| Incoming wallet payment | 300.00 |
| Automatic debt repayment | 200.00 |
| Final wallet balance | 200.00 |
| Final checking balance | 0.00 |

Remaining funds stay in the wallet after the debt
has been repaid.

### Excluded Operations

Automatic debt recovery does not apply to:

- Direct balance assignment.
- Administrative balance resets.
- Transfers from personal checking into the wallet.

Excluding checking-to-wallet transfers prevents borrowed
funds from being immediately redirected back into the
checking account that supplied them.

Automatic recovery does not periodically withdraw
existing wallet funds.

It occurs as part of eligible incoming wallet transactions.

## Administrative Debt Forgiveness

Authorized administrators may remove checking debt:

```text
/eco forgive Steve 100.00
```

Debt forgiveness does not withdraw funds from another account.

The requested amount must be positive and cannot exceed
the player's outstanding debt.

Debt forgiveness remains available when checking
accounts are disabled.

## Savings Interest

Savings interest provides periodic monetary rewards
based on eligible savings balances.

The default savings policy is:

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

### Interest Eligibility

An interest payout depends on:

- Savings accounts being enabled.
- Interest functionality being enabled.
- The configured interest interval having elapsed.
- A positive savings balance meeting the minimum.
- Permission requirements.
- Online availability restrictions.
- The configured outstanding debt policy.

### Interest Calculation

Interest is calculated as:

`Eligible Savings Balance × Interest Rate ÷ 100`

The eligible balance is restricted by the configured
maximum eligible balance.

Calculated interest is rounded down to whole minor
currency units.

The maximum interest payment is then applied.

### Example: Standard Interest

| Property | Amount |
|----------|--------|
| Savings balance | 10000.00 |
| Interest rate | 0.3% |
| Calculated interest | 30.00 |
| Final savings balance | 10030.00 |

This example assumes no debt and no other limiting policy.

### Example: Maximum Eligible Balance

| Property | Amount |
|----------|--------|
| Actual savings balance | 150000.00 |
| Maximum eligible balance | 100000.00 |
| Interest rate | 0.3% |
| Calculated interest | 300.00 |

Only the eligible portion of the savings balance is used.

The maximum eligible balance is not a maximum account balance.

### Example: Maximum Interest Payment

| Property | Amount |
|----------|--------|
| Eligible savings balance | 100000.00 |
| Interest rate | 1% |
| Calculated interest | 1000.00 |
| Maximum interest payment | 500.00 |
| Awarded interest | 500.00 |

### Interest and Outstanding Debt

Interest may be redirected toward checking debt.

Assume the following account balances:

- Savings: 10000.00
- Checking: -20.00
- Calculated interest: 30.00

The result depends on the configured debt policy.

| Apply Interest to Debt | Disallow with Debt | Final Checking | Final Savings |
|------------------------|--------------------|----------------|---------------|
| true | true | 0.00 | 10000.00 |
| true | false | 0.00 | 10010.00 |
| false | true | -20.00 | 10000.00 |
| false | false | -20.00 | 10030.00 |

When savings credits are disallowed due to debt,
eligibility is determined using the checking balance
at the beginning of the calculation.

Repaying all debt during the calculation does not
make the remaining interest eligible for a savings credit
when `disallow-with-debt` is enabled.

## Interest Scheduling

Interest processing uses persistent database timestamps
rather than tracking elapsed server ticks alone.

The configured timer is converted to elapsed seconds.

An account's first eligible processing attempt initializes
its interest timestamp without awarding an immediate payout.

Subsequent processing attempts evaluate whether the
configured interval has elapsed.

Missed intervals do not produce multiple catch-up payments.

The timestamp advances after a due interest calculation,
even when the calculated monetary allocation is zero.

Interest polling does not guarantee an exact payout time.
Server load, database execution, and eligibility checks
may delay processing.

## Offline Interest

Offline interest is possible when:

- Online-only restrictions are disabled.
- Permission requirements can be satisfied.

When permission enforcement is disabled, offline players
do not require an offline permission resolver.

When permission enforcement is enabled, an offline
implementation of `OfflineInterestPermission` must be
available to verify an offline player's permission.

Without this service, permission-restricted offline
players are not eligible.

## Net Worth

Net worth is the combined value of all three account balances:

`Wallet + Checking + Savings`

A negative checking balance reduces net worth.

For example:

| Account | Balance |
|---------|---------|
| Wallet | 500.00 |
| Checking | -200.00 |
| Savings | 1000.00 |
| Net worth | 1300.00 |

Stored balances are included in this calculation even
when their account types are disabled.

## Transaction History

Banking operations are recorded in the transaction ledger.

Supported transaction types include:

| Type | Description |
|------|-------------|
| `OPENING` | Initial account funding |
| `DEPOSIT` | Direct account credit |
| `WITHDRAW` | Direct account debit |
| `SET` | Direct balance assignment |
| `TRANSFER` | Transfer between accounts |
| `OVERDRAFT_FEE` | Checking overdraft fee |
| `DEBT_RECOVERY` | Automatic debt repayment |
| `DEBT_FORGIVENESS` | Administrative debt removal |
| `INTEREST` | Savings interest credit |
| `INTEREST_DEBT_PAYMENT` | Interest applied toward checking debt |

One monetary operation may generate multiple ledger records.

For example, an overdraft payment may generate a transfer
record, an overdraft fee record, and a debt recovery record
for the recipient.

Associated monetary changes and ledger entries are committed
within the same database transaction.

## Related Documentation

- [Configuration](CONFIGURATION.md)
- [Commands](COMMANDS.md)
- [Permissions](PERMISSIONS.md)
- [Database](DATABASE.md)
- [Graphical Interface](GUI.md)