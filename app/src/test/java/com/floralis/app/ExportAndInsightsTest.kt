package com.floralis.app

import com.floralis.app.data.export.*
import com.floralis.app.data.models.*
import com.floralis.app.domain.insights.InsightsCalculator
import com.floralis.app.domain.insights.Range
import com.floralis.app.domain.insights.YearlyReport
import com.floralis.app.notifications.Notifier
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ExportAndInsightsTest {
    private val today = LocalDate.of(2026, 6, 15)

    private fun data() = AppData(
        profile = Profile(name = "Sam", dateOfBirth = "1995-05-05", onboarded = true, heightCm = 163.5f),
        periods = listOf(
            PeriodRecord("1", "2026-03-01", "2026-03-05", notes = "private note"),
            PeriodRecord("2", "2026-03-29", "2026-04-02"),
            PeriodRecord("3", "2026-04-27", "2026-05-01"),
            PeriodRecord("4", "2026-05-25", "2026-05-29"),
        ),
        moods = (1..12).map { MoodEntry("m$it", "2026-05-${it.toString().padStart(2, '0')}", "10:00", "😊", "Happy", notes = "secret mood note") },
        symptoms = listOf(SymptomEntry("s1", "2026-05-26", "Cramps", "MILD"), SymptomEntry("s2", "2026-05-27", "Cramps")),
        weights = listOf(WeightEntry("w1", "2026-05-02", 61.25f)),
    )

    /** The filtered content as text, to check that nothing private is in it. */
    private fun text(e: ExportData) = kotlinx.serialization.json.Json.encodeToString(ExportData.serializer(), e)

    private fun opts(block: (ExportOptions) -> ExportOptions = { it }) =
        block(ExportOptions(from = LocalDate.of(2026, 1, 1), to = today))

    @Test fun privacyDefaultsHideSensitiveData() {
        val e = ExportFilter.build(data(), opts(), today)
        assertNull(e.name); assertNull(e.dateOfBirth)
        assertNull(e.moods); assertNull(e.symptoms)
        assertTrue(e.periods!!.all { it.notes == null })
        val json = text(e)
        assertFalse(json.contains("Sam")); assertFalse(json.contains("1995")); assertFalse(json.contains("private"))
    }

    @Test fun weightAndBmiNeverLeakIntoExports() {
        val all = opts { it.copy(includeName = true, includeDob = true, notes = true, moods = true, symptoms = true, predictedDates = true, cyclePhase = true) }
        val json = text(ExportFilter.build(data(), all, today))
        assertFalse(json.contains("61.25")); assertFalse(json.contains("163.5")); assertFalse(json.lowercase().contains("bmi"))
    }

    @Test fun optInIncludesRequestedData() {
        val e = ExportFilter.build(data(), opts { it.copy(includeName = true, includeDob = true, notes = true, moods = true, symptoms = true) }, today)
        assertEquals("Sam", e.name); assertEquals("1995-05-05", e.dateOfBirth)
        assertEquals("private note", e.periods!!.first().notes)
        assertEquals("secret mood note", e.moods!!.first().notes)
    }

    @Test fun notesToggleDoesNotLeakIntoMoods() {
        val e = ExportFilter.build(data(), opts { it.copy(moods = true) }, today)
        assertTrue(e.moods!!.all { it.notes == null })
    }

    @Test fun dateRangeFiltersRecords() {
        val e = ExportFilter.build(data(), opts { it.copy(from = LocalDate.of(2026, 5, 1), moods = true) }, today)
        assertTrue(e.periods!!.all { it.start >= "2026-04-27" })
        assertEquals(12, e.moods!!.size)
        val none = ExportFilter.build(data(), opts { it.copy(from = LocalDate.of(2020, 1, 1), to = LocalDate.of(2020, 2, 1), statistics = false) }, today)
        assertTrue(none.isEmpty())
    }

    @Test fun predictionsAreLabelledEstimatesAndOptIn() {
        assertNull(ExportFilter.build(data(), opts(), today).predictions)
        val e = ExportFilter.build(data(), opts { it.copy(predictedDates = true, to = today.plusMonths(2)) }, today)
        assertTrue(e.predictions!!.isNotEmpty()); assertTrue(e.predictions!!.all { it.estimated })
    }

    @Test fun emptyReportIsDetected() {
        val e = ExportFilter.build(AppData(), opts { it.copy(statistics = false) }, today)
        assertTrue(e.isEmpty())
    }

    // ---- Calendar image ----
    private fun calendar(safe: Boolean, name: Boolean = false) = ExportFilter.build(
        data().copy(periods = (0..5).map { i -> LocalDate.of(2026, 1, 1).plusDays(28L * i).let { PeriodRecord("c$it", it.toString(), it.plusDays(4).toString()) } }),
        ExportOptions(type = ReportType.CALENDAR, month = java.time.YearMonth.of(2026, 6), safeDays = safe, includeName = name), today,
    )

    @Test fun calendarCoversTheMonthWithPhasesAndNothingPrivate() {
        val e = calendar(safe = false)
        val cal = e.calendar!!
        assertEquals(30, cal.days.size)
        assertTrue(cal.days.any { it.phase == "FOLLICULAR" }); assertTrue(cal.days.any { it.phase == "LUTEAL" })
        assertNull(e.periods); assertNull(e.moods); assertNull(e.stats); assertNull(e.name)
        assertTrue(cal.days.none { it.safe || it.fertile })
        val t = text(e)
        assertFalse(t.contains("61.25")); assertFalse(t.contains("Sam")); assertFalse(t.contains("secret")); assertFalse(t.contains("private"))
    }

    @Test fun calendarSafeDaysOnlyWhenRequestedAndNeverOnFertileDays() {
        val cal = calendar(safe = true).calendar!!
        assertTrue(cal.safeShown)
        assertTrue(cal.days.any { it.safe }); assertTrue(cal.days.any { it.fertile })
        assertTrue(cal.days.none { it.safe && (it.fertile || it.period || it.predicted) })
    }

    @Test fun calendarSafeDaysHiddenWithoutEnoughHistory() {
        val e = ExportFilter.build(AppData(), ExportOptions(type = ReportType.CALENDAR, month = java.time.YearMonth.of(2026, 6), safeDays = true), today)
        assertTrue(e.calendar!!.safeRequested); assertFalse(e.calendar!!.safeShown); assertTrue(e.calendar!!.days.none { it.safe })
    }

    @Test fun calendarNameIsOptIn() {
        assertEquals("Sam", calendar(safe = false, name = true).name)
    }

    // ---- Insights ----
    @Test fun insightsRefuseConclusionsWithTooLittleData() {
        val r = InsightsCalculator.compute(AppData(periods = listOf(PeriodRecord("1", "2026-05-01"), PeriodRecord("2", "2026-05-29"))), Range.ALL, today)
        assertFalse(r.enoughForCycleInsights)
        assertTrue(r.summaries.single().contains("3"))
        assertTrue(InsightsCalculator.compute(AppData(), Range.ALL, today).cycleLengths.isEmpty())
    }

    @Test fun insightsUseActualRecords() {
        val r = InsightsCalculator.compute(data(), Range.ALL, today)
        assertTrue(r.enoughForCycleInsights)
        assertEquals(28, r.avgCycle)
        assertEquals("😊 Happy", r.moodFrequency.first().first); assertEquals(12, r.moodFrequency.first().second)
        assertEquals("Cramps", r.symptomFrequency.first().first)
    }

    @Test fun rangeFilterExcludesOlderRecords() {
        val one = InsightsCalculator.compute(data(), Range.ONE_MONTH, today)
        val all = InsightsCalculator.compute(data(), Range.ALL, today)
        assertTrue(one.cycleLengths.size < all.cycleLengths.size)
    }

    @Test fun yearlyReportTotals() {
        val r = YearlyReport.compute(data(), 2026)
        assertEquals(4, r.totalPeriods); assertEquals(28, r.avgCycle); assertEquals(5, r.avgPeriod)
        assertEquals("😊 Happy", r.topMood); assertTrue(r.hasData)
        assertFalse(YearlyReport.compute(data(), 2019).hasData)
    }

    // ---- Notification scheduling ----
    @Test fun remindersRespectSettingsAndDiscreetMode() {
        val now = LocalDateTime.of(2026, 6, 10, 12, 0)
        val d = data().copy(settings = Settings(periodReminder = true, moodReminder = true, moodReminderTime = "20:00", discreetNotifications = true))
        val list = Notifier.computeReminders(d, now)
        assertTrue(list.any { it.key == "mood" && it.at == LocalDateTime.of(2026, 6, 10, 20, 0) })
        assertTrue(list.all { it.title == "Floralis" })
        assertTrue(list.none { it.key == "journal" })
    }

    @Test fun dailyReminderRollsToTomorrowWhenTimePassed() {
        val now = LocalDateTime.of(2026, 6, 10, 21, 0)
        val d = AppData(settings = Settings(periodReminder = false, moodReminder = true, moodReminderTime = "20:00"))
        assertEquals(LocalDateTime.of(2026, 6, 11, 20, 0), Notifier.computeReminders(d, now).single().at)
    }

    @Test fun disabledAndCustomReminders() {
        val now = LocalDateTime.of(2026, 6, 10, 8, 0)
        val d = AppData(settings = Settings(periodReminder = false), reminders = listOf(CustomReminder("a", "Water", "09:00"), CustomReminder("b", "Off", "10:00", enabled = false)))
        assertEquals(listOf("custom_a"), Notifier.computeReminders(d, now).map { it.key })
    }

    @Test fun medicationScheduleRules() {
        val now = LocalDateTime.of(2026, 6, 10, 12, 0)
        assertEquals(LocalDateTime.of(2026, 6, 11, 8, 0), Notifier.nextMedicationTime("2026-06-01", null, "DAILY", "08:00", now))
        assertNull(Notifier.nextMedicationTime("2026-06-01", "2026-06-09", "DAILY", "08:00", now)) // ended
        assertEquals(LocalDateTime.of(2026, 6, 14, 9, 0), Notifier.nextMedicationTime("2026-06-07", null, "WEEKLY", "09:00", now)) // same weekday as start (Sunday)
        assertNull(Notifier.nextMedicationTime("2026-06-01", null, "ONCE", "08:00", now))
        assertEquals(LocalDateTime.of(2026, 7, 1, 8, 0), Notifier.nextMedicationTime("2026-07-01", null, "DAILY", "08:00", now)) // not started yet
    }

    @Test fun periodReminderIsBeforePredictedStart() {
        val now = LocalDateTime.of(2026, 6, 1, 12, 0) // prediction: 2026-05-25 + 28 = 2026-06-22
        val d = data().copy(settings = Settings(periodReminder = true, periodReminderDaysBefore = 2))
        val r = Notifier.computeReminders(d, now).single { it.key == "period" }
        assertEquals(LocalDateTime.of(2026, 6, 20, 9, 0), r.at)
        assertTrue(r.text.contains("prediction"))
    }
}
