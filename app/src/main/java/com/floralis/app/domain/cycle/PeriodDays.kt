package com.floralis.app.domain.cycle

import com.floralis.app.data.models.DailyFlow
import com.floralis.app.data.models.PeriodRecord
import java.time.LocalDate

/**
 * Which calendar days belong to a logged period and rules for the per-day flow stored on it.
 * Daily flow only describes bleeding on a date; it never creates or moves period start dates.
 */
object PeriodDays {
    /** An open (no end date) period is treated as at most this many days long, matching [CycleEngine.isOngoing]. */
    const val OPEN_PERIOD_MAX_DAYS = 14

    /** The dates a period covers. An open period is assumed to run up to [OPEN_PERIOD_MAX_DAYS]. Null for unreadable dates. */
    fun bounds(p: PeriodRecord): ClosedRange<LocalDate>? {
        val s = runCatching { LocalDate.parse(p.start) }.getOrNull() ?: return null
        val e = p.end?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: s.plusDays(OPEN_PERIOD_MAX_DAYS - 1L)
        return if (e.isBefore(s)) null else s..e
    }

    /** Dates whose flow can be recorded: the period's days, and for an open period only up to [today]. */
    fun editable(p: PeriodRecord, today: LocalDate): ClosedRange<LocalDate>? {
        val b = bounds(p) ?: return null
        val limit = if (p.end == null) minOf(b.endInclusive, today) else b.endInclusive
        return if (limit.isBefore(b.start)) null else b.start..limit
    }

    fun flowOn(p: PeriodRecord, date: LocalDate): DailyFlow? =
        p.dailyFlow[date.toString()]?.let { name -> DailyFlow.entries.firstOrNull { it.name == name } }

    /**
     * Drops flow entries for dates that no longer belong to the period (or whose value isn't a known flow). Entries for
     * dates that remain are kept exactly as they are; nothing is ever moved to another date, and no orphans are left.
     */
    fun pruned(p: PeriodRecord): PeriodRecord {
        if (p.dailyFlow.isEmpty()) return p
        val b = bounds(p)
        val valid = DailyFlow.entries.map { it.name }.toSet()
        val kept = p.dailyFlow.filter { (k, v) ->
            v in valid && b != null && runCatching { LocalDate.parse(k) }.getOrNull()?.let { it in b } == true
        }
        return if (kept.size == p.dailyFlow.size) p else p.copy(dailyFlow = kept)
    }

    /** Sets (or, with a null [flow], clears) the flow for [date]. Returns null if [date] isn't an editable day of the period. */
    fun withFlow(p: PeriodRecord, date: LocalDate, flow: DailyFlow?, today: LocalDate): PeriodRecord? {
        if (editable(p, today)?.contains(date) != true) return null
        val map = p.dailyFlow.toMutableMap()
        if (flow == null) map.remove(date.toString()) else map[date.toString()] = flow.name
        var out = p.copy(dailyFlow = map)
        // The period's headline flow follows its first day, so existing summaries and exports stay consistent.
        if (date.toString() == p.start && flow != null && flow != DailyFlow.NONE) {
            out = out.copy(flow = flow.name, spotting = flow == DailyFlow.SPOTTING)
        }
        return out
    }
}
