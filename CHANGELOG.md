# Changelog

All notable changes to LibreEconomy will be documented in this file.

## [Unreleased]

## [1.0.0] - 2026-12-27

#### Distribution

- Standalone developer API module.
- Maven Central distribution.
- Signed API, sources, and JavaDoc artifacts.
- Embedded API classes in the server plugin.
- Public source code repository.
- Complete administrator and developer documentation.

### Added

#### Core Economy

- Standalone economy implementation.
- Native economy and payment service interfaces.
- Automatic player account initialization.
- Configurable starting wallet balances.
- Integer-based monetary representation.
- Configurable currency formatting.
- Transaction history and audit metadata.

#### Personal Banking

- Wallet, checking, and savings accounts.
- Personal account transfers.
- Configurable checking overdrafts.
- Overdraft limits and fees.
- Automatic checking debt recovery.
- Administrative debt forgiveness.
- Periodic savings interest.
- Permission-based interest eligibility.
- Persistent interest scheduling.
- Offline interest permission extension point.

#### Player Payments

- Player-to-player monetary payments.
- Configurable payment limits.
- Optional offline payments.
- Configurable overdraft payment support.
- Incoming payment preferences.
- Persistent player ignore lists.
- Player-selectable payment accounts.
- Configurable default payment accounts.

#### Graphical Interface

- Configurable personal banking menus.
- Checking and savings account menus.
- Preset transfer amounts.
- Custom transfer amount submission.
- Paginated transaction history.
- Payment preference management.
- Configurable item materials, names, and lore.
- Custom model data support.
- Permission-based item visibility.
- Asynchronous account loading.

#### Database

- SQLite storage.
- MySQL storage support.
- MariaDB storage support.
- HikariCP connection pooling.
- Dedicated asynchronous database executor.
- Atomic monetary transactions.
- Account locking.
- Persistent transaction ledger.
- Persistent payment preferences.

#### Commands

- Wallet balance commands.
- Personal banking commands.
- Player payment commands.
- Payment preference commands.
- Administrative balance management.
- Administrative debt management.
- Permission-aware tab completion.

#### Integrations

- Optional Vault economy provider.
- Optional PlaceholderAPI expansion.
- Asynchronously refreshed placeholder snapshots.
- Configurable placeholder cache settings.

#### Documentation

- Public API JavaDoc.
- Internal implementation documentation.
- Project README.
- Project changelog.

### Changed

- Centralized economy configuration loading.
- Centralized database configuration loading.
- Centralized integration configuration loading.
- Standardized currency formatting across components.
- Improved package organization.
- Standardized source formatting and documentation.

### Fixed

- Payment account selection respects enabled account types.
- Corrected independent Vault and PlaceholderAPI configuration checks.
- Fixed unresolved futures for queued database operations
  abandoned during forced executor shutdown.
- Changed rejected asynchronous database submissions to
  complete exceptionally.
- Prevented new synchronous database operations during shutdown.
- Improved plugin cleanup following component shutdown failures.
- Fixed automatic debt recovery for extreme negative checking balances.
- Fixed administrative debt forgiveness overflow.
- Fixed monetary overflow when displaying extreme checking debt.
- Standardized debt formatting across administrative commands and banking menus.
- Improved recovery from unexpected interest processing failures.
- Improved isolation of offline interest permission provider failures.
- Explicitly configured transaction isolation for remote databases.
- Fixed custom GUI transfers retaining authorization after
  their originating button permission was revoked.
- Added stale-action validation for deferred GUI interactions.
- Improved handling of rejected GUI scheduler submissions.
- Improved permission validation when reopening banking menus.
- Revalidated permissions before displaying asynchronous
  read-only command results.
- Improved PlaceholderAPI cleanup after unsuccessful
  expansion registration.
- Preserved account snapshots when payment preference
  retrieval fails.
- Improved timestamp consistency during concurrent
  placeholder cache requests.