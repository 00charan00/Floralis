package com.floralis.app.data.models

import kotlinx.serialization.Serializable

/** Current on-disk schema version. Bump and add a migration in JsonStore when changing. */
const val SCHEMA_VERSION = 1

/** Dates are stored as ISO strings (yyyy-MM-dd) so files stay human-readable and timezone-safe. */
typealias IsoDate = String

@Serializable
data class Profile(
    val name: String = "",
    val dateOfBirth: IsoDate? = null,
    val avgCycleLength: Int = 28,
    val avgPeriodLength: Int = 5,
    val lastPeriodStart: IsoDate? = null,
    /** Height in centimetres; used with logged weights to compute BMI. */
    val heightCm: Float? = null,
    /**
     * Height measurements over time, so each weight uses the height in effect on its own date. [heightCm] always holds the
     * latest value. Empty for data saved by earlier versions, in which case [heightCm] applies to every date.
     */
    val heightHistory: List<HeightEntry> = emptyList(),
    val onboarded: Boolean = false,
)

/** A height measurement that applies from [date] onwards. */
@Serializable
data class HeightEntry(val date: IsoDate, val cm: Float)

@Serializable
data class Settings(
    val pinHash: String? = null,
    val pinSalt: String? = null,
    /** Number of digits in the PIN (so the lock screen can check at exactly that length and report a wrong PIN). */
    val pinLength: Int = 0,
    val biometric: Boolean = false,
    val discreetNotifications: Boolean = false,
    val periodReminder: Boolean = true,
    val periodReminderDaysBefore: Int = 2,
    val moodReminder: Boolean = false,
    val moodReminderTime: String = "20:00",
    val checkInReminder: Boolean = false,
    val checkInReminderTime: String = "09:00",
    /** Monthly nudge to log weight (and repeated weekly while overdue). */
    val weightReminder: Boolean = true,
    /** Automatic backup is mandatory in the UI (it can't be switched off); the flag stays for file compatibility. */
    val autoBackup: Boolean = true,
    /** Optional, off by default: shows estimated lower/higher-chance days on Home and the Calendar. */
    val showSafeDays: Boolean = false,
    val backupFrequencyDays: Int = 30,
    val backupRetention: Int = 12,
    val backupFolderUri: String? = null,
    val backupEncrypted: Boolean = false,
    val lastBackupDate: IsoDate? = null,
)

@Serializable
data class PeriodRecord(
    val id: String,
    val start: IsoDate,
    val end: IsoDate? = null,
    val flow: String = "MEDIUM",
    val spotting: Boolean = false,
    val notes: String = "",
    /**
     * Flow recorded for individual days of this period (ISO date -> [DailyFlow] name). A date that is absent has not been
     * recorded; "NONE" means the user explicitly recorded no flow. Keys are always within the period's own dates.
     */
    val dailyFlow: Map<IsoDate, String> = emptyMap(),
)

@Serializable
data class MoodEntry(
    val id: String,
    val date: IsoDate,
    val time: String = "12:00",
    val emoji: String,
    val name: String,
    val intensity: Int = 3,
    val notes: String = "",
)

@Serializable
data class CustomChoice(val id: String, val emoji: String, val name: String, val kind: String)

@Serializable
data class SymptomEntry(
    val id: String,
    val date: IsoDate,
    val name: String,
    val severity: String = "MILD",
    val notes: String = "",
)

@Serializable
data class WeightEntry(
    val id: String,
    val date: IsoDate,
    val kg: Float,
)

@Serializable
data class Medication(
    val id: String,
    val name: String,
    val dosage: String = "",
    val time: String = "08:00",
    val startDate: IsoDate,
    val endDate: IsoDate? = null,
    val repeat: String = "DAILY", // DAILY, WEEKLY, ONCE
    val notes: String = "",
)

@Serializable
data class MedicationLog(
    val id: String,
    val medicationId: String,
    val date: IsoDate,
    val status: String, // TAKEN, SKIPPED
    val time: String = "",
)

