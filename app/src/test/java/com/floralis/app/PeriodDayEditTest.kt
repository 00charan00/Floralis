package com.floralis.app

import com.floralis.app.data.models.DailyFlow
import com.floralis.app.data.models.PeriodRecord
import com.floralis.app.domain.cycle.PeriodDays
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PeriodDayEditTest {
    private fun d(s: String) = LocalDate.parse(s)
    private val today = d("2027-01-20")
    private var n = 0
    private fun id() = "new${++n}"
    private fun p(id: String, start: String, end: String?) = PeriodRecord(id, start, end)
    private fun set(ps: List<PeriodRecord>, date: String, flow: DailyFlow?) = PeriodDays.setDay(ps, d(date), flow, today, ::id)
    private fun spans(e: PeriodDays.DayEdit) = e.periods.map { it.start to it.end }

    @Test fun dayAfterTheEndExtendsAPeriodThatRanLonger() {
        val e = set(listOf(p("a", "2027-01-01", "2027-01-05")), "2027-01-06", DailyFlow.LIGHT)
        assertNull(e.error)
        assertEquals(listOf("2027-01-01" to "2027-01-06"), spans(e))
        assertEquals(DailyFlow.LIGHT.name, e.periods.single().dailyFlow["2027-01-06"])
    }

    @Test fun dayBeforeTheStartMovesTheStartEarlier() {
        val e = set(listOf(p("a", "2027-01-03", "2027-01-06")), "2027-01-02", DailyFlow.SPOTTING)
        assertEquals(listOf("2027-01-02" to "2027-01-06"), spans(e))
        assertEquals(DailyFlow.SPOTTING.name, e.periods.single().flow)
    }

    @Test fun removingTheLastDayShortensThePeriod() {
        val e = set(listOf(p("a", "2027-01-01", "2027-01-05").copy(dailyFlow = mapOf("2027-01-05" to "LIGHT", "2027-01-04" to "MEDIUM"))), "2027-01-05", null)
        assertEquals(listOf("2027-01-01" to "2027-01-04"), spans(e))
        assertEquals(setOf("2027-01-04"), e.periods.single().dailyFlow.keys)
    }

    @Test fun removingTheFirstDayMovesTheStartLater() {
        val e = set(listOf(p("a", "2027-01-01", "2027-01-05")), "2027-01-01", null)
        assertEquals(listOf("2027-01-02" to "2027-01-05"), spans(e))
    }

    @Test fun removingAMiddleDaySplitsThePeriodKeepingFlow() {
        val a = p("a", "2027-01-01", "2027-01-05").copy(dailyFlow = mapOf("2027-01-01" to "HEAVY", "2027-01-03" to "LIGHT", "2027-01-04" to "MEDIUM"))
        val e = set(listOf(a), "2027-01-03", null)
        assertEquals(listOf("2027-01-01" to "2027-01-02", "2027-01-04" to "2027-01-05"), spans(e))
        assertEquals(setOf("2027-01-01"), e.periods[0].dailyFlow.keys)
        assertEquals(setOf("2027-01-04"), e.periods[1].dailyFlow.keys)
        assertEquals(2, e.periods.map { it.id }.toSet().size)
    }

    @Test fun removingTheOnlyDayDeletesThePeriod() {
        assertTrue(set(listOf(p("a", "2027-01-01", "2027-01-01")), "2027-01-01", null).periods.isEmpty())
    }

    @Test fun markingTheGapDayJoinsTwoPeriods() {
        val e = set(listOf(p("a", "2027-01-01", "2027-01-03"), p("b", "2027-01-05", "2027-01-07")), "2027-01-04", DailyFlow.MEDIUM)
        assertEquals(listOf("2027-01-01" to "2027-01-07"), spans(e))
    }

    @Test fun isolatedDayStartsANewOneDayPeriod() {
        val e = set(listOf(p("a", "2027-01-01", "2027-01-05")), "2027-01-15", DailyFlow.HEAVY)
        assertEquals(listOf("2027-01-01" to "2027-01-05", "2027-01-15" to "2027-01-15"), spans(e))
        assertEquals(DailyFlow.HEAVY.name, e.periods[1].flow)
    }

    @Test fun editingFlowOnAPeriodDayKeepsThePeriodLength() {
        val e = set(listOf(p("a", "2027-01-01", "2027-01-05")), "2027-01-03", DailyFlow.HEAVY)
        assertEquals(listOf("2027-01-01" to "2027-01-05"), spans(e))
        assertEquals("HEAVY", e.periods.single().dailyFlow["2027-01-03"])
    }

    @Test fun futureDaysAndNonPeriodNoneAreRejected() {
        assertNotNull(set(emptyList(), "2027-01-21", DailyFlow.LIGHT).error)
        assertNotNull(set(emptyList(), "2027-01-10", DailyFlow.NONE).error)
        assertNull(set(emptyList(), "2027-01-10", null).error)
    }

    @Test fun anOpenPeriodCanBeShortenedFromTheMiddle() {
        val e = set(listOf(p("a", "2027-01-17", null)), "2027-01-19", null)   // open period running 17..20
        assertEquals(listOf("2027-01-17" to "2027-01-18", "2027-01-20" to null), spans(e))
    }
}
