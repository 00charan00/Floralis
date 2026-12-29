package com.floralis.app

import com.floralis.app.data.models.AppData
import com.floralis.app.data.models.MoodEntry
import com.floralis.app.data.models.PeriodRecord
import com.floralis.app.domain.insights.YearlyReport
import org.junit.Assert.*
import org.junit.Test

class YearlyReportTieTest {
    private fun mood(id: String, date: String, name: String) = MoodEntry(id, date, "10:00", "x", name)

    @Test fun aTieIsNotReportedAsAWinner() {
        val d = AppData(moods = listOf(mood("1", "2026-01-01", "Happy"), mood("2", "2026-01-02", "Sad")))
        assertNull(YearlyReport.compute(d, 2026).topMood)
    }

    @Test fun aClearLeaderIsReported() {
        val d = AppData(moods = listOf(mood("1", "2026-01-01", "Happy"), mood("2", "2026-01-02", "Happy"), mood("3", "2026-01-03", "Sad")))
        assertEquals("x Happy", YearlyReport.compute(d, 2026).topMood)
    }

    @Test fun aSingleMoodTypeIsAlwaysTheMostCommon() {
        val d = AppData(moods = listOf(mood("1", "2026-01-01", "Happy")))
        assertEquals("x Happy", YearlyReport.compute(d, 2026).topMood)
    }

    @Test fun evenlyActiveMonthsDoNotCrownAMostActiveMonth() {
        // one period in every month => identical activity
        val periods = (1..12).map { PeriodRecord("p$it", "2026-%02d-05".format(it), "2026-%02d-09".format(it)) }
        val r = YearlyReport.compute(AppData(periods = periods), 2026)
        assertTrue(r.highlights.none { it.contains("most active") })
    }

    @Test fun anOutstandingMonthIsNamed() {
        val periods = (1..12).map { PeriodRecord("p$it", "2026-%02d-05".format(it), "2026-%02d-09".format(it)) }
        val busy = (1..5).map { mood("m$it", "2026-03-0$it", "Happy") }
        val r = YearlyReport.compute(AppData(periods = periods, moods = busy), 2026)
        assertTrue(r.highlights.any { it.contains("Mar") && it.contains("most active") })
    }

    @Test fun weightHighlightUsesReadableDates() {
        val d = AppData(weights = listOf(
            com.floralis.app.data.models.WeightEntry("a", "2026-01-05", 61f),
            com.floralis.app.data.models.WeightEntry("b", "2026-12-05", 59f),
        ))
        val line = YearlyReport.compute(d, 2026).highlights.first { it.contains("weight") }
        assertTrue(line, line.contains("5 Jan 2026") && line.contains("5 Dec 2026") && !line.contains("2026-01-05"))
    }
}
