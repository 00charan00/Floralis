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

    /** Result of [setDay]: the new full list of periods, or an [error] message and no change. */
    class DayEdit(val periods: List<PeriodRecord> = emptyList(), val error: String? = null)

    /** Last day of the period that has actually happened (an open period runs up to [today], at most [OPEN_PERIOD_MAX_DAYS]). */
    private fun lastDay(p: PeriodRecord, today: LocalDate): LocalDate? {
        val b = bounds(p) ?: return null
        return if (p.end == null) minOf(b.endInclusive, today) else b.endInclusive
    }

    /**
     * Marks one day as a period day with [flow], or with a null [flow] makes it not a period day. This is how a period gets
     * longer or shorter than predicted without dealing in start and end dates:
     *  - a day next to a logged period extends it (and joins two periods if it closes the gap between them);
     *  - a day away from every period starts a new one-day period;
     *  - removing the first or last day shortens the period, removing a middle day splits it in two, removing the only day deletes it.
     * Days that haven't arrived yet can't be recorded. Flow already recorded on the remaining days is kept.
     */
    fun setDay(periods: List<PeriodRecord>, date: LocalDate, flow: DailyFlow?, today: LocalDate, newId: () -> String): DayEdit {
        if (date.isAfter(today)) return DayEdit(error = "Days that haven't arrived yet can't be recorded.")
        val containing = periods.firstOrNull { bounds(it)?.contains(date) == true }
        if (containing != null) {
            val others = periods.filterNot { it.id == containing.id }
            if (flow != null) {
                val updated = withFlow(containing, date, flow, today) ?: return DayEdit(error = "That day can't be changed yet.")
                return DayEdit(others + updated)
            }
            val last = lastDay(containing, today) ?: return DayEdit(error = "That period has unreadable dates.")
            val day = date.toString()
            return DayEdit(
                when {
                    date == containing.start.let(LocalDate::parse) && date == last -> others
                    day == containing.start -> others + pruned(containing.copy(start = date.plusDays(1).toString()))
                    date == last -> others + pruned(containing.copy(end = date.minusDays(1).toString()))
                    else -> {
                        val first = pruned(containing.copy(end = date.minusDays(1).toString()))
                        val secondStart = date.plusDays(1)
                        val secondFlow = flowOn(containing, secondStart)?.takeIf { it != DailyFlow.NONE }
                        val second = pruned(
                            containing.copy(
                                id = newId(), start = secondStart.toString(),
                                flow = secondFlow?.name ?: containing.flow, spotting = secondFlow == DailyFlow.SPOTTING,
                            ),
                        )
                        others + first + second
                    }
                }.sortedBy { it.start },
            )
        }
        // Not currently a period day.
        if (flow == null) return DayEdit(periods)
        if (flow == DailyFlow.NONE) return DayEdit(error = "Choose how heavy the flow was to mark this as a period day.")
        val key = date.toString()
        val prev = periods.firstOrNull { lastDay(it, today) == date.minusDays(1) }
        val next = periods.firstOrNull { it.start == date.plusDays(1).toString() }
        fun headline(p: PeriodRecord) = p.copy(flow = flow.name, spotting = flow == DailyFlow.SPOTTING)
        val result = when {
            prev != null && next != null && prev.id != next.id -> {
                val end = next.end ?: lastDay(next, today)?.toString()
                val merged = prev.copy(end = end, dailyFlow = prev.dailyFlow + next.dailyFlow + (key to flow.name))
                periods.filterNot { it.id == prev.id || it.id == next.id } + pruned(merged)
            }
            prev != null -> periods.filterNot { it.id == prev.id } + pruned(prev.copy(end = key, dailyFlow = prev.dailyFlow + (key to flow.name)))
            next != null -> periods.filterNot { it.id == next.id } + pruned(headline(next.copy(start = key, dailyFlow = next.dailyFlow + (key to flow.name))))
            else -> periods + headline(PeriodRecord(newId(), key, key, dailyFlow = mapOf(key to flow.name)))
        }
        return DayEdit(result.sortedBy { it.start })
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
