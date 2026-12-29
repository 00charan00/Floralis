package com.floralis.app

import com.floralis.app.data.models.PeriodRecord
import com.floralis.app.domain.cycle.CycleEngine
import com.floralis.app.domain.cycle.DayChance
import com.floralis.app.domain.cycle.SafeDayStatus
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SafeDaysTest {
    private fun p(start: String, end: String? = null) = PeriodRecord(id = start, start = start, end = end)
    private fun d(s: String) = LocalDate.parse(s)

    /** Four 28-day cycles: starts Jan 1, Jan 29, Feb 26, Mar 26, Apr 23 (last start). */
    private val regular = CycleEngine(listOf(p("2026-01-01", "2026-01-05"), p("2026-01-29", "2026-02-02"), p("2026-02-26", "2026-03-02"), p("2026-03-26", "2026-03-30"), p("2026-04-23", "2026-04-27")))

    @Test fun unavailableWithoutEnoughCycles() {
        assertEquals(SafeDayStatus.NEED_MORE_CYCLES, CycleEngine(emptyList()).safeDayStatus(d("2026-04-30")))
        val two = CycleEngine(listOf(p("2026-01-01"), p("2026-01-29"), p("2026-02-26")))
        assertEquals(SafeDayStatus.NEED_MORE_CYCLES, two.safeDayStatus(d("2026-03-01")))
    }

    @Test fun availableWhenRegular() {
        assertEquals(SafeDayStatus.AVAILABLE, regular.safeDayStatus(d("2026-04-30")))
    }

    @Test fun unavailableWhenIrregular() {
        // cycle lengths 21, 35, 28, 40 -> spread 19 days
        val e = CycleEngine(listOf(p("2026-01-01"), p("2026-01-22"), p("2026-02-26"), p("2026-03-26"), p("2026-05-05")))
        assertEquals(SafeDayStatus.IRREGULAR, e.safeDayStatus(d("2026-05-10")))
    }

    @Test fun pausedWhenPeriodIsLate() {
        // next period predicted 2026-05-21; well past the grace period
        assertEquals(SafeDayStatus.PERIOD_LATE, regular.safeDayStatus(d("2026-05-30")))
        // within the 2-day grace it is still available
        assertEquals(SafeDayStatus.AVAILABLE, regular.safeDayStatus(d("2026-05-22")))
    }

    @Test fun fertileWindowIsWidenedAndNeverSafe() {
        // ovulation = Apr 23 + 28 - 14 = May 7; fertile = May 2..May 8; widened by 2 -> Apr 30..May 10
        val ov = d("2026-05-07")
        assertEquals(ov, regular.ovulationFor(d("2026-04-23")))
        for (day in listOf("2026-04-30", "2026-05-02", "2026-05-07", "2026-05-08", "2026-05-10")) {
            assertEquals("$day should be higher chance", DayChance.HIGHER, regular.chanceOn(d(day)))
        }
        assertEquals(DayChance.LOWER, regular.chanceOn(d("2026-04-29")))
        assertEquals(DayChance.LOWER, regular.chanceOn(d("2026-05-11")))
    }

    @Test fun periodDaysAreNotCalledLowerChance() {
        assertEquals(DayChance.PERIOD, regular.chanceOn(d("2026-04-24")))
        // predicted next period (May 21 onwards)
        assertEquals(DayChance.PERIOD, regular.chanceOn(d("2026-05-21")))
    }

    @Test fun noEstimateBeforeLastLoggedPeriod() {
        assertNull(regular.chanceOn(d("2026-04-22")))
        assertNull(CycleEngine(emptyList()).chanceOn(d("2026-04-22")))
    }

    @Test fun marginGrowsWithVariability() {
        assertEquals(2, regular.safeMarginDays)
        // 28, 28, 28, 34 -> spread 6 -> margin 3
        val e = CycleEngine(listOf(p("2026-01-01"), p("2026-01-29"), p("2026-02-26"), p("2026-03-26"), p("2026-04-29")))
        assertEquals(3, e.safeMarginDays)
    }
}
