package com.floralis.app.domain.insights

import com.floralis.app.data.models.AppData
import com.floralis.app.data.models.Phase
import com.floralis.app.domain.Dates
import com.floralis.app.domain.cycle.CycleEngine
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class Range(val label: String) {
    ONE_MONTH("1 month"), THREE_MONTHS("3 months"), SIX_MONTHS("6 months"), ONE_YEAR("1 year"), ALL("All time");

    fun start(today: LocalDate): LocalDate? = when (this) {
        ONE_MONTH -> today.minusMonths(1); THREE_MONTHS -> today.minusMonths(3)
        SIX_MONTHS -> today.minusMonths(6); ONE_YEAR -> today.minusYears(1); ALL -> null
    }
}

data class SeriesPoint(val label: String, val value: Float)

data class InsightsResult(
    val cycleLengths: List<SeriesPoint>,
    val periodDurations: List<SeriesPoint>,
    val avgCycle: Int?, val avgPeriod: Int?, val shortest: Int?, val longest: Int?,
    val moodFrequency: List<Pair<String, Int>>,
    val symptomFrequency: List<Pair<String, Int>>,
    val flowPattern: List<Pair<String, Int>>,
    /** phase -> mood name -> count */
    val moodByPhase: Map<Phase, List<Pair<String, Int>>>,
    val monthlyActivity: List<SeriesPoint>,
    val summaries: List<String>,
    val enoughForCycleInsights: Boolean,
)

object InsightsCalculator {
    const val MIN_CYCLES_FOR_INSIGHTS = 3
    const val MIN_MOODS_FOR_PHASE_INSIGHTS = 10

    fun compute(data: AppData, range: Range, today: LocalDate = LocalDate.now()): InsightsResult {
        val from = range.start(today)
        fun inRange(date: String): Boolean {
            val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return false
            return (from == null || !d.isBefore(from)) && !d.isAfter(today)
        }
        val engine = CycleEngine(data.periods, data.profile.avgCycleLength, data.profile.avgPeriodLength)
        val starts = engine.periods.map { LocalDate.parse(it.start) }

        // Cycle length for the cycle *ending* at each start; only valid lengths, filtered by range of the later start.
        val cycles = starts.zipWithNext().filter { (a, b) ->
            ChronoUnit.DAYS.between(a, b).toInt() in CycleEngine.MIN_VALID_CYCLE..CycleEngine.MAX_VALID_CYCLE && inRange(b.toString())
        }.map { (a, b) -> b to ChronoUnit.DAYS.between(a, b).toInt() }
        val cycleSeries = cycles.map { SeriesPoint("${it.first.monthValue}/${it.first.dayOfMonth}", it.second.toFloat()) }

        val durations = engine.periods.filter { inRange(it.start) && it.end != null }.map {
            SeriesPoint(it.start.substring(5), (ChronoUnit.DAYS.between(LocalDate.parse(it.start), LocalDate.parse(it.end!!)) + 1).toFloat())
        }

        val moods = data.moods.filter { inRange(it.date) }
        val symptoms = data.symptoms.filter { inRange(it.date) }
        val moodFreq = moods.groupingBy { "${it.emoji} ${it.name}" }.eachCount().toList().sortedByDescending { it.second }
        val symFreq = symptoms.groupingBy { it.name }.eachCount().toList().sortedByDescending { it.second }
        val flow = engine.periods.filter { inRange(it.start) }.groupingBy { it.flow.lowercase().replaceFirstChar(Char::uppercase) }.eachCount().toList()

        val moodByPhase = if (engine.periods.isEmpty()) emptyMap() else
            moods.mapNotNull { m -> engine.phaseOn(LocalDate.parse(m.date))?.let { it.phase to "${m.emoji} ${m.name}" } }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, v) -> v.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }.take(5) }

        // Monthly tracking activity: number of logged records (moods + symptoms + weights + periods) per month.
        val activity = linkedMapOf<YearMonth, Int>()
        fun bump(date: String) { if (inRange(date)) YearMonth.from(LocalDate.parse(date)).let { activity[it] = (activity[it] ?: 0) + 1 } }
        data.moods.forEach { bump(it.date) }; data.symptoms.forEach { bump(it.date) }
        data.weights.forEach { bump(it.date) }; data.periods.forEach { bump(it.start) }
        val activitySeries = activity.toSortedMap().map { SeriesPoint("${it.key.monthValue}/${it.key.year % 100}", it.value.toFloat()) }

        val lens = cycles.map { it.second }
        val enough = lens.size >= MIN_CYCLES_FOR_INSIGHTS
        val summaries = buildList {
            if (lens.isEmpty()) add("Log at least $MIN_CYCLES_FOR_INSIGHTS periods in this range to see cycle insights.")
            else if (!enough) add("You have ${lens.size} completed cycle${if (lens.size == 1) "" else "s"} in this range. Insights become more meaningful after $MIN_CYCLES_FOR_INSIGHTS or more.")
            else {
                val avg = lens.average()
                val spread = lens.max() - lens.min()
                add("Your average cycle in this range is ${"%.0f".format(avg)} days, ranging from ${lens.min()} to ${lens.max()}.")
                add(if (spread <= 4) "Your cycle lengths have been fairly consistent (within ${Dates.days(spread)})." else "Your cycle lengths vary by ${Dates.days(spread)}, so predictions are less certain.")
            }
            if (moods.size >= 5) moodFreq.firstOrNull()?.let { add("Your most logged mood is ${it.first} (${it.second} times).") }
            if (symptoms.size >= 5) symFreq.firstOrNull()?.let { add("Your most logged symptom is ${it.first.lowercase()} (${it.second} times).") }
            if (moods.size >= MIN_MOODS_FOR_PHASE_INSIGHTS && enough) {
                moodByPhase.entries.filter { it.value.sumOf { p -> p.second } >= 3 }.forEach { (phase, list) ->
                    add("During the ${phase.label.lowercase()} phase you most often logged ${list.first().first}.")
                }
            }
        }
        return InsightsResult(
            cycleSeries, durations,
            lens.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() },
            durations.takeIf { it.isNotEmpty() }?.map { it.value }?.average()?.let { Math.round(it).toInt() },
            lens.minOrNull(), lens.maxOrNull(), moodFreq, symFreq, flow, moodByPhase, activitySeries, summaries, enough,
        )
    }
}
