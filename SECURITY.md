# Security Policy

LibreEconomy manages persistent virtual currency balances,
financial transactions, and player payment preferences.

Financial integrity, appropriate authorization, and reliable
database operations are important project objectives.

## Supported Versions

LibreEconomy is currently being prepared for its initial
public release.

A formal supported-version policy will be established
following public distribution.

Administrators should use the latest available maintained
version that is compatible with their Minecraft server.

## Reporting a Vulnerability

Please report suspected security vulnerabilities privately
to the project maintainer.

If GitHub private vulnerability reporting is available
for this repository, use the Security tab to submit
a private vulnerability report.

Otherwise, contact the maintainer through an established
private communication channel.

Avoid publicly disclosing unresolved vulnerabilities,
particularly those affecting financial integrity or
player information.

### Report Information

Include as much relevant information as possible:

- LibreEconomy version or commit identifier.
- Minecraft server version and implementation.
- Java version.
- Database backend.
- Relevant configuration settings.
- Required permissions or prerequisites.
- Steps to reproduce the vulnerability.
- Expected and actual behavior.
- Potential impact.
- Relevant logs or diagnostic information.

Do not include production database credentials,
authentication tokens, or unnecessary private player data.

Use a controlled development server when reproducing
potential vulnerabilities.

## Security Scope

Examples of security concerns include:

- Unauthorized monetary operations.
- Currency duplication.
- Monetary arithmetic overflow.
- Unauthorized account balance access.
- Permission bypasses.
- Invalid account balance states.
- Transaction consistency failures.
- Concurrent transaction vulnerabilities.
- SQL injection.
- Unauthorized payment preference changes.
- Player identity spoofing.
- Inventory interaction vulnerabilities.
- Exposure of sensitive financial information.

## Responsible Disclosure

Allow the maintainer a reasonable opportunity to
investigate and address reported vulnerabilities
before publicly disclosing technical details.

Do not exploit vulnerabilities against production
servers or accounts belonging to other players.

No specific response or resolution time is guaranteed.

## Trust Boundaries

LibreEconomy operates within the Minecraft server's
trusted plugin environment.

Installed server-side plugins are capable of accessing
server resources and invoking registered services.

The native economy API is intended for trusted
server-side integrations.

It is not designed to isolate malicious plugins
running within the same server process.

### Native API Authorization

Native API operations do not automatically enforce
player-facing command permissions.

Third-party plugins exposing financial functionality
must perform their own authorization checks.

TransactionContext metadata describes financial
operations but does not establish authorization.

Plugins must validate player identities and monetary
arguments before submitting operations.

### Payment Restrictions

Voluntary player payments enforce the configured
payment policy.

Ordinary native economy transfers do not enforce
voluntary payment acceptance or ignore preferences.

Integrations implementing voluntary payments should
use PaymentAPI rather than bypassing payment
restrictions through ordinary transfers.

### Cached Information

Retrieved account snapshots may become outdated.

PlaceholderAPI values are intended for presentation.

Cached balances must not be used to authorize
purchases, withdrawals, transfers, or other
financial operations.

Use the authoritative monetary operation to
validate available funds.

## Financial Integrity

LibreEconomy uses integer-based monetary
representation and managed SQL transactions.

Associated balance updates, fees, debt recovery,
and transaction records are processed within
coordinated database transactions.

External operations such as item delivery,
permission changes, and third-party database writes
are not automatically included in those transactions.

Integrating plugins must coordinate external operations
and protect against duplicate requests.

## Database Security

Administrators are responsible for securing
LibreEconomy's persistent storage.

Recommended practices:

- Use dedicated database credentials.
- Avoid database administrator accounts for plugin access.
- Restrict network access to remote databases.
- Use encrypted database connections where supported.
- Protect database and configuration backups.
- Restrict filesystem access to plugin data.
- Never publish production database credentials.
- Maintain regular and verified backups.

Direct database modifications bypass application-level
validation and transaction audit recording.

Use supported commands and native API operations
for ordinary monetary changes.

## Permission Management

Administrative permissions should only be granted
to trusted server administrators.

Exercise particular caution when granting:

- libre-economy.*
- libre-economy.command.eco.*
- libre-economy.command.eco.give
- libre-economy.command.eco.set
- libre-economy.command.eco.reset
- libre-economy.command.eco.forgive

These permissions allow operations that can significantly
affect the server's virtual economy.

GUI item permissions control menu visibility and interaction.

They do not independently restrict equivalent commands
or native API operations.

## Third-Party Dependencies

LibreEconomy depends on external database libraries
and supports optional third-party integrations.

Administrators should obtain dependencies from
trusted distribution sources.

Keep Minecraft server software, Java installations,
database servers, and installed plugins updated.

Security vulnerabilities originating in third-party
software should also be reported to the responsible
project when appropriate.

## Transaction Privacy

Transaction history may contain:

- Player UUIDs.
- Account balances.
- Financial activity.
- Transaction timestamps.
- Initiator information.
- Audit descriptions.

Restrict access to complete transaction records.

Player-facing integrations should avoid exposing
other players' account balances and private
transaction metadata.

Do not store credentials or sensitive personal
information in transaction audit descriptions.

## Related Documentation

- [Contribution Guidelines](CONTRIBUTING.md)
- [Database Security and Storage](docs/DATABASE.md)
- [Permissions](docs/PERMISSIONS.md)
- [Transactions and Auditing](docs/api/TRANSACTIONS.md)
- [Thread Safety](docs/api/THREAD_SAFETY.md)