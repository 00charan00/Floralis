package com.floralis.app.domain.cycle

import com.floralis.app.data.models.PeriodRecord
import com.floralis.app.data.models.Phase
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

enum class Confidence(val label: String) {
    NONE("No history yet"), LOW("Low confidence"), MEDIUM("Moderate confidence"), HIGH("Good confidence")
}

/** Whether safe-day estimates can honestly be shown, and if not, why. */
enum class SafeDayStatus(val explanation: String) {
    AVAILABLE(""),
    NEED_MORE_CYCLES("Safe-day estimates need at least 3 completed cycles in your log. Keep logging your periods and they'll appear."),
    IRREGULAR("Your recent cycle lengths vary by more than a week, so a calendar estimate wouldn't be reliable for you."),
    PERIOD_LATE("Your period is later than predicted, so estimates are paused until you log it."),
}

/** Estimated chance of pregnancy on a given day if there is unprotected sex. */
enum class DayChance { PERIOD, LOWER, HIGHER }

data class CycleStats(
    val cycleLengths: List<Int>,          // between consecutive period starts (valid only)
    val periodLengths: List<Int>,         // days, inclusive
    val avgCycle: Int,
    val avgPeriod: Int,
    val shortestCycle: Int?,
    val longestCycle: Int?,
    val confidence: Confidence,
    val usingDefaults: Boolean,
)

data class PredictedPeriod(val start: LocalDate, val end: LocalDate)

data class PhaseInfo(
    val phase: Phase,
    val cycleDay: Int,
    val cycleLength: Int,
    val daysUntilNextPhase: Int,
    val nextPhase: Phase,
    /** true when the phase is derived from predictions rather than a logged period covering it. */
    val estimated: Boolean,
)

/**
 * Pure, side-effect free cycle maths. Everything produced here is an *estimate*; callers must label it so
 * and must never turn predictions into period records automatically.
 */
