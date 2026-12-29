package com.floralis.app.domain.insights

import com.floralis.app.data.models.AppData
import com.floralis.app.domain.cycle.CycleEngine
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class YearlyReportData(
    val year: Int,
    val totalPeriods: Int,
    val avgCycle: Int?,
    val avgPeriod: Int?,
    val topMood: String?,
    val topSymptoms: List<Pair<String, Int>>,
    val moodDistribution: List<Pair<String, Int>>,
    val monthlyOverview: List<SeriesPoint>,
    val highlights: List<String>,
    val hasData: Boolean,
)

object YearlyReport {
    fun years(data: AppData, today: LocalDate = LocalDate.now()): List<Int> {
        val all = (data.periods.map { it.start } + data.moods.map { it.date } + data.symptoms.map { it.date } + data.weights.map { it.date })
            .mapNotNull { runCatching { LocalDate.parse(it).year }.getOrNull() }
        return (all + today.year).distinct().sortedDescending()
    }

    fun compute(data: AppData, year: Int): YearlyReportData {
        fun inYear(s: String) = runCatching { LocalDate.parse(s).year == year }.getOrDefault(false)
        val periods = data.periods.filter { inYear(it.start) }
        val engine = CycleEngine(data.periods, data.profile.avgCycleLength, data.profile.avgPeriodLength)
        val starts = engine.periods.map { LocalDate.parse(it.start) }
        val cycles = starts.zipWithNext().filter { (a, b) ->
            b.year == year && ChronoUnit.DAYS.between(a, b).toInt() in CycleEngine.MIN_VALID_CYCLE..CycleEngine.MAX_VALID_CYCLE
        }.map { (a, b) -> ChronoUnit.DAYS.between(a, b).toInt() }
        val durations = periods.mapNotNull { p -> p.end?.let { (ChronoUnit.DAYS.between(LocalDate.parse(p.start), LocalDate.parse(it)) + 1).toInt() } }
        val moods = data.moods.filter { inYear(it.date) }
        val symptoms = data.symptoms.filter { inYear(it.date) }
        val weights = data.weights.filter { inYear(it.date) }.sortedBy { it.date }
        val moodDist = moods.groupingBy { "${it.emoji} ${it.name}" }.eachCount().toList().sortedByDescending { it.second }
        val symDist = symptoms.groupingBy { it.name }.eachCount().toList().sortedByDescending { it.second }

        val monthly = (1..12).map { m ->
            val n = data.moods.count { inYear(it.date) && LocalDate.parse(it.date).monthValue == m } +
                data.symptoms.count { inYear(it.date) && LocalDate.parse(it.date).monthValue == m } +
                weights.count { LocalDate.parse(it.date).monthValue == m } +
                periods.count { LocalDate.parse(it.start).monthValue == m }
            SeriesPoint(java.time.Month.of(m).name.take(3).lowercase().replaceFirstChar(Char::uppercase), n.toFloat())
        }
        val highlights = buildList {
            if (periods.isNotEmpty()) add("You logged ${periods.size} period${if (periods.size == 1) "" else "s"}.")
            if (cycles.size >= 2) add("Your cycles ranged from ${cycles.min()} to ${cycles.max()} days.")
            if (moods.isNotEmpty()) add("You checked in on ${moods.map { it.date }.distinct().size} different days.")
            if (weights.size >= 2) {
                val d = weights.last().kg - weights.first().kg
                val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")
                add("Your logged weight changed by ${"%+.1f".format(d)} kg between ${LocalDate.parse(weights.first().date).format(fmt)} and ${LocalDate.parse(weights.last().date).format(fmt)}.")
            }
            // Only name a "most active" month when it genuinely stands out (not on a tie).
            monthly.sortedByDescending { it.value }.let { s -> s.firstOrNull()?.takeIf { it.value > 0 && it.value > (s.getOrNull(1)?.value ?: 0f) } }
                ?.let { add("${it.label} was your most active tracking month.") }
        }
        return YearlyReportData(
            year, periods.size, cycles.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() },
            durations.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() },
            // A tie is not a winner: only report a most-common mood when one clearly leads.
            moodDist.firstOrNull()?.takeIf { moodDist.size < 2 || it.second > moodDist[1].second }?.first, symDist.take(5), moodDist.take(8), monthly, highlights,
            hasData = periods.isNotEmpty() || moods.isNotEmpty() || symptoms.isNotEmpty() || weights.isNotEmpty(),
        )
    }
}
