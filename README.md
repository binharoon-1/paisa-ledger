# Paisa Ledger

A personal finance app for Android 8.0 and newer. Track Pakistani rupees across cash, bank accounts, wallets and savings. The ledger works offline and stores money in whole paisa.

**[Download v1.1.0 for Android](https://github.com/binharoon-1/paisa-ledger/releases/download/v1.1.0/Paisa-Ledger-v1.1.0.apk)** · [Release notes](CHANGELOG.md) · [All releases](https://github.com/binharoon-1/paisa-ledger/releases)

## Install or upgrade

Download the APK on your phone and open it with Android’s package installer. This is a non-debuggable preview signed with the same development certificate as the v1.0.0 preview.

- **New installation** — Start with an empty ledger, enter opening balances and outstanding loans, or restore an encrypted backup. Choose your opening date and financial-year start month.
- **Upgrading from v1.0.0** — Save an encrypted backup first, then install over the existing app. Keep the old app installed. If Android reports a signing conflict, stop and verify your backup before considering a reinstall.
- **Future updates** — Choose **Settings → App updates → Check for updates** to check GitHub manually. Open the release page to download a newer APK.

## Using the ledger

| Where | What you can do |
| --- | --- |
| Home | Review net worth, money owed, income, expenses, trends and top categories. Switch between today, this month, this year and all time. |
| Transactions | Record income, expenses, transfers, lending, borrowing, repayments and savings valuation changes. Search, edit or void an entry. |
| Accounts | Add cash, bank, wallet or savings accounts and customize their logos. |
| Loans | See one net balance per person. Equal outstanding balances are distinguished from settled loans. |
| Settings | Manage categories, choose a theme, set the financial year, review reports and create or restore backups. |

### Repayments

Choose **Receive repayment** for money someone owes you or **Make repayment** for money you owe. Select the person and date. The app shows the available amount after accounting for later repayments. A single payment can cover several loans, starting with the oldest eligible balance.

### Reports

Choose **Home → Generate report** and set the dates and filters. PDF statements show Account, Month, Date, Type, Category, Description and Amount. Outflows use parentheses. Headers repeat on each page. CSV statements include movement and balance fields for spreadsheet use.

## Data and privacy

- Accounts, transactions and loans stay in the app’s local Room database. The APK contains no preloaded ledger. No account or sign-in is required.
- The manual update check contacts the GitHub Releases API over HTTPS. It sends no ledger entries. External links open in your browser.
- Use **Settings → Backup and restore** to save a password-encrypted ledger backup. Keep the password and file somewhere safe. Restoring replaces the current ledger. Photos, logos and appearance preferences are separate from the ledger backup.
- PDF and CSV exports are readable statements. Keep them private and use the encrypted backup for recovery. Versions before 1.1.0 may reject backups containing repayments split across multiple loans.

## Build and test

Use Android SDK platform 37 and a compatible JDK (tested with JDK 25, Java 17 source compatibility). Set `ANDROID_HOME` or configure the SDK in Android Studio. The Gradle wrapper builds a single Kotlin app using Jetpack Compose, Material 3, Room and KSP.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
./gradlew :app:assemblePersonal :app:assembleRehearsal
```

| Variant | Purpose |
| --- | --- |
| `debug` | Local development and device tests. |
| `rehearsal` | Paisa Ledger Fresh. Separate application ID and storage for testing first-run setup. |
| `personal` | Non-debuggable preview with Fresh’s main code and the original application ID. Uses the local development signing key. |
| `release` | Unsigned build for separate production signing. |

The preview APK builds under `app/build/outputs/apk/personal/`. A locally generated development key will differ from the published preview key. Use the rehearsal variant to test alongside an installed preview.

### Device tests

On a development device with USB debugging enabled, use the matching debug app and instrumentation APK. The smoke test uses synthetic entries in memory.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w org.personalfinance.ledger.test/org.personalfinance.ledger.LedgerSmokeTest
```

Keep exported Room schemas in source control and add explicit migrations for future schema changes. Keep signing keys, credentials and personal exports outside the repository.
