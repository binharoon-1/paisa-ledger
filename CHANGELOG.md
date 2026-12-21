# Changelog

## [1.1.0](https://github.com/binharoon-1/paisa-ledger/releases/tag/v1.1.0) · 2026-12-21

### Reports

- Export a seven-column PDF with color-coded transaction types, right-aligned PKR amounts, wrapped descriptions, repeated headers and page numbers.
- Include recorded opening balances and distinguish loans given, received, recovered and repaid. CSV exports retain their existing format.

### Loans and transactions

- Choose a person for repayments instead of selecting an internal loan ID. See how much can be repaid on the chosen date.
- Apply one payment across the oldest eligible loans while reserving principal for later repayments. Editing only a description preserves the original allocation.
- Show one net balance per person, distinguish offsetting debts from settled loans and correct the sign of money owed to you on Home.
- Search by person, category, account, destination, amount, date, type or description.

### Performance and navigation

- Load the ledger off the UI thread and query only the cash-flow entries needed for the selected period.
- Restore directional tab transitions, animated dialogs, press feedback and chart reveals. Keep list positions when switching tabs.
- Check GitHub Releases manually from Settings. The update check uses the internet and sends no financial records.

### Upgrade notes

The APK supports Android 8.0 or newer. It is a non-debuggable preview signed with the same development certificate as v1.0.0. New installations start empty. Save an encrypted backup and install over v1.0.0 to keep your ledger. Use v1.1.0 or newer to restore backups containing split repayments.

## [1.0.0](https://github.com/binharoon-1/paisa-ledger/releases/tag/v1.0.0) · 2026-11-16

- Initial Android preview with offline PKR tracking, accounts, loans, financial reports and encrypted ledger backups.
