# Floralis 🌸 — Your little space to bloom

An offline menstrual-cycle, mood, weight/BMI and medication tracker for Android. Kotlin, Jetpack Compose, Material 3, MVVM.
One theme (Blush Pink), logo from the supplied artwork.

**Privacy model:** no backend, no database, no accounts, no ads, no analytics, no cloud. The app does **not** declare
`android.permission.INTERNET`. All data is stored as JSON files in the app's private storage.

## Build & run

* Android Studio, JDK 17+, Android SDK 37.1 (`compileSdk`), `minSdk` 26.
* `./gradlew assembleDebug` · unit tests: `./gradlew testDebugUnitTest` · device tests: `./gradlew connectedDebugAndroidTest`
* Release: `./gradlew assembleRelease` (unsigned; sign with your own keystore).

## Architecture

```
com.floralis.app
├─ data/models      Serializable models + schema version
├─ data/local       JsonStore: mutex-guarded, atomic (tmp → fsync → rename), .bak recovery, .corrupt evidence
├─ data/repository  FloralisRepository: single source of truth (StateFlow<AppData>), validation, all writes
├─ data/backup      BackupManager (JSON/ZIP, SHA-256, AES-GCM), BackupWriter (SAF), BackupScheduler/Worker
├─ data/export      ExportFilter (privacy), ExportEngine (PDF/PNG/JSON/CSV, FileProvider sharing)
├─ domain/cycle     CycleEngine – pure cycle maths and predictions
├─ domain/health    Bmi – BMI, WHO adult categories, weight trend, monthly weigh-in rule
├─ domain/insights  InsightsCalculator, YearlyReport
├─ presentation/*   Compose screens + MainViewModel
├─ widgets          Four Glance widgets (read the same repository)
├─ notifications    Notifier (AlarmManager scheduling), receivers
├─ security         PIN hashing (PBKDF2), lock screen, biometric
└─ ui               theme (single Blush Pink theme), components, charts (Compose Canvas)
```

Files: `profile.json settings.json periods.json moods.json symptoms.json weights.json medications.json
reminders.json events.json` under `files/data/`. Leftover files from removed features (journal, self-care) are ignored.
Every file has a `schema` field for migrations. Unknown keys are ignored so older apps can read newer files.
Any repository change triggers widget refresh and notification/backup rescheduling.

## Predictions

Predictions use the average of up to the last 6 valid cycles (15–60 days); with no history they fall back to the
onboarding estimate. Ovulation is estimated as 14 days before the next predicted period; the "fertile window" is
ovulation −5…+1 days. These are **estimates, not medical advice or contraception guidance**. Predictions are never
saved as period records; confidence (none/low/moderate/good) is shown with them.

## Backup & restore

* Manual backup to a SAF folder; names `Floralis_Backup_YYYY-MM.json`, plus `.enc` when password-protected.
  Existing files are never overwritten (a `-2`, `-3` suffix is added).
* Envelope contains app name, creation date, backup/app version, categories and a SHA-256 checksum over the data.
  Restore fully validates (format, version, checksum) in memory **before** touching existing data.
* PIN hash/salt and the backup folder URI are never written to backups, and are preserved on restore.
* Encryption: AES-256-GCM with a PBKDF2-HMAC-SHA256 key (standard JCA classes only).
* Automatic backups: WorkManager checks daily and backs up when due (default monthly, keep 12), which also
  catches up missed runs.

## Weight & BMI

Height (cm) is stored in the profile, weights (kg) in `weights.json`, one entry per day. BMI = kg / m² with the WHO adult
cut-offs (18.5 / 25 / 30). Categories are hidden when the date of birth says the user is under 18. BMI is a screening
number, not a diagnosis, and the app says so. A weigh-in is due one month after the last entry; the reminder fires at
09:00 on the due date and then **weekly** (not daily) until a weight is logged. Weight, height and BMI are never included
in shared exports (only in full backups).

## Known platform limitations (documented, not hidden)

* **WorkManager is best-effort.** Android may delay automatic backups (Doze, battery saver, OEM restrictions).
* **Automatic backups are unencrypted**, because the app deliberately never stores your password. Use "Back up now"
  for an encrypted copy.
* **Exact alarms** (`SCHEDULE_EXACT_ALARM`) can be denied on Android 12+; reminders then use inexact alarms and may
  be a few minutes late. Notification permission (Android 13+) can be denied; the app keeps working and says so.
* **Forgotten PIN** cannot be recovered (no accounts); reinstalling erases data unless you have a backup.
* **Widgets:** the mood widget logs a mood with one tap; Android may throttle widget refresh, but the app refreshes
  all widgets on every data change.
* With a PIN set, leaving the app (including to a file picker or share sheet) locks it again.
* The PDF/PNG reports are generated with platform `PdfDocument`/`Canvas` (no third-party libraries) and are simple,
  text-and-bar-chart layouts.

## Testing

* Unit (JVM): cycle engine, storage (corruption, restart persistence, atomic writes, weights), backup (round-trip,
  encryption, tampering, catch-up), BMI and weigh-in reminder rules, export privacy/CSV/JSON, insights, reminders.
* Instrumented (`androidTest`): onboarding flow, persistence, PIN hashing, notification scheduling.
  PDF/PNG rendering, FileProvider grants, Sharesheet, widgets rendering and reboot recovery need a device or
  emulator and have **not** been exercised automatically.
