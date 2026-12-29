package com.floralis.app.data.repository

import android.content.Context
import com.floralis.app.data.local.JsonStore
import com.floralis.app.data.models.*
import com.floralis.app.domain.cycle.PeriodDays
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID

/**
 * Centralised repository and single source of truth. All screens, widgets, workers and exports read
 * [data]; all writes go through the mutation functions here, which validate, persist atomically to the
 * matching JSON file and then publish the new snapshot.
 */
class FloralisRepository(val filesDir: File) {
    val store = JsonStore(File(filesDir, "data"))

    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()
    private val publishLock = Mutex()

    /** Called whenever data changes (widget refresh, reminder rescheduling). Set by the Application. */
    var onChanged: (() -> Unit)? = null

    companion object {
        const val PROFILE = "profile.json"; const val SETTINGS = "settings.json"
        const val PERIODS = "periods.json"; const val MOODS = "moods.json"
        const val SYMPTOMS = "symptoms.json"; const val WEIGHTS = "weights.json"
        const val MEDS = "medications.json"; const val REMINDERS = "reminders.json"
        const val EVENTS = "events.json"
        fun newId() = UUID.randomUUID().toString()

        fun from(context: Context) = FloralisRepository(context.filesDir)
    }

    /** Loads everything from disk. Safe to call repeatedly (e.g. after restore). */
    suspend fun load() {
        val s = store
        val profile = s.read(PROFILE, ProfileFile.serializer()) { ProfileFile() }.data
        val settings = s.read(SETTINGS, SettingsFile.serializer()) { SettingsFile() }.data
        // Flow entries that no longer belong to their period (e.g. from a hand-edited or restored file) are ignored.
        val periods = s.read(PERIODS, PeriodsFile.serializer()) { PeriodsFile() }.items.map { PeriodDays.pruned(it) }
        val moods = s.read(MOODS, MoodsFile.serializer()) { MoodsFile() }
        val symptoms = s.read(SYMPTOMS, SymptomsFile.serializer()) { SymptomsFile() }
        val weights = s.read(WEIGHTS, WeightsFile.serializer()) { WeightsFile() }.items
        val meds = s.read(MEDS, MedicationsFile.serializer()) { MedicationsFile() }
        val reminders = s.read(REMINDERS, RemindersFile.serializer()) { RemindersFile() }.items
        val events = s.read(EVENTS, EventsFile.serializer()) { EventsFile() }.items
        _data.value = AppData(
            profile, settings, periods, moods.items, moods.custom, symptoms.items, symptoms.custom,
            weights, meds.items, meds.logs, reminders, events,
        )
        _loaded.value = true
    }

    private fun publish(transform: (AppData) -> AppData) {
        _data.value = transform(_data.value)
        onChanged?.invoke()
    }

    // ---- Profile & settings ----
    suspend fun updateProfile(t: (Profile) -> Profile) = publishLock.withLock {
        val p = store.update(PROFILE, ProfileFile.serializer(), { ProfileFile() }) { it.copy(data = t(it.data)) }.data
        publish { it.copy(profile = p) }
    }

    suspend fun updateSettings(t: (Settings) -> Settings) = publishLock.withLock {
        val s = store.update(SETTINGS, SettingsFile.serializer(), { SettingsFile() }) { it.copy(data = t(it.data)) }.data
        publish { it.copy(settings = s) }
    }

    // ---- Periods ----
    /** Returns an error message, or null on success. Validates dates and overlap. */
    suspend fun savePeriod(record: PeriodRecord): String? = publishLock.withLock {
        val err = validatePeriod(record, _data.value.periods)
        if (err != null) return@withLock err
        // Changing a period's dates keeps the flow of days that stay in it and drops flow for days that leave it.
        val clean = PeriodDays.pruned(record)
        val items = store.update(PERIODS, PeriodsFile.serializer(), { PeriodsFile() }) { f ->
            val without = f.items.filterNot { it.id == clean.id }
            f.copy(items = (without + clean).sortedBy { it.start })
        }.items
        publish { it.copy(periods = items) }
        null
    }

    /**
     * Records (or with a null [flow], clears) the flow for one day of a logged period. The date must belong to that period.
     * Returns an error message or null.
     */
    suspend fun saveDailyFlow(periodId: String, date: java.time.LocalDate, flow: DailyFlow?, today: java.time.LocalDate = java.time.LocalDate.now()): String? =
        publishLock.withLock {
            val current = _data.value.periods.firstOrNull { it.id == periodId } ?: return@withLock "That period no longer exists."
            val updated = PeriodDays.withFlow(current, date, flow, today) ?: return@withLock "Flow can only be recorded for days of this period that have started."
            val items = store.update(PERIODS, PeriodsFile.serializer(), { PeriodsFile() }) { f ->
                f.copy(items = f.items.map { if (it.id == periodId) updated else it })
            }.items
            publish { it.copy(periods = items) }
            null
        }

