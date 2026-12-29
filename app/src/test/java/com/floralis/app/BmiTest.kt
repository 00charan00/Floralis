package com.floralis.app

import com.floralis.app.data.models.AppData
import com.floralis.app.data.models.Profile
import com.floralis.app.data.models.Settings
import com.floralis.app.data.models.WeightEntry
import com.floralis.app.domain.health.Bmi
import com.floralis.app.domain.health.BmiCategory
import com.floralis.app.notifications.Notifier
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class BmiTest {
    private val today = LocalDate.of(2026, 6, 15)
    private fun w(date: String, kg: Float) = WeightEntry(date, date, kg)

    @Test fun bmiFormula() {
        assertEquals(22.0f, Bmi.value(60f, 165.15f)!!, 0.05f)   // 60 / 1.6515^2
        assertEquals(24.99f, Bmi.value(68f, 165f)!!, 0.05f)
        assertEquals(20.4f, Bmi.value(50f, 156.5f)!!, 0.1f)
    }

    @Test fun invalidInputsGiveNoBmi() {
        assertNull(Bmi.value(60f, 0f)); assertNull(Bmi.value(60f, 50f)); assertNull(Bmi.value(60f, 300f))
        assertNull(Bmi.value(5f, 165f)); assertNull(Bmi.value(500f, 165f))
        assertNull(Bmi.result(60f, null, 30))
    }

    @Test fun whoCategoryBoundaries() {
        assertEquals(BmiCategory.UNDERWEIGHT, Bmi.category(18.49f))
        assertEquals(BmiCategory.HEALTHY, Bmi.category(18.5f))
        assertEquals(BmiCategory.HEALTHY, Bmi.category(24.99f))
        assertEquals(BmiCategory.OVERWEIGHT, Bmi.category(25f))
        assertEquals(BmiCategory.OVERWEIGHT, Bmi.category(29.99f))
        assertEquals(BmiCategory.OBESE, Bmi.category(30f))
    }

    @Test fun noCategoryUnder18ButValueStillShown() {
        val child = Bmi.result(40f, 150f, 15)!!
        assertNull(child.category); assertTrue(child.value > 0)
        assertNotNull(Bmi.result(60f, 165f, 18)!!.category)
        assertNotNull(Bmi.result(60f, 165f, null)!!.category) // unknown age: show the adult guide
    }

    @Test fun ageFromDob() {
        assertEquals(30, Bmi.ageYears("1995-06-16", today)) // birthday is tomorrow
        assertEquals(31, Bmi.ageYears("1995-06-15", today)) // birthday is today
        assertNull(Bmi.ageYears(null, today)); assertNull(Bmi.ageYears("nope", today))
    }

    @Test fun monthlyDueRule() {
        assertTrue(Bmi.isDue(null, today))
        assertFalse(Bmi.isDue(LocalDate.of(2026, 5, 16), today))   // due 2026-06-16
        assertTrue(Bmi.isDue(LocalDate.of(2026, 5, 15), today))    // due today
        assertTrue(Bmi.isDue(LocalDate.of(2026, 1, 1), today))
        assertTrue(Bmi.isDue(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28))) // month-end clamps to Feb 28
    }

    @Test fun summaryTrendsAndBmi() {
        val weights = listOf(w("2026-04-15", 62f), w("2026-05-15", 61f), w("2026-06-14", 60f))
        val s = Bmi.summary(weights, Profile(heightCm = 165f, dateOfBirth = "1995-01-01"), today)
        assertEquals(60f, s.latest!!.kg); assertEquals(-1f, s.changeSinceLastMonthKg!!, 0.01f); assertEquals(-2f, s.changeSinceFirstKg!!, 0.01f)
        assertEquals(22.0f, s.bmi!!.value, 0.1f); assertEquals(BmiCategory.HEALTHY, s.bmi!!.category)
        assertFalse(s.dueForUpdate); assertEquals(LocalDate.of(2026, 7, 14), s.nextDue)
    }

    @Test fun summaryWithoutHeightOrWeights() {
        val none = Bmi.summary(emptyList(), Profile(), today)
        assertNull(none.latest); assertNull(none.bmi); assertTrue(none.dueForUpdate)
        val noHeight = Bmi.summary(listOf(w("2026-06-01", 60f)), Profile(), today)
        assertNull(noHeight.bmi); assertNull(noHeight.changeSinceLastMonthKg)
    }

    @Test fun summaryIgnoresUnorderedInput() {
        val s = Bmi.summary(listOf(w("2026-06-14", 60f), w("2026-04-15", 62f)), Profile(heightCm = 165f), today)
        assertEquals("2026-06-14", s.latest!!.date)
    }

    // ---- reminder scheduling ----
    @Test fun reminderOneMonthAfterLastWeightAt9() {
        val now = LocalDateTime.of(2026, 6, 15, 12, 0)
        assertEquals(LocalDateTime.of(2026, 7, 5, 9, 0), Bmi.nextReminder(LocalDate.of(2026, 6, 5), now))
    }

    @Test fun overdueReminderRepeatsWeeklyNotDaily() {
        val last = LocalDate.of(2026, 4, 1)                                   // due 2026-05-01
        val a = Bmi.nextReminder(last, LocalDateTime.of(2026, 6, 15, 12, 0))   // 05-01 + 7k -> 06-19
        assertEquals(LocalDateTime.of(2026, 6, 19, 9, 0), a)
        val b = Bmi.nextReminder(last, LocalDateTime.of(2026, 6, 19, 9, 30))
        assertEquals(LocalDateTime.of(2026, 6, 26, 9, 0), b)
    }

    @Test fun noWeightYetRemindsTodayIfBefore9ElseNextWeek() {
        assertEquals(LocalDateTime.of(2026, 6, 15, 9, 0), Bmi.nextReminder(null, LocalDateTime.of(2026, 6, 15, 7, 0)))
        assertEquals(LocalDateTime.of(2026, 6, 22, 9, 0), Bmi.nextReminder(null, LocalDateTime.of(2026, 6, 15, 10, 0)))
    }

    @Test fun notifierSchedulesWeightReminderOnlyWhenEnabledAndOnboarded() {
        val now = LocalDateTime.of(2026, 6, 15, 12, 0)
        val base = AppData(profile = Profile(onboarded = true), settings = Settings(periodReminder = false), weights = listOf(w("2026-06-05", 60f)))
        val r = Notifier.computeReminders(base, now).single { it.key == "weight" }
        assertEquals(LocalDateTime.of(2026, 7, 5, 9, 0), r.at)
        assertTrue(Notifier.computeReminders(base.copy(settings = Settings(periodReminder = false, weightReminder = false)), now).none { it.key == "weight" })
        assertTrue(Notifier.computeReminders(base.copy(profile = Profile(onboarded = false)), now).none { it.key == "weight" })
    }

    @Test fun discreetModeHidesWeightReminderText() {
        val now = LocalDateTime.of(2026, 6, 15, 12, 0)
        val d = AppData(profile = Profile(onboarded = true), settings = Settings(periodReminder = false, discreetNotifications = true))
        val r = Notifier.computeReminders(d, now).single { it.key == "weight" }
        assertEquals("Floralis", r.title); assertFalse(r.text.contains("weight", ignoreCase = true))
    }
}
