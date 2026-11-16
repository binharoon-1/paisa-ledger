# Paisa Ledger

Offline Android ledger for PKR. A fresh installation starts without sample
accounts, wallets, categories, people, loans, or transactions. Set the opening
date and financial-year start month, then open an empty ledger or enter your
own opening accounts and loans. You can also restore your own encrypted backup.

Use **Accounts → +** to add accounts, **Settings → Manage categories** to set up
income and expense categories, and **Loans → +** to manage people. Activity
supports income, expenses, transfers, lending, borrowing, repayments, and
savings valuation changes. **Home → Generate report** provides filtered PDF
and CSV statements.

## Build and verify

Install Android SDK platform 37, configure the SDK in Android Studio or set
`ANDROID_HOME`, and use the included Gradle wrapper from the project root:

    ./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest

Room exports its schema under app/schemas. Keep that schema in source control.
Subsequent Room versions need explicit migrations.

On a test phone, start with fresh app data. Add a cash account with 1500.25 and a savings account with 4000.10, then enter
a receivable of 200.05 and a payable of 700.15. Confirm that both the preview
and Home show PKR 5000.25. Confirm twice in quick succession, then reopen the
app and confirm the account and loan balances are still present exactly once.
Use synthetic data until these checks pass.

## Device ledger test

Build with `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest`, then
install both debug APKs and run:

    adb shell am instrument -w org.personalfinance.ledger.test/org.personalfinance.ledger.LedgerSmokeTest

The test uses a separate in-memory database and leaves the active ledger intact.
It checks report totals, account and loan statement balances, escaped CSV output,
and whether Android can open the exported multipage PDF.

## Backup and cutover

From Settings, open **Backup and restore** and create an encrypted backup with a
confirmed password. Choose a file location you can reach from a replacement
phone. A fresh installation offers **Restore encrypted backup** before setup.
After selecting the file and entering its password, review the counts before
confirming. Restoring replaces the current ledger. PDF and CSV are statements.

For a new ledger, reconcile account balances and outstanding principal as of
your opening date. Review the opening position in the app and save an encrypted
backup.

The current phone build is debug-signed. A release signing key and distribution
channel must be selected before producing a production-signed build. Android
requires the same signing identity for an in-place upgrade. Export a verified
backup before changing from a debug installation to a differently signed build.

## Release candidate and installation rehearsal

Build the release APK, Play bundle, and isolated rehearsal APK:

    ./gradlew :app:assembleRelease :app:bundleRelease :app:assembleRehearsal :app:lintRelease :app:testDebugUnitTest

The rehearsal installs as **Finance Rehearsal** alongside the working finance
app. It has its own storage and uses the development signing key. Use synthetic
data for setup, a transaction, a statement export, and an encrypted backup
round trip. Keep it separate from the live ledger.

For personal installation, use Android Studio's **Generate Signed Bundle / APK**
action to sign a release APK with the owner's release key. For Google Play, use
a signed Android App Bundle and the intended Play signing configuration.
Keep the key and credentials outside the repository. Remember that replacing
the existing debug app with a differently signed release requires first
exporting and verifying an encrypted backup, then uninstalling the debug
package, installing the release APK, and restoring the backup.