    /**
     * Marks [date] as a period day with [flow], or (null) as not a period day, extending, shortening, splitting or creating
     * periods as needed (see [PeriodDays.setDay]). Returns an error message or null.
     */
    suspend fun setPeriodDay(date: java.time.LocalDate, flow: DailyFlow?, today: java.time.LocalDate = java.time.LocalDate.now()): String? =
        publishLock.withLock {
            val d = _data.value
            val openDays = com.floralis.app.domain.cycle.CycleEngine(d.periods, d.profile.avgCycleLength, d.profile.avgPeriodLength).stats.avgPeriod
            val edit = PeriodDays.setDay(d.periods, date, flow, today, openDays) { newId() }
            edit.error?.let { return@withLock it }
            val items = store.update(PERIODS, PeriodsFile.serializer(), { PeriodsFile() }) { f -> f.copy(items = edit.periods) }.items
            publish { it.copy(periods = items) }
            null
        }

    /** "Period ended" on [date]: sets the end of the latest period that started up to 14 days before. Error message or null. */
    suspend fun endPeriodOn(date: java.time.LocalDate, today: java.time.LocalDate = java.time.LocalDate.now()): String? {
        if (date.isAfter(today)) return "A period can't end on a day that hasn't arrived yet."
        val p = PeriodDays.endedOn(_data.value.periods, date) ?: return "No period started in the 14 days before this day."
        return savePeriod(p)
    }

    suspend fun deletePeriod(id: String) = publishLock.withLock {
        val items = store.update(PERIODS, PeriodsFile.serializer(), { PeriodsFile() }) { f ->
            f.copy(items = f.items.filterNot { it.id == id })
        }.items
        publish { it.copy(periods = items) }
    }

    // ---- Moods ----
    suspend fun saveMood(e: MoodEntry) = publishLock.withLock {
        val f = store.update(MOODS, MoodsFile.serializer(), { MoodsFile() }) { f ->
            f.copy(items = f.items.filterNot { it.id == e.id } + e)
        }
        publish { it.copy(moods = f.items) }
    }

    suspend fun deleteMood(id: String) = publishLock.withLock {
        val f = store.update(MOODS, MoodsFile.serializer(), { MoodsFile() }) { f -> f.copy(items = f.items.filterNot { it.id == id }) }
        publish { it.copy(moods = f.items) }
    }

    suspend fun addCustomMood(emoji: String, name: String) = publishLock.withLock {
        val f = store.update(MOODS, MoodsFile.serializer(), { MoodsFile() }) { f ->
            f.copy(custom = f.custom + CustomChoice(newId(), emoji, name.trim(), "mood"))
        }
        publish { it.copy(customMoods = f.custom) }
    }

    // ---- Symptoms ----
    suspend fun saveSymptom(e: SymptomEntry) = publishLock.withLock {
        val f = store.update(SYMPTOMS, SymptomsFile.serializer(), { SymptomsFile() }) { f ->
            f.copy(items = f.items.filterNot { it.id == e.id } + e)
        }
        publish { it.copy(symptoms = f.items) }
    }

    suspend fun deleteSymptom(id: String) = publishLock.withLock {
        val f = store.update(SYMPTOMS, SymptomsFile.serializer(), { SymptomsFile() }) { f -> f.copy(items = f.items.filterNot { it.id == id }) }
        publish { it.copy(symptoms = f.items) }
    }

    suspend fun addCustomSymptom(name: String) = publishLock.withLock {
        val f = store.update(SYMPTOMS, SymptomsFile.serializer(), { SymptomsFile() }) { f ->
            f.copy(custom = f.custom + CustomChoice(newId(), "", name.trim(), "symptom"))
        }
        publish { it.copy(customSymptoms = f.custom) }
    }

    // ---- Weight ----
    /** One entry per day: logging again on the same date replaces that day's value. Returns an error message or null. */
    suspend fun saveWeight(e: WeightEntry): String? = publishLock.withLock {
        if (!(e.kg in 20f..400f)) return@withLock "Please enter a weight between 20 and 400 kg."
        if (runCatching { java.time.LocalDate.parse(e.date) }.getOrNull() == null) return@withLock "Invalid date."
        val items = store.update(WEIGHTS, WeightsFile.serializer(), { WeightsFile() }) { f ->
            f.copy(items = (f.items.filterNot { it.id == e.id || it.date == e.date } + e).sortedBy { it.date })
        }.items
        publish { it.copy(weights = items) }
        null
    }

    suspend fun deleteWeight(id: String) = publishLock.withLock {
        val items = store.update(WEIGHTS, WeightsFile.serializer(), { WeightsFile() }) { f ->
            f.copy(items = f.items.filterNot { it.id == id })
        }.items
        publish { it.copy(weights = items) }
    }

    // ---- Medications ----
    suspend fun saveMedication(m: Medication) = publishLock.withLock {
        val f = store.update(MEDS, MedicationsFile.serializer(), { MedicationsFile() }) { f ->
            f.copy(items = f.items.filterNot { it.id == m.id } + m)
        }
        publish { it.copy(medications = f.items) }
    }

