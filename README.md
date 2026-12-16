# Spendix

An Android-first, privacy-first personal finance tracker for India. Spendix turns bank, card, UPI, and wallet SMS alerts (plus CSV/PDF statements) into structured local INR transactions.

## Key Features

- **Automatic SMS Tracking & Rescan**: Broadcast receiver + WorkManager rescan for debit, credit, UPI, card, wallet, transfer, and ATM alerts with OTP/promotional filtering, SMS body date extraction, and multi-layer duplicate protection.
- **Smart Categorization & Custom Rules**: Deterministic rule engine and merchant learning with built-in spend/credit categories, custom spend/credit categories, tags, and account nicknames.
- **Billing Cycles & Analytics**: Configurable billing cycle start day, spending donut breakdown, custom category tracking, daily/monthly comparisons, heatmaps, splits/IOUs, cash wallet tracker, and net worth.
- **Planning & Reminders**: Category budgets (with rollover options and 80%/100% alerts), savings goals, recurring bill detection, scheduled entries, and weekly summary notifications.
- **Export, Import & Backups**: Scoped-storage PDF & CSV statement export, CSV/PDF bank statement importer, manual JSON backup/restore, and optional automatic weekly SAF folder backup.
- **Privacy & Controls**: Biometric/PIN app lock, offline sign-in bypass, English & Hindi (`hi.json`) localization, home-screen widget, and on-device financial advisor with optional user-provided Claude API Q&A.

## Privacy Note

- By default, all SMS parsing and transaction storage stay 100% locally on your device in an encrypted-at-rest OS sandbox (`Room` SQLite).
- The app requests `READ_SMS` and `RECEIVE_SMS` strictly for local historical import and real-time transaction tracking.
- If you explicitly opt in by entering your own Claude API key inside Account Settings, only your question and compact monthly totals/summaries (never raw SMS bodies) are sent to Anthropic's API.

## Open in Android Studio

Open this directory as a Gradle project (`compileSdk 35`, `minSdk 26`), build or run on an Android 8.0+ device, and grant SMS access when prompted (or continue offline and add manual/CSV entries).

## Repository

Source code & releases: <https://github.com/Supratik24/Spendix>
