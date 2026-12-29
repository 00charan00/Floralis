package com.floralis.app.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.floralis.app.domain.Dates
import com.floralis.app.domain.cycle.FertilityAssessment
import com.floralis.app.domain.cycle.FertilityAvailability
import com.floralis.app.domain.cycle.FertilityEstimate
import com.floralis.app.domain.cycle.MenstrualStatus
import java.time.LocalDate

/** Wording for the optional fertility-awareness feature, kept in one place so it is consistent everywhere. */
object SafeDayText {
    const val TITLE = "Fertile window estimate"

    const val DISCLAIMER =
        "This is a calendar-method estimate from your logged cycles. It cannot show that ovulation hasn't happened, and no day " +
            "is guaranteed safe for unprotected sex: pregnancy is still possible on any day, including during a period. It does " +
            "not protect against sexually transmitted infections; only condoms reduce that risk. Floralis is not medical advice. " +
            "If preventing pregnancy matters to you, talk to a doctor or pharmacist about contraception."

    const val SETTINGS_INTRO =
        "Show an estimated fertile window using a recognised calendar method (Standard Days or Calendar Rhythm). Off by default. Not contraception."

    const val PREGNANCY_STILL_POSSIBLE = "Pregnancy is still possible."

    fun label(e: FertilityEstimate) = when (e) {
        FertilityEstimate.POTENTIALLY_FERTILE -> "Potentially fertile"
        FertilityEstimate.OUTSIDE_IDENTIFIED_WINDOW, FertilityEstimate.OUTSIDE_ESTIMATED_WINDOW -> "Outside estimated fertile window"
        FertilityEstimate.UNKNOWN -> "Unable to estimate reliably"
    }

    fun label(m: MenstrualStatus): String? = when (m) {
        MenstrualStatus.PERIOD -> "Menstruation recorded"
        else -> null
    }
}

/** Home-screen card for the fertile-window estimate. Only call when the setting is enabled. */
@Composable
fun SafeDaysCard(assessment: FertilityAssessment, today: LocalDate, onLearnMore: (() -> Unit)? = null) {
    val day = remember(assessment, today) { assessment.on(today) }
    // The next stretch of days, so the card can say when the potentially fertile window starts or ends.
    val upcoming = remember(assessment, today) {
        if (assessment.availability != FertilityAvailability.AVAILABLE) null
        else {
            val now = day.fertility
            (0..40).map { today.plusDays(it.toLong()) }
                .firstOrNull { d -> d != today && assessment.fertilityOn(d).let { it != now && it != FertilityEstimate.UNKNOWN } }
                ?.let { d -> d to assessment.fertilityOn(d) }
        }
    }
    FloralCard(onClick = onLearnMore) {
        Text(SafeDayText.TITLE, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        if (assessment.availability != FertilityAvailability.AVAILABLE) {
            Text(SafeDayText.label(FertilityEstimate.UNKNOWN), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Text(assessment.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("Today: ${SafeDayText.label(day.fertility)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            SafeDayText.label(day.menstrual)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            upcoming?.let { change ->
                val d = change.first
                val what = if (change.second == FertilityEstimate.POTENTIALLY_FERTILE) "Potentially fertile days start" else "Potentially fertile days end"
                Text("$what ${d.format(Dates.full)}", style = MaterialTheme.typography.bodyMedium)
            }
            Text(SafeDayText.PREGNANCY_STILL_POSSIBLE, style = MaterialTheme.typography.bodyMedium)
            Text(assessment.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .3f))
        Spacer(Modifier.height(6.dp))
        Text(SafeDayText.DISCLAIMER, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onLearnMore != null) Text("Tap to learn more about pregnancy, periods and safer sex.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
    }
}
