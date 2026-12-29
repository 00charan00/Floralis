# Floralis 🌸 — Your little space to bloom

An offline Android tracker for periods, cycle phases, mood, symptoms, weight/BMI and medication.
Kotlin, Jetpack Compose, Material 3, MVVM. One theme (Blush Pink, light only).

## Privacy

- No internet: the app does not declare `android.permission.INTERNET`.
- No backend, database, accounts, ads, analytics or cloud.
- All data lives as JSON files in the app's private storage.
- Optional PIN lock (with biometrics). Screenshots are blocked while a PIN is set.
- Sharing only happens when you choose it, through Android's share sheet.

## Features

| Area | What it does |
|---|---|
| **Home** | Cycle day and phase, next period estimate, today's flow, safe-days card (optional), mood/symptoms/medication for today, weight & BMI, last 7 days, upcoming reminders, quick actions. |
| **Calendar** | Month view. Fills: logged period (darker = heavier flow), predicted period, estimated ovulation day. A thin bar under each day shows the phase (menstrual, follicular, ovulation, luteal). Dots: fertile, safe, weigh-in, symptoms. Tap a day to start or end a period, set that day's flow, or add a mood. Share icon exports the month as an image. |
| **Periods** | **Period started** / **Period ended** buttons (Home and Calendar). Per-day flow (none, spotting, light, medium, heavy). Marking or unmarking single days makes a period longer, shorter, split or merged. Full history with edit and delete. |
| **Check-in** | Moods (built-in and custom) with intensity and notes; symptoms with severity. |
| **Safe days** | Off by default; turning it on shows a disclaimer. See [Safe days](#safe-days). |
| **Weight & BMI** | Weight log, BMI per entry, monthly weigh-in reminder. See [Weight & BMI](#weight--bmi). |
| **Insights & yearly report** | Cycle and period length trends, mood and symptom frequency, mood by phase. |
| **Medication** | Daily, weekly or one-off reminders with a "taken" log. |
| **Share & Export** | PNG images only: a month calendar with phases (and safe days if you choose), or a summary card. |
| **Backup & restore** | Automatic and manual backups to a folder you pick. See [Backup & restore](#backup--restore). |
| **Widgets** | Period countdown, cycle status, one-tap mood, mini calendar. |
| **Pregnancy & safer sex** | Short offline information page. |

On first launch the app asks for your name and a backup folder. Both are required.

## How the estimates work

Everything below is an **estimate, not medical advice or contraception**, and the app labels it that way.
Predictions are never saved as real period records.

### Periods and predictions
- **Cycle length:** average of up to the last 6 valid cycles (15 to 60 days). With no history it uses the values from onboarding.
- **Period length:** average of your logged periods that have an end date.
- **A period that has started but not ended** lasts your usual period length. Recording flow on a later day extends it to that day, up to 14 days. **Period ended** sets the real end, which can be earlier or later. Days of it after today show as predicted.
- **Ovulation (rough guide):** 14 days before the next predicted period.
- **Phases:** menstrual, then follicular, ovulation (about 3 days around the estimated ovulation day), then luteal.
- **Confidence** (none, low, moderate, good) is shown with predictions.

### Safe days
The fertile window uses one recognised calendar method, never both:
- **Standard Days Method** (CDC / Georgetown IRH): cycle days 8 to 19, for cycles that are mostly 26 to 32 days.
- **Calendar Rhythm Method** (WHO): from your last 6 cycles, shortest − 18 to longest − 11.

Only logged, completed and validated cycles count. There's no estimate when:
- there are fewer than 3 cycles;
- cycles are too irregular;
- a period may be missing from the log;
- the logged dates don't add up;
- the current period is late.

A **safe day** is outside the fertile window and not a logged or predicted period day. A day that can't be estimated is never safe.
Every screen that mentions safe days adds: *Estimate only. Not contraception. No protection from STIs.*

## Weight & BMI

- **BMI** is kg / m², calculated without rounding. It uses the height that applied on each weight's date, so changing your height doesn't rewrite older results. A height *correction* does update all of them.
- **Categories:** WHO adult categories (underweight, normal, overweight, obese I–III). The Asian risk ranges (cut-offs 23 and 27.5) are shown alongside, not instead.
- **Age:** under 20, only the number is shown, because adult categories don't apply.
- **Reminders:** a weigh-in is due a month after your last entry. If you're overdue, the reminder repeats weekly, not daily.
- **Not shared:** weight, height and BMI never appear in shared images. They are only in full backups.

## Backup & restore

- **Destination:** backups go to a folder you pick with Android's file picker. Existing files are never overwritten.
- **Format:** each backup holds the data, the app and backup versions, and a SHA-256 checksum. Restore checks all of it before replacing anything.
- **Never backed up:** your PIN and the backup folder location. The ones on the device are kept when you restore.
- **Encryption** (manual backups only): AES-256-GCM, with a key derived from your password (PBKDF2-HMAC-SHA256).
- **Automatic backups** are checked daily and made when due (default every 30 days, keeping 12). This also catches up on missed runs. They can't be turned off, and they're unencrypted because the app never stores your password.

## Known limitations

- **Late reminders:** Android may delay automatic backups (Doze, battery saver, some manufacturers). If exact alarms are denied, reminders can be a few minutes late.
- **Notifications off:** if you deny notification permission (Android 13+), the app keeps working and tells you reminders won't show.
- **Forgotten PIN:** it can't be recovered. Reinstalling erases your data unless you have a backup.
- **Widgets:** Android may throttle how often widgets refresh, although the app asks for a refresh after every change.
- **Leaving the app:** with a PIN set, it locks again 30 seconds after you leave, or 3 minutes while a file picker or share sheet is open. Turning the screen off locks it immediately.

## Build & run

- **Requirements:** Android Studio, JDK 17+, Android SDK `compileSdk` 37.1, `minSdk` 26.

```
./gradlew app:assembleDebug              # build
./gradlew app:testDebugUnitTest          # JVM unit tests
./gradlew app:connectedDebugAndroidTest  # device / emulator tests
./gradlew app:assembleRelease            # unsigned release; sign with your own keystore
```

## Project layout

```
com.floralis.app
├─ data/models      Serializable models
├─ data/local       JsonStore: atomic writes (tmp → fsync → rename), .bak recovery, .corrupt kept
├─ data/repository  FloralisRepository: the single source of truth and the only writer
├─ data/backup      BackupManager (checksum, AES-GCM), BackupWriter (folder), BackupScheduler / Worker
├─ data/export      ExportFilter (privacy rules), ExportEngine (PNG images, FileProvider sharing)
├─ domain/cycle     CycleEngine, PeriodDays, CycleHistory, FertilityEstimator
├─ domain/health    Bmi
├─ domain/insights  InsightsCalculator, YearlyReport
├─ presentation/*   Compose screens + MainViewModel
├─ widgets          Four Glance widgets
├─ notifications    Notifier (AlarmManager), receivers
├─ security         PIN hashing, lock screen, lock policy, biometrics
└─ ui               Theme, shared components, charts
```

**Data files** live under `files/data/`: `profile`, `settings`, `periods`, `moods`, `symptoms`, `weights`, `medications`, `reminders` and `events`, each a `.json` file.
- `events.json` is from the removed calendar-events feature and is only kept for compatibility.
- Files from other removed features are ignored.

## Tests

- **Unit (JVM):** run with `testDebugUnitTest`. Coverage:
  - the cycle engine and per-day period editing;
  - the fertile window and safe days;
  - BMI and the weigh-in schedule;
  - storage (corruption, atomic writes, restarts) and backups (round trip, encryption, tampering, older-version compatibility);
  - export privacy, the calendar export, insights, reminders and the lock policy.
- **Instrumented** (needs a device or emulator): PNG rendering and sharing, FileProvider limits, temporary-file cleanup, onboarding and core screens, PIN hashing.
