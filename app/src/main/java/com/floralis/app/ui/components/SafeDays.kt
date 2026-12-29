package com.floralis.app.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.floralis.app.domain.Dates
import com.floralis.app.domain.cycle.CycleEngine
import com.floralis.app.domain.cycle.FertilityAssessment
import com.floralis.app.domain.cycle.FertilityAvailability
import com.floralis.app.domain.cycle.FertilityEstimate
import java.time.LocalDate

/** Short wording for the optional safe-days feature, kept in one place. It is always an estimate. */
object SafeDayText {
    const val TITLE = "Safe days"
    const val DISCLAIMER = "Estimate only. Not contraception. No protection from STIs."
    const val SETTINGS_INTRO = "Show estimated safe days and cycle phases. Not contraception."
}

/** A safe day is outside the estimated fertile window and not a logged or predicted period day. */
fun isSafeDay(assessment: FertilityAssessment, engine: CycleEngine, date: LocalDate): Boolean =
    assessment.isSafeDay(date) && engine.periodOn(date) == null && !engine.isPredictedPeriodDay(date)

/** Why [date] is not safe, in two or three words. */
fun notSafeReason(assessment: FertilityAssessment, engine: CycleEngine, date: LocalDate): String = when {
    engine.periodOn(date) != null || engine.isPredictedPeriodDay(date) -> "Period"
    assessment.fertilityOn(date) == FertilityEstimate.POTENTIALLY_FERTILE -> "Fertile window"
    else -> "Can't estimate"
}

/** Home-screen card: is today safe, and when are the next safe days. Only call when the setting is enabled. */
@Composable
fun SafeDaysCard(assessment: FertilityAssessment, engine: CycleEngine, today: LocalDate) {
    val summary = remember(assessment, engine, today) {
        if (assessment.availability != FertilityAvailability.AVAILABLE) null
        else {
            fun safe(d: LocalDate) = isSafeDay(assessment, engine, d)
            val todaySafe = safe(today)
            val start = if (todaySafe) today else (1..60).map { today.plusDays(it.toLong()) }.firstOrNull(::safe)
            val end = start?.let { s -> generateSequence(s) { it.plusDays(1) }.takeWhile { safe(it) }.last() }
            Triple(todaySafe, start, end)
        }
    }
    FloralCard {
        Text(SafeDayText.TITLE, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        if (summary == null) {
            Text(assessment.explanation, style = MaterialTheme.typography.bodyMedium)
        } else {
            val (todaySafe, start, end) = summary
            Text(if (todaySafe) "Today: Safe" else "Today: Not safe", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            if (!todaySafe) Text(notSafeReason(assessment, engine, today), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                start == null || end == null -> Text("No safe days ahead yet.", style = MaterialTheme.typography.bodyMedium)
                todaySafe -> Text("Safe until ${end.format(Dates.dayMonth)}", style = MaterialTheme.typography.bodyMedium)
                start == end -> Text("Next safe day: ${start.format(Dates.dayMonth)}", style = MaterialTheme.typography.bodyMedium)
                else -> Text("Next safe days: ${start.format(Dates.dayMonth)} to ${end.format(Dates.dayMonth)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(SafeDayText.DISCLAIMER, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
