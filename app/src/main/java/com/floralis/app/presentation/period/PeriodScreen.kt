package com.floralis.app.presentation.period

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.data.models.Flow
import com.floralis.app.data.models.PeriodRecord
import com.floralis.app.data.repository.FloralisRepository
import com.floralis.app.domain.Dates
import com.floralis.app.domain.cycle.CycleHistoryValidator
import com.floralis.app.domain.cycle.MissedPeriods
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodScreen(vm: MainViewModel, onBack: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<PeriodRecord?>(null) }
    var deleting by remember { mutableStateOf<PeriodRecord?>(null) }
    val st = engine.stats
    val sorted = data.periods.sortedByDescending { it.start }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        FloralTopBar("Periods", onBack, actions = { IconButton({ editing = PeriodRecord("", LocalDate.now().toString()) }) { Icon(Icons.Default.Add, "Add period") } })
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FloralCard {
                    Text("Your cycle in numbers", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Stat(if (st.usingDefaults) "${st.avgCycle}*" else "${st.avgCycle}", "avg cycle (days)", Modifier.weight(1f))
                        Stat(if (st.periodLengths.isEmpty()) "${st.avgPeriod}*" else "${st.avgPeriod}", "avg period (days)", Modifier.weight(1f))
                        Stat(st.shortestCycle?.toString() ?: "—", "shortest", Modifier.weight(1f))
                        Stat(st.longestCycle?.toString() ?: "—", "longest", Modifier.weight(1f))
                    }
                    if (st.usingDefaults || st.periodLengths.isEmpty())
                        Text("* starting estimate. Log more periods for real averages.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Prediction confidence: ${st.confidence.label}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
            val today = LocalDate.now()
            val history = CycleHistoryValidator.validate(data.periods, today)
            val onPeriod = engine.periodOn(today) != null
            val status = MissedPeriods.status(history.starts, st.avgCycle, st.cycleLengths, today, onPeriod)
            val gaps = MissedPeriods.gaps(history.starts, st.avgCycle, status)
            if (gaps.isNotEmpty()) item {
                FloralCard {
                    Text("Missed periods", style = MaterialTheme.typography.titleMedium)
                    gaps.forEach { g ->
                        val range = if (g.end == null) "Since ${g.start.format(Dates.dayMonth)}" else "${g.start.format(Dates.dayMonth)} to ${g.end.format(Dates.dayMonth)}"
                        Text(
                            "$range · ${g.days} days" + if (g.skipped > 0) " · ${g.skipped} skipped" else "",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Text("Gaps over 38 days. Typical cycles are 24 to 38 days.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
            val preds = if (status != null && status.level >= MissedPeriods.Level.LONGER_THAN_USUAL) emptyList() else engine.predictedPeriods(3)
            if (preds.isNotEmpty()) item {
                FloralCard {
                    Text("Upcoming (predictions)", style = MaterialTheme.typography.titleMedium)
                    preds.forEach { Text("${it.start.format(Dates.dayMonth)} – ${it.end.format(Dates.dayMonth)}  ·  estimate", style = MaterialTheme.typography.bodyMedium) }
                    Text("Estimates only. Mark the days when it actually starts.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { SectionTitle("History") }
            if (sorted.isEmpty()) item { EmptyState("🌸", "No periods logged", "Add your first period to start tracking.") { PrimaryButton("Add period", { editing = PeriodRecord("", LocalDate.now().toString()) }) } }
            items(sorted, key = { it.id }) { p ->
                val s = LocalDate.parse(p.start)
                val days = p.end?.let { ChronoUnit.DAYS.between(s, LocalDate.parse(it)).toInt() + 1 }
                FloralCard(onClick = { editing = p }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${s.format(Dates.medium)} → ${p.end?.let { LocalDate.parse(it).format(Dates.medium) } ?: "ongoing"}", style = MaterialTheme.typography.titleMedium)
                            Text(listOfNotNull(days?.let { "$it day${if (it == 1) "" else "s"}" }, Flow.valueOf(p.flow).label + " flow", if (p.spotting) "spotting" else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            if (p.dailyFlow.isNotEmpty()) Text("Daily flow recorded for ${p.dailyFlow.size} day${if (p.dailyFlow.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (p.notes.isNotBlank()) Text(p.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ deleting = p }) { Icon(Icons.Default.Delete, "Delete period") }
                    }
                }
            }
        }
    }

    editing?.let { rec -> PeriodEditor(vm, rec) { editing = null } }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("Delete this period?") },
            text = { Text("Predictions will be recalculated without it.") },
            confirmButton = { TextButton({ vm.deletePeriod(p.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeriodEditor(vm: MainViewModel, initial: PeriodRecord, onClose: () -> Unit) {
    var start by remember { mutableStateOf(LocalDate.parse(initial.start)) }
    var end by remember { mutableStateOf(initial.end?.let { LocalDate.parse(it) }) }
    var flow by remember { mutableStateOf(initial.flow) }
    var spotting by remember { mutableStateOf(initial.spotting) }
    var notes by remember { mutableStateOf(initial.notes) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (initial.id.isEmpty()) "Log a period" else "Edit period") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("Start", start, { start = it })
                DateField("End", end, { end = it }, allowClear = true, onClear = { end = null })
                Text("Flow", style = MaterialTheme.typography.labelLarge)
                // FlowRow: four chips don't fit on one line inside a dialog ("Heavy" used to be squashed into a strip).
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Flow.entries.forEach { f -> SoftChip(f.label, flow == f.name, { flow = f.name; spotting = f == Flow.SPOTTING }) } }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(spotting, { spotting = it }); Text("Spotting") }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, minLines = 2)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton({
                if (start.isAfter(LocalDate.now())) { error = "A logged period can't start in the future. Predictions cover upcoming dates."; return@TextButton }
                vm.savePeriod(initial.copy(id = initial.id.ifEmpty { FloralisRepository.newId() }, start = start.toString(), end = end?.toString(), flow = flow, spotting = spotting, notes = notes.trim())) {
                    if (it == null) onClose() else error = it
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}
