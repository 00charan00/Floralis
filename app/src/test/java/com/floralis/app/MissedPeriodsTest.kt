package com.floralis.app

import com.floralis.app.domain.cycle.MissedPeriods
import com.floralis.app.domain.cycle.MissedPeriods.Level
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MissedPeriodsTest {
    private fun d(s: String) = LocalDate.parse(s)
    private val last = d("2026-01-01")
    private fun status(daysAfter: Int, avg: Int = 28, lengths: List<Int> = listOf(28, 28, 28), onPeriod: Boolean = false) =
        MissedPeriods.status(listOf(d("2025-12-04"), last), avg, lengths, last.plusDays(daysAfter.toLong()), onPeriod)!!

    @Test fun levelsFollowTheDocumentedThresholds() {
        assertEquals(Level.ON_TRACK, status(28).level)               // on the estimate
        assertEquals(Level.LATE, status(29).level)                   // past the estimate, still within 38 days
        assertEquals(Level.LATE, status(38).level)                   // FIGO: 38 is still normal
        assertEquals(Level.LONGER_THAN_USUAL, status(39).level)      // FIGO: more than 38 days is infrequent
        assertEquals(Level.LONGER_THAN_USUAL, status(89).level)
        assertEquals(Level.SEE_PROFESSIONAL, status(90).level)       // about 3 months for regular cycles
    }

    @Test fun irregularCyclesWaitSixMonthsBeforeAdvice() {
        val irregular = listOf(24, 35, 28, 40)
        assertEquals(Level.LONGER_THAN_USUAL, status(120, lengths = irregular).level)
        assertEquals(Level.LONGER_THAN_USUAL, status(179, lengths = irregular).level)
        assertEquals(Level.SEE_PROFESSIONAL, status(180, lengths = irregular).level)
        assertEquals(MissedPeriods.ADVICE_DAYS_IRREGULAR, status(120, lengths = irregular).adviceAfterDays)
    }

    @Test fun fewCyclesCountAsUnknownRegularityAndUseThreeMonths() {
        assertEquals(Level.SEE_PROFESSIONAL, status(90, lengths = listOf(20, 40)).level)
    }

    @Test fun aPeriodInProgressIsAlwaysOnTrack() {
        assertEquals(Level.ON_TRACK, status(100, onPeriod = true).level)
        assertEquals(0, status(100, onPeriod = true).expectedMissed)
    }

    @Test fun expectedMissedCountsWholeUsualCyclesOnlyBeyond38Days() {
        assertEquals(0, status(35).expectedMissed)
        assertEquals(1, status(39).expectedMissed)    // 39 / 28
        assertEquals(1, status(55).expectedMissed)
        assertEquals(2, status(56).expectedMissed)
        assertEquals(3, status(90).expectedMissed)
    }

    @Test fun noPeriodsMeansNoStatus() {
        assertNull(MissedPeriods.status(emptyList(), 28, emptyList(), last, false))
    }

    @Test fun gapsListFinishedAndCurrentStretches() {
        val starts = listOf(d("2026-01-01"), d("2026-01-29"), d("2026-03-31"), d("2026-04-28"))   // 28, 61, 28
        val today = d("2026-07-10")                                                              // 73 days after the last start
        val cur = MissedPeriods.status(starts, 28, listOf(28, 61, 28), today, false)
        val g = MissedPeriods.gaps(starts, 28, cur)
        assertEquals(2, g.size)
        assertNull(g[0].end); assertEquals(73, g[0].days); assertEquals(2, g[0].skipped)
        assertEquals(d("2026-03-31"), g[1].end); assertEquals(61, g[1].days); assertEquals(1, g[1].skipped)   // 61/28 = 2, minus the one that arrived
    }

    @Test fun aSlightlyLongCycleIsNotAGap() {
        val starts = listOf(d("2026-01-01"), d("2026-02-08"))   // 38 days
        assertTrue(MissedPeriods.gaps(starts, 28, null).isEmpty())
    }
}
