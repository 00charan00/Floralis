# CLAUDE.md

Guidance for Claude Code (claude.ai/code) when working in this repository. `README.md` has the user-facing description.

Floralis is an offline Android period/mood/weight tracker. Kotlin, Jetpack Compose, Material 3, MVVM. Single module `:app`, package `com.floralis.app`.

## Product rules (don't break these)

- **No `INTERNET` permission, no database, no accounts, analytics or cloud.**
- **One theme** (Blush Pink, light only, `ui/theme/Theme.kt` `FloralisAppTheme`). Don't add theme switching.
- **Removed on purpose, don't bring back:**
  - the Journal and Self-care features;
  - calendar events / notes (`events.json` and `CalendarEvent` are still read, for file compatibility only);
  - FAQs;
  - PDF, JSON and CSV export.
- **Short copy.** The user asked for short, crisp text everywhere; avoid long sentences and paragraphs.
- **Estimates stay labelled as estimates:**
  - predictions are never saved as `PeriodRecord`s;
  - nothing is ever worded as a diagnosis (pregnancy or otherwise);
  - thresholds and methods must come from a published source, never be invented.

## Commands

Run from the repo root (Windows: `.\gradlew.bat`).

```
./gradlew app:assembleDebug                      # build
./gradlew app:testDebugUnitTest                  # all JVM unit tests (the main verification loop)
./gradlew app:testDebugUnitTest --tests "com.floralis.app.BmiTest"                          # one class
./gradlew app:testDebugUnitTest --tests "com.floralis.app.BmiTest.whoInternationalBoundaries"  # one test
./gradlew app:assembleDebugAndroidTest           # compile instrumented tests
./gradlew app:connectedDebugAndroidTest          # run them (needs a device/emulator)
./gradlew app:assembleRelease                    # unsigned; R8 makes this slow (~2 min)
./gradlew app:lintDebug
```

- Don't pass `--offline`: the Kotlin 2.5.0 build tools aren't cached, so it fails.
- Long Gradle runs can exceed the IDE shell timeout; run them in the background and poll.
- Quick Gradle runs can finish in seconds from cache. To confirm a test actually ran, check `app/build/test-results/testDebugUnitTest/TEST-*.xml`.
- **Toolchain** (bleeding edge; versions live in `gradle/libs.versions.toml`):
  - AGP 9.5.3 with built-in Kotlin, so there is no `kotlin-android` plugin;
  - Kotlin 2.5.0 and Compose BOM 2026.12;
  - `compileSdk` 37.1 (Compose 1.13 requires it) and `minSdk` 26.

## Architecture

**Single source of truth.**
- `FloralisRepository` (`data/repository`) holds a `StateFlow<AppData>` and is the only writer. Every mutation validates, persists atomically, then publishes.
- Screens, widgets, workers, notification receivers and backups all read `repository.data`.
- `FloralisApp` owns the repository (`app.repository`) and wires `repository.onChanged` to refresh widgets, reschedule alarms and re-check the backup worker. So **any repository write has those side effects**.
- Receivers, workers and widgets run outside the UI and must call `repository.load()` if `loaded` is false.

**Storage.**
- `JsonStore` writes one JSON file per collection under `files/data/`: tmp file, fsync, rename; `.bak` fallback on corruption, and the bad file kept as `.corrupt`.
- Models live in `data/models/Models.kt`. Dates are ISO strings (`yyyy-MM-dd`), times `HH:mm`.
- Each file carries a `schema` int, but **there is no migration code yet**.
- Decoding uses `ignoreUnknownKeys`, which is how files from removed features still load. **Adding a field = give it a default.**

**Domain logic is pure Kotlin and unit-tested** (no Android types):
- `domain/cycle/CycleEngine`:
  - averages over the last 6 valid cycles of 15–60 days, falling back to onboarding values;
  - predictions; ovulation = next period − 14 days (a rough guide);
  - phases, and `periodOn`.
- `domain/cycle/PeriodDays`: which days belong to a period, per-day flow, Period ended (`endedOn`), and day marking (`setDay`).
- `domain/cycle/CycleHistory` (`CycleHistoryValidator`): validated, completed, logged cycles only.
- `domain/cycle/FertilityEstimator`: fertile window, plus `isSafeDay(assessment, engine, date)`.
- `domain/health/Bmi`: BMI, WHO and Asian ranges, height history, weigh-in schedule.
- `domain/insights/*`: insights and the yearly report.

