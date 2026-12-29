package com.floralis.app.presentation.insights

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.data.models.Phase
import com.floralis.app.domain.insights.InsightsCalculator
import com.floralis.app.domain.insights.Range
import com.floralis.app.navigation.Routes
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*

@Composable
fun InsightsScreen(vm: MainViewModel, onBack: () -> Unit, navigate: (String) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    var range by remember { mutableStateOf(Range.THREE_MONTHS) }
    val r = remember(data, range) { InsightsCalculator.compute(data, range) }
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        FloralTopBar("Insights", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(Range.entries) { SoftChip(it.label, range == it, { range = it }) } }
            }
            item {
                FloralCard {
                    Text("Summary", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    r.summaries.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp)) }
                    if (r.avgCycle != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Stat("${r.avgCycle}", "avg cycle", Modifier.weight(1f)); Stat(r.avgPeriod?.toString() ?: "—", "avg period", Modifier.weight(1f))
                            Stat("${r.shortest}", "shortest", Modifier.weight(1f)); Stat("${r.longest}", "longest", Modifier.weight(1f))
                        }
                    }
                }
            }
            if (r.cycleLengths.isNotEmpty()) item { FloralCard { Text("Cycle length over time (days)", style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(8.dp)); LineChart(r.cycleLengths, primary, unit = "d") } }
            if (r.periodDurations.isNotEmpty()) item { FloralCard { Text("Period duration over time (days)", style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(8.dp)); ColumnChart(r.periodDurations, primary, unit = "d") } }
            if (r.moodFrequency.isNotEmpty()) item { FloralCard { Text("Mood distribution", style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(8.dp)); HorizontalBars(r.moodFrequency, tertiary) } }
            if (r.symptomFrequency.isNotEmpty()) item { FloralCard { Text("Symptom frequency", style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(8.dp)); HorizontalBars(r.symptomFrequency, primary) } }
            if (r.flowPattern.isNotEmpty()) item { FloralCard { Text("Flow patterns", style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(8.dp)); HorizontalBars(r.flowPattern, primary) } }
            if (r.moodByPhase.isNotEmpty()) item {
                FloralCard {
                    Text("Mood by cycle phase", style = MaterialTheme.typography.titleMedium)
                    Text("Phases are estimated from your logged periods.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Phase.entries.forEach { ph ->
                        r.moodByPhase[ph]?.takeIf { it.isNotEmpty() }?.let { list ->
                            Spacer(Modifier.height(10.dp)); Text(ph.label, style = MaterialTheme.typography.titleSmall)
                            HorizontalBars(list, tertiary, max = 4)
                        }
                    }
                }
            }
            if (r.monthlyActivity.isNotEmpty()) item { FloralCard { Text("Monthly tracking activity", style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(8.dp)); ColumnChart(r.monthlyActivity, tertiary) } }
            if (r.cycleLengths.isEmpty() && r.moodFrequency.isEmpty() && r.symptomFrequency.isEmpty()) item {
                EmptyState("📊", "Nothing to chart yet", "Log periods, moods and symptoms and your insights will appear here. Floralis only shows what your records support.")
            }
            item { SoftButton("Yearly reports ›", { navigate(Routes.REPORTS) }, Modifier.fillMaxWidth()) }
        }
    }
}