    suspend fun deleteMedication(id: String) = publishLock.withLock {
        val f = store.update(MEDS, MedicationsFile.serializer(), { MedicationsFile() }) { f ->
            f.copy(items = f.items.filterNot { it.id == id }, logs = f.logs.filterNot { it.medicationId == id })
        }
        publish { it.copy(medications = f.items, medicationLogs = f.logs) }
    }

    /** One log per medication per day: re-marking replaces the previous status. */
    suspend fun logMedication(medId: String, date: String, status: String, time: String) = publishLock.withLock {
        val f = store.update(MEDS, MedicationsFile.serializer(), { MedicationsFile() }) { f ->
            f.copy(logs = f.logs.filterNot { it.medicationId == medId && it.date == date } +
                MedicationLog(newId(), medId, date, status, time))
        }
        publish { it.copy(medicationLogs = f.logs) }
    }

    // ---- Events & reminders ----
    suspend fun saveEvent(e: CalendarEvent) = publishLock.withLock {
        val items = store.update(EVENTS, EventsFile.serializer(), { EventsFile() }) { f ->
            f.copy(items = f.items.filterNot { it.id == e.id } + e)
        }.items
        publish { it.copy(events = items) }
    }

    suspend fun deleteEvent(id: String) = publishLock.withLock {
        val items = store.update(EVENTS, EventsFile.serializer(), { EventsFile() }) { f ->
            f.copy(items = f.items.filterNot { it.id == id })
        }.items
        publish { it.copy(events = items) }
    }

    suspend fun saveReminder(r: CustomReminder) = publishLock.withLock {
        val items = store.update(REMINDERS, RemindersFile.serializer(), { RemindersFile() }) { f ->
            f.copy(items = f.items.filterNot { it.id == r.id } + r)
        }.items
        publish { it.copy(reminders = items) }
    }

    suspend fun deleteReminder(id: String) = publishLock.withLock {
        val items = store.update(REMINDERS, RemindersFile.serializer(), { RemindersFile() }) { f ->
            f.copy(items = f.items.filterNot { it.id == id })
        }.items
        publish { it.copy(reminders = items) }
    }

    // ---- Whole-data operations ----
    /** Replaces everything on disk with [snapshot] (used by restore, after validation). */
    suspend fun replaceAll(snapshot: AppData) = publishLock.withLock {
        val s = store
        s.write(PROFILE, ProfileFile.serializer(), ProfileFile(data = snapshot.profile))
        s.write(SETTINGS, SettingsFile.serializer(), SettingsFile(data = snapshot.settings))
        s.write(PERIODS, PeriodsFile.serializer(), PeriodsFile(items = snapshot.periods.map { PeriodDays.pruned(it) }))
        s.write(MOODS, MoodsFile.serializer(), MoodsFile(items = snapshot.moods, custom = snapshot.customMoods))
        s.write(SYMPTOMS, SymptomsFile.serializer(), SymptomsFile(items = snapshot.symptoms, custom = snapshot.customSymptoms))
        s.write(WEIGHTS, WeightsFile.serializer(), WeightsFile(items = snapshot.weights))
        s.write(MEDS, MedicationsFile.serializer(), MedicationsFile(items = snapshot.medications, logs = snapshot.medicationLogs))
        s.write(REMINDERS, RemindersFile.serializer(), RemindersFile(items = snapshot.reminders))
        s.write(EVENTS, EventsFile.serializer(), EventsFile(items = snapshot.events))
        publish { snapshot.copy(periods = snapshot.periods.map { PeriodDays.pruned(it) }) }
    }

    /** Permanently deletes all records and settings. */
    suspend fun deleteEverything() = publishLock.withLock {
        listOf(PROFILE, SETTINGS, PERIODS, MOODS, SYMPTOMS, WEIGHTS, MEDS, REMINDERS, EVENTS)
            .forEach { store.delete(it) }
        publish { AppData() }
    }

    fun validatePeriod(r: PeriodRecord, existing: List<PeriodRecord>): String? {
        val start = runCatching { java.time.LocalDate.parse(r.start) }.getOrNull() ?: return "Invalid start date."
        val end = r.end?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() ?: return "Invalid end date." }
        if (end != null && end.isBefore(start)) return "The end date can't be before the start date."
        val effEnd = end ?: start
        existing.filter { it.id != r.id }.forEach { o ->
            val os = java.time.LocalDate.parse(o.start)
            // A period still in progress can run up to 14 days, so a new start inside that span is the same period.
            val oe = o.end?.let { java.time.LocalDate.parse(it) } ?: os.plusDays(PeriodDays.OPEN_PERIOD_MAX_DAYS - 1L)
            val label = os.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy"))
            if (!start.isAfter(oe) && !effEnd.isBefore(os)) {
                return if (o.end == null) "A period is already in progress (started $label). Mark it ended first."
                else "This overlaps with a period you've already logged (starting $label)."
            }
        }
        return null
    }
}
