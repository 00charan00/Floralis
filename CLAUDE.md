# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Floralis is an offline Android cycle/mood/weight tracker (Kotlin, Jetpack Compose, Material 3, MVVM). Single module `:app`, package `com.floralis.app`. Hard product constraints: **no INTERNET permission, no database, no accounts/analytics/cloud**, one theme (Blush Pink, light-only). Journal and Self-care features were deliberately removed; don't reintroduce them. See `README.md` for the product-level description and known platform limitations.

## Commands

Run from the repo root (Windows: `.\gradlew.bat`).

```
./gradlew app:assembleDebug                      # build
./gradlew app:testDebugUnitTest                  # all JVM unit tests (the main verification loop)
./gradlew app:testDebugUnitTest --tests "com.floralis.app.BmiTest"            # one class
./gradlew app:testDebugUnitTest --tests "com.floralis.app.BmiTest.whoCategoryBoundaries"   # one test
./gradlew app:assembleDebugAndroidTest           # compile instrumented tests (needs a device to actually run)
./gradlew app:connectedDebugAndroidTest          # run them on a device/emulator
./gradlew app:assembleRelease                    # unsigned; R8 makes this slow (~2 min)
./gradlew app:lintDebug
```

Don't pass `--offline`: Kotlin 2.5.0 build-tools aren't cached, so it fails. Long Gradle runs can exceed the IDE shell timeout; run them in the background and poll. The toolchain is bleeding-edge: AGP 9.5.3 (built-in Kotlin; there is no `kotlin-android` plugin), Kotlin 2.5.0, Compose BOM 2026.12, `compileSdk` 37.1 (Compose 1.13 requires it), `minSdk` 26. Versions live in `gradle/libs.versions.toml`.

## Architecture

**Single source of truth.** `FloralisRepository` (`data/repository`) holds a `StateFlow<AppData>` and is the only writer. Every mutation validates, persists atomically, then publishes. Screens, widgets, workers, notification receivers and backups all read `repository.data`. `FloralisApp` owns it (`app.repository`) and wires `repository.onChanged` to refresh Glance widgets, reschedule alarms and re-evaluate the backup worker, so **any repository write has those side effects**. Receivers/workers/widgets run outside the UI and must call `repository.load()` if `loaded` is false before reading.

**Storage.** No database: `JsonStore` writes one JSON file per collection under `files/data/` (tmp file, fsync, rename; `.bak` fallback on corruption; the bad file is kept as `.corrupt`). Models are in `data/models/Models.kt`; dates are ISO strings (`yyyy-MM-dd`), times `HH:mm`. Each file wrapper carries a `schema` int, but there is **no migration code yet**. Decoding uses `ignoreUnknownKeys`, which is how files from removed features still load. Adding a field = give it a default.

