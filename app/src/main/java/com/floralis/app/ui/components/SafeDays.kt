package com.floralis.app.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.floralis.app.domain.Dates
import com.floralis.app.domain.cycle.CycleEngine
import com.floralis.app.domain.cycle.DayChance
import com.floralis.app.domain.cycle.SafeDayStatus
import java.time.LocalDate

/** Wording for the optional "Safe days" feature, kept in one place so it is consistent everywhere. */
object SafeDayText {
    const val TITLE = "Safe days (estimate)"

    const val DISCLAIMER =
        "This is an estimate worked out from your logged cycles (the calendar method). It can be wrong, especially if your " +
            "cycle changes, and \"safer\" never means \"safe\": pregnancy can still happen on any day. It does not protect " +
            "against sexually transmitted infections; only condoms do that. Floralis is not medical advice. If preventing " +
            "pregnancy matters to you, talk to a doctor or pharmacist about contraception."

    const val SETTINGS_INTRO =
        "Show days when pregnancy is estimated to be less or more likely, based on your logged cycles. Off by default."

    fun label(c: DayChance) = when (c) {
        DayChance.LOWER -> "Lower chance of pregnancy"
        DayChance.HIGHER -> "Higher chance of pregnancy"
        DayChance.PERIOD -> "Period days: pregnancy is less likely, but still possible"
    }
}

/** Home-screen card for the Safe days feature. Only call when the setting is enabled. */
@Composable
fun SafeDaysCard(engine: CycleEngine, today: LocalDate, onClick: (() -> Unit)? = null) {
    val status = remember(engine, today) { engine.safeDayStatus(today) }
    val todayChance = remember(engine, today) { engine.chanceOn(today) }
    val change = remember(engine, today, status) {
        if (status != SafeDayStatus.AVAILABLE || todayChance == null) null
        else (1..60).map { today.plusDays(it.toLong()) }.firstOrNull { d -> engine.chanceOn(d).let { it != null && it != todayChance } }
            ?.let { d -> d to engine.chanceOn(d)!! }
    }
    FloralCard(onClick = onClick) {
        Text(SafeDayText.TITLE, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        if (status != SafeDayStatus.AVAILABLE || todayChance == null) {
            Text(status.explanation.ifEmpty { "Not enough information yet." }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("Today: ${SafeDayText.label(todayChance)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            change?.let { pair ->
                val d = pair.first
                val what = when (pair.second) {
                    DayChance.HIGHER -> "Higher-chance days start"
                    DayChance.LOWER -> "Lower-chance days start"
                    DayChance.PERIOD -> "Your period is expected"
                }
                Text("$what ${d.format(Dates.full)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .3f))
        Spacer(Modifier.height(6.dp))
        Text(SafeDayText.DISCLAIMER, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