**UI.**
- `MainActivity` is a `FragmentActivity`, required for `BiometricPrompt`. Don't switch to `AppCompatActivity`: the theme isn't AppCompat.
- It gates on, in order: loaded, PIN lock (`security/LockScreen`), required setup, onboarding, then `navigation/Navigation.kt`.
- One shared `MainViewModel` fronts the repository for all screens.
- Bottom tabs are Home, Calendar, Check-in and Settings; other screens are routes in `Routes`.
- Widgets and notifications deep-link through a `"route"` intent extra, handled in `FloralisNav`.
- To open Share & Export pre-filled, set `vm.exportPreset` and navigate to `Routes.SHARE` (Calendar and Yearly report do this).

**Reminders.**
- `notifications/Notifier.computeReminders()` is a pure function that derives every reminder from `AppData`: period, mood, check-in, weight, custom and medications.
- `rescheduleAll` cancels the previously registered keys (kept in SharedPreferences) and re-arms them with AlarmManager. It uses exact alarms when allowed and falls back to inexact.
- Alarms are one-shot: `ReminderReceiver` shows the notification, then reschedules.
- `BootReceiver` re-arms everything after a reboot, an app update or a time change.
- The weight reminder repeats weekly while overdue, not daily.

**Widgets** (`widgets/Widgets.kt`, Jetpack Glance):
- Four widgets: period countdown, cycle status, mood and mini calendar.
- They read the repository directly.
- The mood widget logs through an `ActionCallback`.
- Override `provideGlance` and call `provideContent` inside it.

**Backup and export are separate paths with different privacy rules.**
- `data/backup/BackupManager` (full backup):
  - a JSON envelope with a SHA-256 checksum, optionally wrapped in AES-256-GCM (PBKDF2);
  - `validate()` fully checks a file before `restore()` replaces anything;
  - `BackupWriter` and `BackupScheduler` write to a SAF folder through WorkManager: a daily check that backs up when due, which doubles as missed-backup catch-up;
  - automatic backups are unencrypted by design, because no password is stored.
- `data/export` (sharing):
  - `ExportFilter` builds a privacy-filtered `ExportData`, where everything sensitive is opt-in;
  - `ExportEngine` renders **PNG only** into `cacheDir/exports`, shared through FileProvider (`res/xml/file_paths.xml` exposes only that folder);
  - the images are a month calendar (`ReportType.CALENDAR`: period, predicted, ovulation day, phase bars, optional fertile/safe dots, no records or notes) or a summary card;
  - **weight, height and BMI must never appear in shared exports**, only in full backups. `ExportAndInsightsTest` enforces this.

## Invariants (most found by device testing)

**Periods and calendar**
- **One period-day rule:** `PeriodDays.bounds(p, openDays)`.
  - A closed period covers start to end.
  - An open period (started, not ended) covers the usual period length (`stats.avgPeriod`), or up to its last recorded-flow day if that's later, at most 14 days.
  - `CycleEngine.periodOn`, the calendar, Home, `setDay` and `FertilityEstimator` all use it. Never add a second definition: an earlier 5-day vs 14-day mismatch produced phantom period days.
  - `FertilityEstimator` caps open periods at today, because later days are only expected.
- **Period started / ended:**
  - `startPeriod` creates an open period; `validatePeriod` rejects a start inside a period that is still in progress (14-day reach).
  - "Period ended" (`PeriodDays.endedOn`) moves the end of the latest period that started up to 14 days earlier, so it can lengthen or shorten it.
  - Marking a later day's flow in an open period extends it and keeps it open.
- **Calendar look:**
  - Phases are a thin bar under each day, never a cell fill, both in the app and in the PNG export. A light phase tint looked identical to "Predicted", and users read it as predicted period days.
  - Cell fills are only: logged period (alpha by flow), predicted period, estimated ovulation day. A filled period or ovulation day has **no phase bar** (the fill already shows it; a white bar there looked like a stray underline).
  - The day cell is `DayCell` (`CalendarDayCell.kt`, with a `@Preview`). The phase bar is pinned to the bottom and the emoji/dots take the space in between. An earlier `SpaceBetween` layout pushed the bar out of the fixed-height cell, so no phases showed. When changing the cell, render the preview to check the bar is visible. `PhaseCoverageTest` checks the data side.