**Domain logic is pure and unit-tested** (no Android types): `domain/cycle/CycleEngine` (averages from the last 6 valid cycles of 15–60 days, falls back to onboarding values; predictions, ovulation = next period − 14 days, phases), `domain/health/Bmi` (BMI from unrounded kg/m², WHO categories plus separate Asian risk ranges, adult categories only from age 20; `Profile.heightHistory` so each weight uses the height in effect on its date; one-month weigh-in rule and reminder schedule), `domain/cycle/FertilityEstimator` + `CycleHistory` (validated completed cycles) + `PeriodDays` (per-day flow, pruned to the period's dates), `domain/insights/*`. Predictions are estimates: never persist them as `PeriodRecord`s, and keep the "estimate / not medical advice" labelling.

**UI.** `MainActivity` (a `FragmentActivity`, required for `BiometricPrompt`; do not switch to `AppCompatActivity`, the app theme isn't AppCompat) gates on: loaded, then PIN lock (`security/LockScreen`, locks again in `onStop`), then onboarding, then `navigation/Navigation.kt`. One shared `MainViewModel` fronts the repository for all screens. Bottom tabs are Home, Calendar, Check-in, Settings; other screens are routes in `Routes`. Widgets/notifications deep-link via an `"route"` intent extra handled in `FloralisNav`. The single theme is `ui/theme/Theme.kt` (`FloralisAppTheme`); don't add theme switching.

**Reminders.** `notifications/Notifier.computeReminders()` is a pure function that derives every reminder (period, mood, check-in, weight, custom, medications) from `AppData`. `rescheduleAll` cancels the previously registered keys (kept in SharedPreferences) and re-arms with AlarmManager (exact when allowed, inexact fallback). Alarms are one-shot: `ReminderReceiver` shows the notification then reschedules. `BootReceiver` re-arms after reboot/update/time change. The weight reminder repeats weekly while overdue (not daily).

**Widgets** (`widgets/Widgets.kt`, Jetpack Glance): four widgets read the repository directly. The mood widget logs through an `ActionCallback`. Override is `provideGlance` (not `provideContent`).

**Backup / export** (two separate paths with different privacy rules):
- `data/backup/BackupManager`: JSON envelope with a SHA-256 checksum over the encoded `AppData`; optional AES-256-GCM (PBKDF2) wrapper. PIN hash/salt and the backup folder URI are stripped from backups and preserved from the device on restore. `validate()` fully checks before `restore()` replaces anything. `BackupWriter`/`BackupScheduler` write to a SAF folder and run via WorkManager (daily check, backs up when due, which doubles as missed-backup catch-up). Automatic backups are unencrypted by design (no stored password).
- `data/export`: `ExportFilter` builds a privacy-filtered `ExportData` (everything sensitive is opt-in) and `ExportEngine` renders **PNG only** (PDF/JSON/CSV were removed on purpose; don't re-add them) into `cacheDir/exports`: a month calendar image (`ReportType.CALENDAR`: period, predicted, all phases, optional fertile/safe dots, no records or notes) or a summary card, shared via FileProvider (`res/xml/file_paths.xml` exposes only that folder). **Weight, height and BMI must never appear in shared exports**, only in full backups; `ExportAndInsightsTest` enforces this.

## Invariants found by device testing

- **Backup checksum** is computed over the stored `data` `JsonElement` (`BackupManager.checksumOf`), not over re-encoded typed `AppData`. Re-encoding changes with every model change and would reject all older backups. `BackupCompatTest` guards this. `pinHash`, `pinSalt`, `pinLength` and the backup folder URI are stripped from backups and preserved from the device on restore.
- **Lock policy** (`security/LockPolicy`): 30 s grace after backgrounding, 180 s while an external flow (SAF picker, share sheet) is open via `vm.beginExternalFlow()`; screen-off locks immediately. Call `beginExternalFlow()` before launching any new picker/share intent, otherwise the user gets re-locked on return. The `NavHostController` is hoisted above the lock/onboarding switch so the user keeps their place.
- **Widgets** must collect `repository.data` *inside* `provideContent` (`collectAsState`); reading it once in `provideGlance` leaves them stale.
- **`MainActivity` declares `configChanges`** so rotation does not recreate it (in-progress form input survives). Screens with fixed layouts must stay scrollable for landscape (Calendar, lock keypad, dialogs).
- Pluralise with `Dates.days` / the local `count()` helper; never emit "1 days". Dates shown to users are formatted, never raw ISO.
- Ties (moods, months) must not name a winner in insights or the yearly report.
- **One period-day rule** (`PeriodDays.bounds(p, openDays)`): an open period (started, not ended) covers the usual period length (`stats.avgPeriod`), or up to its last recorded-flow day if later, max 14 days. `CycleEngine.periodOn`, the calendar, Home and `FertilityEstimator` all use it; never add a second definition (an earlier 5-vs-14-day mismatch caused phantom period days). "Period ended" (`PeriodDays.endedOn`) moves the end of the latest period started up to 14 days before, so it can lengthen or shorten it.
- **Phases are a thin bar under each calendar day, never a cell fill** (in-app and in the PNG export). A light phase tint was indistinguishable from "Predicted" and users read it as predicted period days.

- **Mandatory name and backup folder.** `MainActivity` gates on `RequiredSetupScreen` until `profile.name` is non-blank and `settings.backupFolderUri` is set (this also catches users from earlier versions). Automatic backup can't be turned off: `Settings.autoBackup` is kept only for file compatibility and `BackupScheduler`/`BackupWorker` key off the folder URI. Instrumented tests can't drive the SAF picker, so they set a fake `backupFolderUri` directly.
- **Fertile-window estimate** (`Settings.showSafeDays`, off by default, enabling shows a disclaimer dialog): `FertilityEstimator.assess` uses either the Standard Days Method (days 8-19, cycles 26-32) or the WHO Calendar Rhythm Method (shortest-18 / longest-11 over 6 cycles), never combined and with no added margins. Only validated, completed, logged cycles count; it reports nothing for too little history, irregular cycles, a suspected missed period, invalid history or a late period. The user asked for "safe days" wording: a safe day (`isSafeDay` in `SafeDays.kt`) is outside the window and not a logged or predicted period day; unknown days are never safe. Home shows today's status and the next safe range; the calendar shows safe/fertile dots and all four phases. Keep copy short, always with the one-line `SafeDayText.DISCLAIMER` (estimate, not contraception, no STI protection), and never word anything as a pregnancy diagnosis. No FAQs anywhere. `FertilityEstimatorTest` and `SafeDayTest` cover it.

## Testing on the emulator

- `connectedDebugAndroidTest` covers export rendering (`ExportRenderTest`) and core UI flows (`FloralisUiTest`). Pre-grant `POST_NOTIFICATIONS`; wait for "Welcome" rather than below-the-fold lazy items.
- Manual driving: the first tap after a `uiautomator dump` is swallowed (send a dummy tap first); `FLAG_SECURE` blacks out screenshots while a PIN is set; screenshots omit dialogs but UI dumps include them; `am broadcast` cannot reach the non-exported receivers.

## Gotchas

- Unit tests run on the JVM with `unitTests.isReturnDefaultValues = true`, so `android.util.*` (e.g. `Base64`, used by `PinHasher`) returns defaults. PIN hashing is covered only in `androidTest`. Keep new logic in plain Kotlin where possible so it stays JVM-testable.
- `res/` launcher assets (`drawable-nodpi/ic_launcher_fg.png`, `floralis_logo.png`) were generated from the supplied logo; the adaptive icon background colour is `ic_launcher_background`.
- Widgets, share sheet, SAF backup/restore, PIN lock, a real alarm notification, PNG and PDF (via `PdfRenderer`) have now been exercised on the API 37 emulator. Not yet exercised: encrypted backup with a password, the automatic-backup WorkManager run, process death, physical-device biometrics.