class CycleEngine(
    periods: List<PeriodRecord>,
    private val defaultCycle: Int = 28,
    private val defaultPeriod: Int = 5,
) {
    companion object {
        const val MIN_VALID_CYCLE = 15
        const val MAX_VALID_CYCLE = 60
        const val LUTEAL_DAYS = 14
        const val RECENT_WINDOW = 6
        const val MIN_CYCLES_FOR_SAFE_DAYS = 3
        const val MAX_SPREAD_FOR_SAFE_DAYS = 7
        const val LATE_GRACE_DAYS = 2
    }

    /** Sorted, de-duplicated by start date. */
    val periods: List<PeriodRecord> = periods
        .filter { runCatching { LocalDate.parse(it.start) }.isSuccess }
        .sortedBy { it.start }
        .distinctBy { it.start }

    private fun PeriodRecord.startDate() = LocalDate.parse(start)
    private fun PeriodRecord.endDate() = end?.let { LocalDate.parse(it) }

    val stats: CycleStats by lazy { computeStats() }

    private fun computeStats(): CycleStats {
        val starts = periods.map { it.startDate() }
        val lengths = starts.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }
            .filter { it in MIN_VALID_CYCLE..MAX_VALID_CYCLE }
        val pLengths = periods.mapNotNull { p ->
            p.endDate()?.let { ChronoUnit.DAYS.between(p.startDate(), it).toInt() + 1 }
        }.filter { it in 1..14 }
        val recent = lengths.takeLast(RECENT_WINDOW)
        val avgCycle = if (recent.isEmpty()) defaultCycle else recent.average().roundToInt()
        val avgPeriod = if (pLengths.isEmpty()) defaultPeriod else pLengths.takeLast(RECENT_WINDOW).average().roundToInt()
        val spread = if (lengths.size >= 2) (lengths.max() - lengths.min()) else 0
        val confidence = when {
            lengths.isEmpty() -> if (periods.isEmpty()) Confidence.NONE else Confidence.LOW
            lengths.size < 3 -> Confidence.LOW
            lengths.size < 5 || spread > 7 -> Confidence.MEDIUM
            else -> Confidence.HIGH
        }
        return CycleStats(
            lengths, pLengths, avgCycle, avgPeriod, lengths.minOrNull(), lengths.maxOrNull(),
            confidence, usingDefaults = lengths.isEmpty(),
        )
    }

    val lastStart: LocalDate? get() = periods.lastOrNull()?.startDate()

    /** The period (if any) covering [date]. An open period (no end) is assumed to last the average length. */
    fun periodOn(date: LocalDate): PeriodRecord? = periods.firstOrNull { p ->
        val s = p.startDate()
        val e = p.endDate() ?: s.plusDays((stats.avgPeriod - 1).toLong())
        !date.isBefore(s) && !date.isAfter(e)
    }

    fun isOngoing(today: LocalDate): Boolean {
        val p = periods.lastOrNull() ?: return false
        return p.end == null && !today.isBefore(p.startDate()) && ChronoUnit.DAYS.between(p.startDate(), today) < 14
    }

    /** Predicted upcoming periods strictly after the last logged start. */
    fun predictedPeriods(count: Int = 6): List<PredictedPeriod> {
        val last = lastStart ?: return emptyList()
        val len = stats.avgCycle.toLong()
        val dur = (stats.avgPeriod - 1).toLong()
        return (1..count).map { i ->
            val s = last.plusDays(len * i)
            PredictedPeriod(s, s.plusDays(dur))
        }
    }

    /** Next predicted start on/after [today]; rolls forward if the user hasn't logged an overdue period. */
    fun nextPrediction(today: LocalDate): PredictedPeriod? {
        val last = lastStart ?: return null
        val len = stats.avgCycle.toLong()
        var s = last.plusDays(len)
        // If the prediction is long past with no log, keep it visible as overdue rather than inventing new cycles.
        if (s.isBefore(today) && ChronoUnit.DAYS.between(s, today) > 0) {
            return PredictedPeriod(s, s.plusDays((stats.avgPeriod - 1).toLong()))
        }
        return PredictedPeriod(s, s.plusDays((stats.avgPeriod - 1).toLong()))
    }

    fun daysUntilNextPeriod(today: LocalDate): Int? =
        nextPrediction(today)?.let { ChronoUnit.DAYS.between(today, it.start).toInt() }

    /** Estimated ovulation for the cycle that begins on [cycleStart] (start of next period minus luteal phase). */
    fun ovulationFor(cycleStart: LocalDate): LocalDate =
        cycleStart.plusDays((stats.avgCycle - LUTEAL_DAYS).toLong())

    fun fertileWindowFor(cycleStart: LocalDate): ClosedRange<LocalDate> {
        val ov = ovulationFor(cycleStart)
        return ov.minusDays(5)..ov.plusDays(1)
    }

    /** Cycle start dates (actual + predicted) used to place ovulation markers on the calendar. */
    private fun cycleStarts(): List<LocalDate> =
        periods.map { it.startDate() } + predictedPeriods(12).map { it.start }

    fun isEstimatedOvulation(date: LocalDate): Boolean {
        if (periods.isEmpty()) return false
        return cycleStarts().any { ovulationFor(it) == date }
    }

    fun isFertile(date: LocalDate): Boolean {
        if (periods.isEmpty()) return false
        return cycleStarts().any { date in fertileWindowFor(it) }
    }

    fun isPredictedPeriodDay(date: LocalDate): Boolean =
        predictedPeriods(12).any { !date.isBefore(it.start) && !date.isAfter(it.end) } && periodOn(date) == null

    // ---- Safe days (calendar / fertility-awareness estimate) ----
    // Deliberately conservative: the fertile window is widened on both sides, and nothing is shown unless the history
    // is regular enough for a calendar method to mean anything. This is NOT contraception.

    private val recentLengths: List<Int> get() = stats.cycleLengths.takeLast(RECENT_WINDOW)
    private val spread: Int get() = recentLengths.let { if (it.size >= 2) it.max() - it.min() else 0 }

    /** Extra days added before and after the fertile window to allow for ovulation timing varying between cycles. */
    val safeMarginDays: Int get() = if (spread <= 4) 2 else 3

    fun safeDayStatus(today: LocalDate): SafeDayStatus {
        val last = lastStart ?: return SafeDayStatus.NEED_MORE_CYCLES
        return when {
            recentLengths.size < MIN_CYCLES_FOR_SAFE_DAYS -> SafeDayStatus.NEED_MORE_CYCLES
            spread > MAX_SPREAD_FOR_SAFE_DAYS -> SafeDayStatus.IRREGULAR
            periodOn(today) == null && today.isAfter(last.plusDays((stats.avgCycle + LATE_GRACE_DAYS).toLong())) -> SafeDayStatus.PERIOD_LATE
            else -> SafeDayStatus.AVAILABLE
        }
    }

    /**
     * Pregnancy-chance estimate for [date] (today or later in the current cycle onwards). Only meaningful when
     * [safeDayStatus] is AVAILABLE; null before the last logged period or with no history.
     */
    fun chanceOn(date: LocalDate): DayChance? {
        val last = lastStart ?: return null
        if (date.isBefore(last)) return null
        if (periodOn(date) != null || isPredictedPeriodDay(date)) return DayChance.PERIOD
        val m = safeMarginDays.toLong()
        val higher = cycleStarts().any { s ->
            val w = fertileWindowFor(s)
            !date.isBefore(w.start.minusDays(m)) && !date.isAfter(w.endInclusive.plusDays(m))
        }
        return if (higher) DayChance.HIGHER else DayChance.LOWER
    }

    /** Phase for any date (past or future). Returns null when there is no history at all. */
    fun phaseOn(date: LocalDate): PhaseInfo? {
        val starts = periods.map { it.startDate() }
        if (starts.isEmpty()) return null
        val len = stats.avgCycle
        // Anchor on the latest actual start <= date; otherwise project forward/backward by whole cycles.
        val anchor = starts.lastOrNull { !it.isAfter(date) }
            ?: starts.first().minusDays(len.toLong() * (ChronoUnit.DAYS.between(date, starts.first()) / len + 1))
        var offset = ChronoUnit.DAYS.between(anchor, date).toInt()
        val actualCycleLen = starts.firstOrNull { it.isAfter(anchor) }
            ?.let { ChronoUnit.DAYS.between(anchor, it).toInt() }
        val estimated = actualCycleLen == null || actualCycleLen !in MIN_VALID_CYCLE..MAX_VALID_CYCLE || offset >= len
        val cycleLen = if (actualCycleLen != null && actualCycleLen in MIN_VALID_CYCLE..MAX_VALID_CYCLE) actualCycleLen else len
        if (actualCycleLen == null) offset %= len
        val day = offset + 1
        val periodLen = stats.avgPeriod
        val ovDay = cycleLen - LUTEAL_DAYS + 1 // cycle day of ovulation
        val ovStart = ovDay - 1
        val ovEnd = ovDay + 1
        val phase = when {
            day <= periodLen -> Phase.MENSTRUAL
            day < ovStart -> Phase.FOLLICULAR
            day <= ovEnd -> Phase.OVULATION
            else -> Phase.LUTEAL
        }
        val (boundary, next) = when (phase) {
            Phase.MENSTRUAL -> (periodLen + 1) to Phase.FOLLICULAR
            Phase.FOLLICULAR -> ovStart to Phase.OVULATION
            Phase.OVULATION -> (ovEnd + 1) to Phase.LUTEAL
            Phase.LUTEAL -> (cycleLen + 1) to Phase.MENSTRUAL
        }
        val loggedMenstrual = phase == Phase.MENSTRUAL && periodOn(date) != null
        return PhaseInfo(phase, day, cycleLen, (boundary - day).coerceAtLeast(0), next, estimated && !loggedMenstrual)
    }
}
