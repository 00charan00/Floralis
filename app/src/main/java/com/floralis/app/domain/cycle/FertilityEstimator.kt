package com.floralis.app.domain.cycle

import com.floralis.app.data.models.PeriodRecord
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
 * Calendar-based fertility awareness, kept separate from CycleEngine (which only does general predictions).
 *
 * Two recognised methods, never merged and never combined with the old "ovulation = next period - 14" approximation:
 *  - Standard Days Method (CDC / Georgetown IRH): cycle days 8-19 are potentially fertile, for people whose cycles are
 *    consistently 26-32 days.
 *  - Calendar Rhythm Method (WHO Family Planning: A Global Handbook for Providers): from the six most recent completed
 *    cycles, first fertile day = shortest cycle - 18, last fertile day = longest cycle - 11.
 *
 * Results describe a *window in which pregnancy is more likely*. Days outside it are NOT "safe": pregnancy is still
 * possible. Menstrual status and fertility estimate are reported independently and never override each other.
 * Only logged, validated, completed cycles are used; predicted periods are never historical data.
 */

enum class FertilityMethod(val label: String) {
    STANDARD_DAYS("Standard Days Method"), CALENDAR_RHYTHM("Calendar Rhythm Method"),
}

enum class FertilityAvailability { AVAILABLE, NEED_MORE_CYCLES, IRREGULAR, MISSING_DATA, INVALID_HISTORY, PERIOD_LATE }

enum class FertilityEstimate {
    POTENTIALLY_FERTILE,
    /** Standard Days: outside cycle days 8-19. */
    OUTSIDE_IDENTIFIED_WINDOW,
    /** Calendar Rhythm: outside the calculated window. */
    OUTSIDE_ESTIMATED_WINDOW,
    UNKNOWN,
}

enum class MenstrualStatus { PERIOD, NOT_PERIOD, UNKNOWN }

/** Independent facts about one day. A period day can also be potentially fertile; neither implies the other. */
data class DayAssessment(val menstrual: MenstrualStatus, val fertility: FertilityEstimate)

class FertilityAssessment internal constructor(
    val availability: FertilityAvailability,
    val method: FertilityMethod?,
    /** Potentially fertile cycle days (1 = first day of bleeding), when a method applies. */
    val fertileCycleDays: IntRange?,
    private val maxSupportedCycleDay: Int?,
    val cyclesConsidered: Int,
    val cyclesOutsideStandardRange: Int,
    val issues: List<HistoryIssue>,
    private val starts: List<LocalDate>,
    private val loggedRanges: List<ClosedRange<LocalDate>>,
    private val today: LocalDate,
) {
    /** Cycle day (1 = first day of bleeding) of [date] within the cycle that began at the latest confirmed start on/before it. */
    fun cycleDayOn(date: LocalDate): Int? {
        val s = starts.lastOrNull { !it.isAfter(date) } ?: return null
        return ChronoUnit.DAYS.between(s, date).toInt() + 1
    }

    fun menstrualOn(date: LocalDate): MenstrualStatus = when {
        loggedRanges.any { date in it } -> MenstrualStatus.PERIOD
        starts.isEmpty() || date.isBefore(starts.first()) || date.isAfter(today) -> MenstrualStatus.UNKNOWN
        else -> MenstrualStatus.NOT_PERIOD
    }

    fun fertilityOn(date: LocalDate): FertilityEstimate {
        if (availability != FertilityAvailability.AVAILABLE) return FertilityEstimate.UNKNOWN
        val window = fertileCycleDays ?: return FertilityEstimate.UNKNOWN
        val day = cycleDayOn(date) ?: return FertilityEstimate.UNKNOWN
        if (day > (maxSupportedCycleDay ?: return FertilityEstimate.UNKNOWN)) return FertilityEstimate.UNKNOWN
        return when {
            day in window -> FertilityEstimate.POTENTIALLY_FERTILE
            method == FertilityMethod.STANDARD_DAYS -> FertilityEstimate.OUTSIDE_IDENTIFIED_WINDOW
            else -> FertilityEstimate.OUTSIDE_ESTIMATED_WINDOW
        }
    }

    fun on(date: LocalDate) = DayAssessment(menstrualOn(date), fertilityOn(date))

    /** Short, plain-language description of the result (or of why there isn't one). */
    val explanation: String
        get() = when (availability) {
            FertilityAvailability.AVAILABLE -> when (method) {
                FertilityMethod.STANDARD_DAYS ->
                    "Using the Standard Days Method: cycle days 8 to 19 are potentially fertile. It is meant for cycles that are usually 26 to 32 days long."
                FertilityMethod.CALENDAR_RHYTHM ->
                    "Using the Calendar Rhythm Method on your last 6 cycles: cycle days ${fertileCycleDays?.first} to ${fertileCycleDays?.last} are potentially fertile."
                null -> ""
            }
            FertilityAvailability.NEED_MORE_CYCLES ->
                "Not enough history yet. Floralis needs at least ${FertilityEstimator.MIN_CYCLES_STANDARD_DAYS} completed cycles from the last 12 months (or 6 for the Calendar Rhythm Method). The cycle you're in doesn't count until your next period is logged."
            FertilityAvailability.IRREGULAR ->
                "Your recent cycles vary too much for a calendar method. $cyclesOutsideStandardRange of your last ${cyclesConsidered} cycles were shorter than 26 or longer than 32 days, which means the Standard Days Method may not work for you, and the Calendar Rhythm Method needs 6 usable cycles that leave days outside its window."
            FertilityAvailability.MISSING_DATA ->
                "A period may be missing from your log (${issues.firstOrNull { it.type == HistoryIssueType.POSSIBLE_MISSED_PERIOD }?.message ?: "a very long gap"}). Add it if you can. Until then Floralis won't estimate."
            FertilityAvailability.INVALID_HISTORY ->
                "Some logged periods don't add up: ${issues.firstOrNull()?.message ?: "please review your period history"}. Fix them in Periods & cycle history and the estimate will return."
            FertilityAvailability.PERIOD_LATE ->
                "Your period is later than your recorded cycles suggest. Ovulation may have happened later than usual, so no estimate is shown. If pregnancy is possible, a pregnancy test may be appropriate, and a healthcare professional can advise. Floralis can't tell whether a pregnancy has started."
        }
}