**Safe days / fertile window** (`Settings.showSafeDays`, off by default; turning it on shows a disclaimer)
- `FertilityEstimator.assess` uses either the Standard Days Method (days 8–19, cycles 26–32) or the WHO Calendar Rhythm Method (shortest − 18 / longest − 11 over 6 cycles). The two are never combined and no margins are added.
- Only validated, completed, logged cycles count. It reports nothing for:
  - too little history;
  - irregular cycles;
  - a suspected missed period;
  - invalid history;
  - a late period.
- The user asked for "safe days" wording. A safe day (`isSafeDay`) is outside the window and not a logged or predicted period day; unknown days are never safe.
- Home shows today's status and the next safe range. The calendar shows fertile/safe dots.
- All wording lives in `ui/components/SafeDays.kt` (`SafeDayText`). Always include the one-line `DISCLAIMER`: estimate, not contraception, no STI protection.
- Covered by `FertilityEstimatorTest` and `SafeDayTest`.

**Data and backup**
- The **backup checksum** is computed over the stored `data` `JsonElement` (`BackupManager.checksumOf`), not over re-encoded typed `AppData`. Re-encoding changes with every model change and would reject all older backups; `BackupCompatTest` guards this.
- `pinHash`, `pinSalt`, `pinLength` and the backup folder URI are stripped from backups, and the device's own values are kept on restore.
- **Mandatory name and backup folder:** `MainActivity` gates on `RequiredSetupScreen` until `profile.name` is non-blank and `settings.backupFolderUri` is set.
- Automatic backup can't be turned off. `Settings.autoBackup` exists only for file compatibility; the scheduler keys off the folder URI.

**App behaviour**
- **Lock policy** (`security/LockPolicy`):
  - 30 s grace after backgrounding, 180 s while an external flow (SAF picker, share sheet) is open; screen-off locks immediately.
  - Call `vm.beginExternalFlow()` before launching any picker or share intent, or the user is re-locked on return.
  - The `NavHostController` is hoisted above the lock/onboarding switch, so the user keeps their place.
- **Widgets** must collect `repository.data` *inside* `provideContent` (`collectAsState`); reading it once leaves them stale.
- **Rotation:** `MainActivity` declares `configChanges`, so rotating doesn't recreate it and form input survives. Fixed layouts must stay scrollable for landscape (Calendar, lock keypad, dialogs).
- **Text:**
  - Pluralise with `Dates.days` or the local `count()` helper; never "1 days".
  - Dates shown to users are always formatted, never raw ISO.
  - Ties (moods, months) must not name a winner in insights or the yearly report.

## Testing

- **Unit tests** run on the JVM with `unitTests.isReturnDefaultValues = true`, so `android.util.*` (for example `Base64`, used by `PinHasher`) returns defaults. PIN hashing is only covered in `androidTest`. Keep new logic in plain Kotlin so it stays JVM-testable.
- **Instrumented tests** (`connectedDebugAndroidTest`): `ExportRenderTest` (PNG rendering, share intent, FileProvider, cleanup) and `FloralisUiTest` (core flows).
  - Pre-grant `POST_NOTIFICATIONS`, and wait for "Welcome" rather than below-the-fold lazy items.
  - They set a fake `backupFolderUri`, because they can't drive the SAF picker.
- **Driving the emulator by hand:**
  - The first tap after a `uiautomator dump` is swallowed, so send a dummy tap first.
  - `FLAG_SECURE` blacks out screenshots while a PIN is set.
  - Screenshots omit dialogs, but UI dumps include them.
  - `am broadcast` can't reach the non-exported receivers.
- **Device coverage:**
  - Exercised on the API 37 emulator: widgets, share sheet, SAF backup/restore, PIN lock, a real alarm notification, PNG export.
  - Not yet exercised:
    - the new calendar PNG and phase bars on a device;
    - encrypted backup with a password;
    - the automatic-backup WorkManager run;
    - process death;
    - physical-device biometrics.

## Other gotchas

- The `res/` launcher assets (`drawable-nodpi/ic_launcher_fg.png`, `floralis_logo.png`) were generated from the supplied logo. The adaptive icon background colour is `ic_launcher_background`.
