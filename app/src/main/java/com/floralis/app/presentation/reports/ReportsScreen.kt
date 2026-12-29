package com.floralis.app.presentation.reports

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.data.export.ExportFormat
import com.floralis.app.data.export.ExportOptions
import com.floralis.app.data.export.ReportType
import com.floralis.app.domain.insights.YearlyReport
import com.floralis.app.navigation.Routes
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*
import java.time.LocalDate

@Composable
fun ReportsScreen(vm: MainViewModel, onBack: () -> Unit, navigate: (String) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val years = remember(data) { YearlyReport.years(data) }
    var year by remember { mutableIntStateOf(LocalDate.now().year) }
    val r = remember(data, year) { YearlyReport.compute(data, year) }
    val prev = remember(data, year) { YearlyReport.compute(data, year - 1) }

    fun share(formats: Set<ExportFormat>) {
        vm.exportPreset = ExportOptions(
            type = ReportType.YEARLY, from = LocalDate.of(year, 1, 1), to = minOf(LocalDate.of(year, 12, 31), LocalDate.now()),
            periodDates = true, cycleLength = true, moods = true, symptoms = true, flow = true, statistics = true, formats = formats,
        )
        navigate(Routes.SHARE)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        FloralTopBar("Yearly report", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(years) { SoftChip("$it", year == it, { year = it }) } } }
            if (!r.hasData) {
                item { EmptyState("🗓️", "Nothing recorded in $year", "Pick another year, or start tracking to build your story.") }
            } else {
                item {
                    FloralCard {
                        Text("Your $year in bloom 🌸", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Stat("${r.totalPeriods}", "periods logged", Modifier.weight(1f))
                            Stat(r.avgCycle?.toString() ?: "—", "avg cycle (d)", Modifier.weight(1f))
                            Stat(r.avgPeriod?.toString() ?: "—", "avg period (d)", Modifier.weight(1f))
                        }
                        if (r.topMood != null) Text("Most common mood: ${r.topMood}", Modifier.padding(top = 10.dp))
                        else if (r.moodDistribution.size > 1) Text("Your moods were evenly spread this year.", Modifier.padding(top = 10.dp))
                        if (r.topSymptoms.isNotEmpty()) Text("Most common symptoms: " + r.topSymptoms.take(3).joinToString { it.first }, Modifier.padding(top = 2.dp))
                    }
                }
                if (r.highlights.isNotEmpty()) item { FloralCard { Text("Highlights", style = MaterialTheme.typography.titleMedium); r.highlights.forEach { Text("✨ $it", Modifier.padding(top = 4.dp)) } } }
                if (r.moodDistribution.isNotEmpty()) item { FloralCard { Text("Mood distribution", style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(8.dp)); HorizontalBars(r.moodDistribution, MaterialTheme.colorScheme.tertiary) } }
                item { FloralCard { Text("Monthly tracking overview", style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(8.dp)); ColumnChart(r.monthlyOverview, MaterialTheme.colorScheme.primary) } }
                if (prev.hasData) item {
                    FloralCard {
                        Text("Compared with ${year - 1}", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Stat("${r.totalPeriods} vs ${prev.totalPeriods}", "periods", Modifier.weight(1f))
                            Stat("${r.avgCycle ?: "—"} vs ${prev.avgCycle ?: "—"}", "avg cycle", Modifier.weight(1f))
                            Stat("${r.avgPeriod ?: "—"} vs ${prev.avgPeriod ?: "—"}", "avg period", Modifier.weight(1f))
                        }
                        Text("Averages are only shown when a year has enough completed cycles or periods with an end date.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item {
                    FloralCard {
                        Text("Share or export", style = MaterialTheme.typography.titleMedium)
                        Text("You'll preview exactly what's included before anything is shared. Your name, date of birth and personal notes are off by default.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SoftButton("PDF", { share(setOf(ExportFormat.PDF)) }, Modifier.weight(1f))
                            SoftButton("Image", { share(setOf(ExportFormat.PNG)) }, Modifier.weight(1f))
                            SoftButton("JSON", { share(setOf(ExportFormat.JSON)) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
