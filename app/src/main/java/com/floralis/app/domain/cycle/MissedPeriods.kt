package com.floralis.app.domain.cycle

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Tracks stretches with no period, using published thresholds rather than invented ones:
 *  - FIGO (2018 normal-menstruation framework): a cycle of 24 to 38 days is normal; longer than 38 days is "infrequent".
 *    Cycles count as regular when the shortest and longest differ by 7 days or less (ages 26 to 41).
 *  - NICHD and the Merck Manual: secondary amenorrhea is no period for 3 months in someone not pregnant who previously had
 *    regular cycles, or 6 months or more if cycles were previously irregular (FIGO uses more than 180 days).
 * There is no standard definition of a "late" period, so a lateness below 38 days is only reported as days past the estimate.
 * Nothing here diagnoses anything: past the advice thresholds the app only suggests speaking to a healthcare professional.
 */
object MissedPeriods {
    /** FIGO: cycles longer than this are infrequent. */
    const val FIGO_MAX_NORMAL_CYCLE = 38
    /** FIGO: regular means shortest and longest cycle within this many days. */
    const val FIGO_REGULAR_SPREAD = 7
    /** About 3 months: NICHD / Merck, for previously regular cycles or when regularity is unknown. */
    const val ADVICE_DAYS_REGULAR = 90
    /** About 6 months: Merck for previously irregular cycles, FIGO more than 180 days. */
    const val ADVICE_DAYS_IRREGULAR = 180

    enum class Level {
        /** Within the normal range or a period is in progress. */
        ON_TRACK,
        /** Past the estimate but not beyond 38 days since the last start. */
        LATE,
        /** More than 38 days since the last start: outside the normal cycle range. */
        LONGER_THAN_USUAL,
        /** Reached the 3 (or 6) month threshold: suggest seeing a healthcare professional. */
        SEE_PROFESSIONAL,
    }

    /** [expectedMissed] is how many of your usual cycle lengths have passed with no period; 0 until beyond 38 days. */
    data class Status(val level: Level, val lastStart: LocalDate, val daysSince: Int, val expectedMissed: Int, val adviceAfterDays: Int)

    /** A stretch between two period starts (or since the last start, when [end] is null) longer than 38 days. */
    data class Gap(val start: LocalDate, val end: LocalDate?, val days: Int, val skipped: Int)

    fun adviceThreshold(cycleLengths: List<Int>): Int =
        if (cycleLengths.size >= 3 && cycleLengths.max() - cycleLengths.min() > FIGO_REGULAR_SPREAD) ADVICE_DAYS_IRREGULAR else ADVICE_DAYS_REGULAR

    /**
     * @param starts logged period starts up to today, in date order (see [CycleHistoryValidator]).
     * @param avgCycle the user's usual cycle length, [cycleLengths] their recent valid cycles.
     * @param onPeriodToday a period is currently logged for today.
     */
    fun status(starts: List<LocalDate>, avgCycle: Int, cycleLengths: List<Int>, today: LocalDate, onPeriodToday: Boolean): Status? {
        val last = starts.lastOrNull { !it.isAfter(today) } ?: return null
        val since = ChronoUnit.DAYS.between(last, today).toInt()
        val advice = adviceThreshold(cycleLengths)
        val level = when {
            onPeriodToday -> Level.ON_TRACK
            since >= advice -> Level.SEE_PROFESSIONAL
            since > FIGO_MAX_NORMAL_CYCLE -> Level.LONGER_THAN_USUAL
            since > avgCycle -> Level.LATE
            else -> Level.ON_TRACK
        }
        val missed = if (!onPeriodToday && since > FIGO_MAX_NORMAL_CYCLE && avgCycle > 0) since / avgCycle else 0
        return Status(level, last, since, missed, advice)
    }

    /**
     * Past stretches longer than 38 days, newest first, plus the current one when [current] says so. For a finished gap,
     * [Gap.skipped] is how many usual cycle lengths fit before the next period arrived, not counting that arrival itself
     * (a period 60 days after the last, with a usual 28-day cycle, skipped one).
     */
    fun gaps(starts: List<LocalDate>, avgCycle: Int, current: Status?): List<Gap> {
        val past = starts.zipWithNext().mapNotNull { (a, b) ->
            val days = ChronoUnit.DAYS.between(a, b).toInt()
            if (days > FIGO_MAX_NORMAL_CYCLE && avgCycle > 0) Gap(a, b, days, maxOf(0, days / avgCycle - 1)) else null
        }
        val now = current?.takeIf { it.level >= Level.LONGER_THAN_USUAL }?.let { Gap(it.lastStart, null, it.daysSince, it.expectedMissed) }
        return (listOfNotNull(now) + past.reversed())
    }
}
