package com.floralis.app.data.export

import com.floralis.app.data.models.*
import com.floralis.app.domain.cycle.CycleEngine
import kotlinx.serialization.Serializable
import java.time.LocalDate

enum class ReportType(val label: String) {
    MONTHLY("Monthly cycle summary"), MOOD("Mood statistics"), HISTORY("Cycle history"),
    YEARLY("Yearly overview"), CUSTOM("Custom report"),
}

enum class ExportFormat(val label: String, val ext: String, val mime: String) {
    PDF("PDF", "pdf", "application/pdf"), PNG("PNG image", "png", "image/png"),
    JSON("JSON", "json", "application/json"), CSV("CSV", "csv", "text/csv"),
}

/** What the user chose to include. Defaults are privacy-preserving: nothing sensitive is on. */
data class ExportOptions(
    val type: ReportType = ReportType.CUSTOM,
    val from: LocalDate = LocalDate.now().minusMonths(3),
    val to: LocalDate = LocalDate.now(),
    val periodDates: Boolean = true,
    val predictedDates: Boolean = false,
    val cycleLength: Boolean = true,
    val cyclePhase: Boolean = false,
    val moods: Boolean = false,
    val symptoms: Boolean = false,
    val flow: Boolean = true,
    val notes: Boolean = false,
    val statistics: Boolean = true,
    val includeName: Boolean = false,
    val includeDob: Boolean = false,
    val formats: Set<ExportFormat> = setOf(ExportFormat.PDF),
)

@Serializable
data class ExportPeriod(
    val start: String, val end: String? = null, val cycleLength: Int? = null,
    val flow: String? = null, val spotting: Boolean? = null, val notes: String? = null,
)
@Serializable
data class ExportPrediction(val start: String, val end: String, val estimated: Boolean = true)
@Serializable
data class ExportMood(val date: String, val emoji: String, val name: String, val intensity: Int, val notes: String? = null, val phase: String? = null)
@Serializable
data class ExportSymptom(val date: String, val name: String, val severity: String, val notes: String? = null, val phase: String? = null)
@Serializable
data class ExportStats(
    val averageCycleLength: Int? = null, val averagePeriodLength: Int? = null,
    val shortestCycle: Int? = null, val longestCycle: Int? = null, val cyclesRecorded: Int? = null,
    val confidence: String? = null,
    val moodCounts: Map<String, Int>? = null, val symptomCounts: Map<String, Int>? = null,
)

/** The privacy-filtered content that every output format is generated from. */
@Serializable
data class ExportData(
    val format: String = "floralis-export", val formatVersion: Int = 1,
    val report: String, val from: String, val to: String, val generatedOn: String,
    val name: String? = null, val dateOfBirth: String? = null,
    val periods: List<ExportPeriod>? = null,
    val predictions: List<ExportPrediction>? = null,
    val moods: List<ExportMood>? = null,
    val symptoms: List<ExportSymptom>? = null,
    val stats: ExportStats? = null,
    val note: String = "Dates marked as predictions are estimates, not medical advice or contraception guidance.",
) {
    fun recordCount() = (periods?.size ?: 0) + (predictions?.size ?: 0) + (moods?.size ?: 0) + (symptoms?.size ?: 0)
    fun isEmpty() = recordCount() == 0 && stats == null
}

object ExportFilter {
    /** Applies the selection and privacy rules. Anything not explicitly included is absent from the result. */
    fun build(data: AppData, o: ExportOptions, today: LocalDate = LocalDate.now()): ExportData {
        val engine = CycleEngine(data.periods, data.profile.avgCycleLength, data.profile.avgPeriodLength)
        fun inRange(s: String) = runCatching { LocalDate.parse(s) }.getOrNull()?.let { !it.isBefore(o.from) && !it.isAfter(o.to) } == true
        fun phase(date: String) = if (o.cyclePhase) engine.phaseOn(LocalDate.parse(date))?.let { it.phase.label + if (it.estimated) " (est.)" else "" } else null

        val starts = engine.periods.map { it.start }
        val periods = if (o.periodDates) engine.periods.filter {
            inRange(it.start) || (it.end?.let(::inRange) == true)
        }.map { p ->
            val idx = starts.indexOf(p.start)
            val len = if (o.cycleLength && idx >= 0 && idx + 1 < starts.size) java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(p.start), LocalDate.parse(starts[idx + 1])).toInt() else null
            ExportPeriod(p.start, p.end, len, if (o.flow) p.flow else null, if (o.flow) p.spotting else null, if (o.notes) p.notes.ifBlank { null } else null)
        } else null

        val predictions = if (o.predictedDates) engine.predictedPeriods(6)
            .filter { !it.start.isAfter(o.to.plusMonths(6)) && !it.end.isBefore(o.from) }
            .map { ExportPrediction(it.start.toString(), it.end.toString()) } else null

        val moods = if (o.moods) data.moods.filter { inRange(it.date) }.sortedBy { it.date + it.time }
            .map { ExportMood(it.date, it.emoji, it.name, it.intensity, if (o.notes) it.notes.ifBlank { null } else null, phase(it.date)) } else null

        val symptoms = if (o.symptoms) data.symptoms.filter { inRange(it.date) }.sortedBy { it.date }
            .map { ExportSymptom(it.date, it.name, it.severity, if (o.notes) it.notes.ifBlank { null } else null, phase(it.date)) } else null

        val stats = if (o.statistics) {
            val st = engine.stats
            val rangeMoods = data.moods.filter { inRange(it.date) }
            val rangeSymptoms = data.symptoms.filter { inRange(it.date) }
            ExportStats(
                averageCycleLength = if (o.cycleLength && !st.usingDefaults) st.avgCycle else null,
                averagePeriodLength = if (st.periodLengths.isNotEmpty()) st.avgPeriod else null,
                shortestCycle = if (o.cycleLength) st.shortestCycle else null,
                longestCycle = if (o.cycleLength) st.longestCycle else null,
                cyclesRecorded = st.cycleLengths.size,
                confidence = st.confidence.label,
                moodCounts = if (o.moods) rangeMoods.groupingBy { it.name }.eachCount().toList().sortedByDescending { it.second }.toMap() else null,
                symptomCounts = if (o.symptoms) rangeSymptoms.groupingBy { it.name }.eachCount().toList().sortedByDescending { it.second }.toMap() else null,
            )
        } else null

        return ExportData(
            report = o.type.label, from = o.from.toString(), to = o.to.toString(), generatedOn = today.toString(),
            name = if (o.includeName) data.profile.name.ifBlank { null } else null,
            dateOfBirth = if (o.includeDob) data.profile.dateOfBirth else null,
            periods = periods, predictions = predictions, moods = moods, symptoms = symptoms, stats = stats,
        )
    }
}
