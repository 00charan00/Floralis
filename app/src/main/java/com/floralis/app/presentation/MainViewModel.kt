package com.floralis.app.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.floralis.app.FloralisApp
import com.floralis.app.data.models.*
import com.floralis.app.data.repository.FloralisRepository
import com.floralis.app.domain.Dates
import com.floralis.app.domain.cycle.CycleEngine
import com.floralis.app.security.PinHasher
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate

/** One shared ViewModel: a thin layer between the UI and the repository (the single source of truth). */
class MainViewModel(app: Application) : AndroidViewModel(app) {
    val repo: FloralisRepository = (app as FloralisApp).repository
    val data: StateFlow<AppData> = repo.data
    val loaded: StateFlow<Boolean> = repo.loaded

    val engine: StateFlow<CycleEngine> = data
        .map { CycleEngine(it.periods, it.profile.avgCycleLength, it.profile.avgPeriodLength) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, CycleEngine(emptyList()))

    /** Set by screens (e.g. Yearly report) to pre-fill the Share & Export Center. Consumed once. */
    var exportPreset: com.floralis.app.data.export.ExportOptions? = null

    private val _locked = MutableStateFlow(true)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()
    private var lockInitialised = false

    /** Called once data has loaded and again whenever the app returns from background. */
    fun evaluateLock(force: Boolean = false) {
        val has = data.value.settings.pinHash != null
        if (!lockInitialised || force) { _locked.value = has; lockInitialised = true }
        if (!has) _locked.value = false
    }

    private val lockPolicy = com.floralis.app.security.LockPolicy()

    /** Immediate lock (e.g. screen turned off). */
    fun lockNow() { if (data.value.settings.pinHash != null) _locked.value = true }
    fun onAppBackgrounded() = lockPolicy.onBackgrounded(android.os.SystemClock.elapsedRealtime())
    /** Locks if the app was away longer than the grace period. A quick picker/share round-trip does not lock. */
    fun onAppForegrounded() { if (lockPolicy.shouldLockOnReturn(android.os.SystemClock.elapsedRealtime())) lockNow() }
    /** Call before launching a system picker or share sheet so returning from it doesn't lock the app. */
    fun beginExternalFlow() = lockPolicy.beginExternalFlow(android.os.SystemClock.elapsedRealtime())
    fun unlockWithBiometric() { _locked.value = false }

    fun tryUnlock(pin: String): Boolean {
        val s = data.value.settings
        val ok = PinHasher.verify(pin, s.pinSalt, s.pinHash)
        if (ok) _locked.value = false
        return ok
    }

    fun setPin(pin: String?) = viewModelScope.launch {
        if (pin == null) repo.updateSettings { it.copy(pinHash = null, pinSalt = null, pinLength = 0, biometric = false) }
        else {
            val salt = PinHasher.newSalt()
            repo.updateSettings { it.copy(pinSalt = salt, pinHash = PinHasher.hash(pin, salt), pinLength = pin.length) }
        }
    }

    fun checkPin(pin: String): Boolean = data.value.settings.let { PinHasher.verify(pin, it.pinSalt, it.pinHash) }

    // ---- Simple pass-throughs ----
    fun updateProfile(t: (Profile) -> Profile) = viewModelScope.launch { repo.updateProfile(t) }
    fun updateSettings(t: (Settings) -> Settings) = viewModelScope.launch { repo.updateSettings(t) }

    fun savePeriod(r: PeriodRecord, onResult: (String?) -> Unit = {}) = viewModelScope.launch { onResult(repo.savePeriod(r)) }
    fun deletePeriod(id: String) = viewModelScope.launch { repo.deletePeriod(id) }

    /** Starts a period today (or on [date]). Ends nothing; returns an error if it overlaps. */
    fun startPeriod(date: LocalDate = LocalDate.now(), onResult: (String?) -> Unit = {}) {
        savePeriod(PeriodRecord(FloralisRepository.newId(), date.toString(), null), onResult)
    }

    /** Ends the latest period that started up to 14 days before [date] on [date]; it can make the period longer or shorter. */
    fun endPeriod(date: LocalDate = LocalDate.now(), onResult: (String?) -> Unit = {}) {
        viewModelScope.launch { onResult(repo.endPeriodOn(date)) }
    }

    /** Marks [date] as a period day with [flow], or (null) as not a period day. Periods grow, shrink, split or appear as needed. */
    fun setPeriodDay(date: LocalDate, flow: DailyFlow?, onResult: (String?) -> Unit = {}) {
        viewModelScope.launch { onResult(repo.setPeriodDay(date, flow)) }
    }

    /** Records or clears (null) the flow for one day of a logged period. */
    fun saveDailyFlow(periodId: String, date: LocalDate, flow: DailyFlow?, onResult: (String?) -> Unit = {}) =
        viewModelScope.launch { onResult(repo.saveDailyFlow(periodId, date, flow)) }

    /** New height from today onwards, or (with [correction]) a fix applied to the whole history. */
    fun setHeight(cm: Float, correction: Boolean = false) =
        updateProfile { com.floralis.app.domain.health.Bmi.withHeight(it, cm, LocalDate.now(), correction) }

    fun saveMood(e: MoodEntry) = viewModelScope.launch { repo.saveMood(e) }
    fun deleteMood(id: String) = viewModelScope.launch { repo.deleteMood(id) }
    fun addCustomMood(emoji: String, name: String) = viewModelScope.launch { repo.addCustomMood(emoji, name) }
    fun saveSymptom(e: SymptomEntry) = viewModelScope.launch { repo.saveSymptom(e) }
    fun deleteSymptom(id: String) = viewModelScope.launch { repo.deleteSymptom(id) }
    fun addCustomSymptom(name: String) = viewModelScope.launch { repo.addCustomSymptom(name) }
    fun saveWeight(e: WeightEntry, onResult: (String?) -> Unit = {}) = viewModelScope.launch { onResult(repo.saveWeight(e)) }
    fun deleteWeight(id: String) = viewModelScope.launch { repo.deleteWeight(id) }
    /** Logs [kg] for [date]; weights are one-per-day so this replaces any entry on that date. */
    fun logWeight(kg: Float, date: LocalDate = LocalDate.now(), onResult: (String?) -> Unit = {}) =
        saveWeight(WeightEntry(FloralisRepository.newId(), date.toString(), kg), onResult)
    fun saveMedication(m: Medication) = viewModelScope.launch { repo.saveMedication(m) }
    fun deleteMedication(id: String) = viewModelScope.launch { repo.deleteMedication(id) }
    fun logMedication(id: String, date: LocalDate, status: String) =
        viewModelScope.launch { repo.logMedication(id, date.toString(), status, Dates.nowTime()) }
    fun saveEvent(e: CalendarEvent) = viewModelScope.launch { repo.saveEvent(e) }
    fun deleteEvent(id: String) = viewModelScope.launch { repo.deleteEvent(id) }
    fun saveReminder(r: CustomReminder) = viewModelScope.launch { repo.saveReminder(r) }
    fun deleteReminder(id: String) = viewModelScope.launch { repo.deleteReminder(id) }

    fun deleteEverything(done: () -> Unit) = viewModelScope.launch {
        com.floralis.app.data.export.ExportEngine.clearAll(getApplication())
        repo.deleteEverything(); done()
    }
}