object FertilityEstimator {
    const val MIN_CYCLES_STANDARD_DAYS = 3   // app minimum so eligibility is evidenced, not assumed
    const val MIN_CYCLES_CALENDAR_RHYTHM = 6 // WHO: the six most recent cycles
    const val SDM_MIN_CYCLE = 26
    const val SDM_MAX_CYCLE = 32
    val SDM_FERTILE_DAYS = 8..19

    fun assess(periods: List<PeriodRecord>, today: LocalDate): FertilityAssessment {
        val history = CycleHistoryValidator.validate(periods, today)
        val cutoff = today.minusMonths(12)
        val relevant = history.issues.filter { it.date == null || !it.date.isBefore(cutoff) }
        val ranges = periods.mapNotNull { r ->
            val s = runCatching { LocalDate.parse(r.start) }.getOrNull() ?: return@mapNotNull null
            val e = r.end?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: minOf(today, s.plusDays(13))
            if (e.isBefore(s)) null else s..e
        }

        fun result(a: FertilityAvailability, method: FertilityMethod? = null, window: IntRange? = null, maxDay: Int? = null, considered: Int = 0, outside: Int = 0) =
            FertilityAssessment(a, method, window, maxDay, considered, outside, history.issues, history.starts, ranges, today)

        val recent12 = history.cycles.filter { !it.nextStart.isBefore(cutoff) }
        val outside = recent12.count { it.length !in SDM_MIN_CYCLE..SDM_MAX_CYCLE }
        return when {
            history.starts.isEmpty() -> result(FertilityAvailability.NEED_MORE_CYCLES)
            relevant.any { it.type != HistoryIssueType.POSSIBLE_MISSED_PERIOD } -> result(FertilityAvailability.INVALID_HISTORY)
            relevant.any { it.type == HistoryIssueType.POSSIBLE_MISSED_PERIOD } -> result(FertilityAvailability.MISSING_DATA)
            else -> {
                val sdmEligible = recent12.size >= MIN_CYCLES_STANDARD_DAYS && outside < 2
                val sixRecent = history.cycles.takeLast(MIN_CYCLES_CALENDAR_RHYTHM)
                val shortest = sixRecent.minOfOrNull { it.length }
                val longest = sixRecent.maxOfOrNull { it.length }
                // WHO rule: first = shortest - 18, last = longest - 11. If the window would run to the end of the shortest
                // cycle there is nothing outside it to report, so the method gives no usable answer (app rule).
                val rhythmEligible = sixRecent.size == MIN_CYCLES_CALENDAR_RHYTHM && shortest != null && longest != null && longest - 11 < shortest

                val lastStart = history.starts.last()
                val dayToday = ChronoUnit.DAYS.between(lastStart, today).toInt() + 1
                val rhythmWindow = if (rhythmEligible) maxOf(1, shortest - 18)..(longest - 11) else null
                // If both methods apply, the one that flags more days as potentially fertile is used (the more cautious
                // choice); a tie goes to Standard Days. The two formulas are never combined.
                val useRhythm = rhythmWindow != null && (!sdmEligible || rhythmWindow.count() > SDM_FERTILE_DAYS.count())
                when {
                    useRhythm -> {
                        if (dayToday > longest!!) result(FertilityAvailability.PERIOD_LATE, considered = sixRecent.size)
                        else result(FertilityAvailability.AVAILABLE, FertilityMethod.CALENDAR_RHYTHM, rhythmWindow, longest, sixRecent.size)
                    }
                    sdmEligible -> {
                        if (dayToday > SDM_MAX_CYCLE) result(FertilityAvailability.PERIOD_LATE, considered = recent12.size, outside = outside)
                        else result(FertilityAvailability.AVAILABLE, FertilityMethod.STANDARD_DAYS, SDM_FERTILE_DAYS, SDM_MAX_CYCLE, recent12.size, outside)
                    }
                    history.cycles.size >= MIN_CYCLES_STANDARD_DAYS && recent12.size >= MIN_CYCLES_STANDARD_DAYS ->
                        result(FertilityAvailability.IRREGULAR, considered = recent12.size, outside = outside)
                    else -> result(FertilityAvailability.NEED_MORE_CYCLES, considered = recent12.size, outside = outside)
                }
            }
        }
    }
}