@Serializable
data class CalendarEvent(
    val id: String,
    val date: IsoDate,
    val title: String,
    val notes: String = "",
    val important: Boolean = false,
)

@Serializable
data class CustomReminder(
    val id: String,
    val title: String,
    val time: String,
    val enabled: Boolean = true,
)


// --- Collection wrappers (one JSON file each) ---

@Serializable data class ProfileFile(val schema: Int = SCHEMA_VERSION, val data: Profile = Profile())
@Serializable data class SettingsFile(val schema: Int = SCHEMA_VERSION, val data: Settings = Settings())
@Serializable data class PeriodsFile(val schema: Int = SCHEMA_VERSION, val items: List<PeriodRecord> = emptyList())
@Serializable data class MoodsFile(
    val schema: Int = SCHEMA_VERSION,
    val items: List<MoodEntry> = emptyList(),
    val custom: List<CustomChoice> = emptyList(),
)
@Serializable data class SymptomsFile(
    val schema: Int = SCHEMA_VERSION,
    val items: List<SymptomEntry> = emptyList(),
    val custom: List<CustomChoice> = emptyList(),
)
@Serializable data class WeightsFile(val schema: Int = SCHEMA_VERSION, val items: List<WeightEntry> = emptyList())
@Serializable data class MedicationsFile(
    val schema: Int = SCHEMA_VERSION,
    val items: List<Medication> = emptyList(),
    val logs: List<MedicationLog> = emptyList(),
)
@Serializable data class RemindersFile(val schema: Int = SCHEMA_VERSION, val items: List<CustomReminder> = emptyList())
@Serializable data class EventsFile(val schema: Int = SCHEMA_VERSION, val items: List<CalendarEvent> = emptyList())

/** Complete in-memory snapshot; used for backup, export and widgets. */
@Serializable
data class AppData(
    val profile: Profile = Profile(),
    val settings: Settings = Settings(),
    val periods: List<PeriodRecord> = emptyList(),
    val moods: List<MoodEntry> = emptyList(),
    val customMoods: List<CustomChoice> = emptyList(),
    val symptoms: List<SymptomEntry> = emptyList(),
    val customSymptoms: List<CustomChoice> = emptyList(),
    val weights: List<WeightEntry> = emptyList(),
    val medications: List<Medication> = emptyList(),
    val medicationLogs: List<MedicationLog> = emptyList(),
    val reminders: List<CustomReminder> = emptyList(),
    val events: List<CalendarEvent> = emptyList(),
)

enum class Flow(val label: String) { SPOTTING("Spotting"), LIGHT("Light"), MEDIUM("Medium"), HEAVY("Heavy") }

/** Flow on one day of a period. Not recorded is the absence of an entry, which is different from [NONE]. */
enum class DailyFlow(val label: String) { NONE("None"), SPOTTING("Spotting"), LIGHT("Light"), MEDIUM("Medium"), HEAVY("Heavy") }
enum class Severity(val label: String) { MILD("Mild"), MODERATE("Moderate"), SEVERE("Severe") }
enum class Phase(val label: String) { MENSTRUAL("Menstrual"), FOLLICULAR("Follicular"), OVULATION("Ovulation"), LUTEAL("Luteal") }

val DEFAULT_MOODS = listOf(
    "😊" to "Happy", "😢" to "Sad", "😰" to "Anxious", "😤" to "Irritated", "😌" to "Calm",
    "🥺" to "Emotional", "🌧️" to "Sensitive", "⚡" to "Energetic", "😴" to "Tired", "🫂" to "Lonely",
    "🥰" to "Loved", "😣" to "Stressed", "🤩" to "Excited", "🫠" to "Unmotivated",
)

val DEFAULT_SYMPTOMS = listOf(
    "Cramps", "Headache", "Back pain", "Breast tenderness", "Bloating", "Acne",
    "Fatigue", "Nausea", "Food cravings", "Appetite changes", "Sleep problems", "Dizziness",
)
