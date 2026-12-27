# Contributing to LibreEconomy

Thank you for your interest in contributing to LibreEconomy.

Contributions involving bug fixes, documentation, compatibility
improvements, performance, and new functionality are welcome.

## Development Environment

| Requirement | Version |
|-------------|---------|
| Java | 25 |
| Gradle | Project-provided wrapper |
| Minecraft API | Spigot 26.1 |
| Build configuration | Gradle Kotlin DSL |

Use the included Gradle wrapper instead of requiring a
separate Gradle installation.

## Getting Started

1. Fork the repository when publicly available.
2. Clone your fork or authorized development copy.
3. Create a branch for your changes.
4. Implement and verify your changes.
5. Update relevant documentation.
6. Submit a pull request describing the changes.

## Building the Project

### Windows

```powershell
.\gradlew.bat clean build
```

### Linux and macOS

```bash
./gradlew clean build
```

Build artifacts are generated in `build/libs/`.

## Generating JavaDoc

### Windows

```powershell
.\gradlew.bat javadoc
```

### Linux and macOS

```bash
./gradlew javadoc
```

Generated documentation is located in:

`build/docs/javadoc/index.html`

## Source Code Conventions

Follow the conventions established by the existing source code.

- Use four spaces for indentation.
- Use descriptive class, method, and variable names.
- Maintain consistent brace placement.
- Use blank lines to separate distinct logical operations.
- Prefer explicit and readable control flow.
- Avoid unnecessary abstractions.
- Keep imports organized.
- Avoid unrelated formatting changes.

Use Java records for immutable data structures where appropriate.

Do not introduce additional dependencies or architectural
layers without a clear justification.

## Package Organization

Maintain the responsibilities of the existing packages.

| Package | Responsibility |
|---------|----------------|
| `api` | Native public integration contracts |
| `command` | Command handling and validation |
| `config` | Configuration and financial policies |
| `database` | Database connections and transaction management |
| `gui` | Inventory-based presentation |
| `integration` | Optional third-party integrations |
| `listener` | Bukkit event handling |
| `model` | Immutable data representations |
| `repository` | Database persistence and coordinated monetary operations |
| `service` | Business operation coordination |
| `util` | Shared utilities |

Avoid moving financial validation into command or GUI
implementations when it belongs in the underlying economy logic.

## Monetary Operations

LibreEconomy stores monetary amounts as signed long values
representing minor currency units.

Financial contributions must preserve this representation.

- Do not use floating-point arithmetic for stored balances.
- Use the Money utility for monetary conversions.
- Check monetary arithmetic for overflow.
- Preserve wallet and savings non-negative balance invariants.
- Respect checking overdraft policies.
- Preserve applicable debt recovery rules.
- Distinguish gross transaction amounts from net balance changes.

Use BigDecimal where decimal arithmetic is required.

## Database Transactions

Financial changes must remain transactionally consistent.

Associated balance updates, fees, debt recovery, and audit
records must participate in the same database transaction.

When contributing database operations:

- Use prepared statements.
- Close statements and result sets appropriately.
- Respect managed connection ownership.
- Preserve consistent account locking order.
- Avoid independently committing a managed transaction.
- Preserve SQLite and remote database compatibility.
- Do not bypass the transaction ledger.

Database schema changes must account for existing installations.

## Thread Safety

Avoid blocking the Minecraft server thread with database work.

Use asynchronous economy operations where appropriate.

Bukkit-dependent completion handling must execute on
the appropriate server thread.

Do not block the database worker while waiting for
another operation submitted to the same executor.

See [Thread Safety](docs/api/THREAD_SAFETY.md).

## Public API Compatibility

The preferred public integration contracts are:

- LibreEconomyAPI
- PaymentAPI
- OfflineInterestPermission
- Their associated public data models and monetary utilities

Changes to public interfaces should consider existing
third-party integrations.

Document breaking changes clearly.

Internal service and repository implementations should not
be treated as stable public integration contracts.

## Optional Integrations

Vault and PlaceholderAPI must remain optional.

Changes involving optional dependencies must not prevent
LibreEconomy from operating independently.

Do not expose personal checking or savings balances through
Vault's wallet-based economy operations unless the public
integration contract is intentionally revised.

## Configuration Changes

When introducing or modifying configuration settings:

- Update the bundled default configuration.
- Provide sensible defaults.
- Validate invalid or unsupported values.
- Preserve existing configuration compatibility where possible.
- Document the setting and its default value.
- Explain any required manual upgrade steps.

Do not include production credentials in bundled resources.

GUI configuration changes should preserve the existing
layout identifiers and supported action contracts unless
a deliberate breaking change is documented.

## Documentation

Public interfaces should have appropriate JavaDoc.

Document non-obvious implementation behavior, especially:

- Transaction boundaries.
- Account locking.
- Monetary calculations.
- Thread requirements.
- Failure handling.
- Lifecycle restrictions.

Avoid comments that merely repeat obvious code.

Update the relevant guides under `docs/` when changing
commands, permissions, configuration, or API behavior.

## Verifying Changes

Before submitting a contribution:

- Confirm that the project builds successfully.
- Generate JavaDoc and resolve introduced documentation errors.
- Test affected functionality on a development server.
- Verify relevant permission restrictions.
- Check applicable failure scenarios.
- Confirm that stored balances and audit records remain consistent.

Financial changes should be tested with both successful
and unsuccessful operations.

Database changes should be verified against SQLite and
the affected remote database backends.

Optional integration changes should be tested with and
without the corresponding dependency installed.

## Reporting Bugs

Include the following information when applicable:

- LibreEconomy version.
- Minecraft server version and implementation.
- Java version.
- Database backend.
- Relevant configuration settings.
- Steps to reproduce the issue.
- Expected behavior.
- Actual behavior.
- Relevant server logs.

Remove credentials and private player information
before sharing logs or configuration files.

Security vulnerabilities should be reported according to
the [Security Policy](SECURITY.md).

## Pull Requests

Keep pull requests focused on a specific improvement.

Describe:

- The problem being addressed.
- The proposed solution.
- Changes to public behavior.
- Configuration or database changes.
- Compatibility considerations.
- Verification performed.

Avoid combining unrelated features, refactoring,
and formatting changes into a single contribution.

## Commit Messages

Use clear commit messages describing the purpose
of each change.

Examples:

```text
Fix checking overdraft validation
Add payment preference documentation
Improve database shutdown handling
Update banking GUI configuration
```

## Licensing

LibreEconomy is distributed under the MIT License.

Contributions are expected to be compatible with
the project's license.

Only submit code and other materials that you have
the right to contribute.

See [LICENSE](LICENSE) for details.