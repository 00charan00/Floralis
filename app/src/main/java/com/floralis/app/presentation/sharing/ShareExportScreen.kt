package com.floralis.app.presentation.sharing

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.data.export.*
import com.floralis.app.domain.Dates
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShareExportScreen(vm: MainViewModel, onBack: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var o by remember {
        val preset = vm.exportPreset; vm.exportPreset = null
        mutableStateOf(preset ?: ExportOptions(type = ReportType.CALENDAR, safeDays = data.settings.showSafeDays))
    }
    var step by remember { mutableIntStateOf(0) } // 0 configure, 1 preview/confirm
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); message = null } }

    val preview = remember(data, o) { ExportFilter.build(data, o) }

    fun generateAndShare() {
        scope.launch {
            working = true
            val files = withContext(Dispatchers.IO) { runCatching { ExportEngine.generate(ctx, preview, o) }.getOrNull() }
            working = false
            if (files == null) { message = "Couldn't create the export. Please try again."; return@launch }
            val intent = ExportEngine.shareIntent(ctx, files)
            if (intent == null) { message = "There's nothing to share."; return@launch }
            vm.beginExternalFlow()
            try { ctx.startActivity(intent) }
            catch (_: ActivityNotFoundException) { message = "No app on this device can receive this file. The export was not shared." }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            FloralTopBar("Share & Export", if (step == 1) ({ step = 0 }) else onBack)
            if (step == 0) LazyColumn(contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text("Create an image, preview it, then pick an app to send it with.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item {
                    Text("Template", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { ReportType.entries.forEach { t -> SoftChip(t.label, o.type == t, { o = applyTemplate(t, o) }) } }
                }
                if (o.type == ReportType.CALENDAR) {
                    item {
                        FloralCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton({ o = o.copy(month = o.month.minusMonths(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                                Text(o.month.format(Dates.monthYear), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                                IconButton({ o = o.copy(month = o.month.plusMonths(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
                            }
                            Toggle("Safe days", o.safeDays) { o = o.copy(safeDays = it) }
                            Toggle("My name", o.includeName) { o = o.copy(includeName = it) }
                        }
                    }
                    item { Text("Shows periods, predictions and all cycle phases.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else {
                item {
                    FloralCard {
                        Text("Date range", style = MaterialTheme.typography.titleMedium)
                        DateField("From", o.from, { o = o.copy(from = it, to = maxOf(o.to, it)) })
                        DateField("To", o.to, { o = o.copy(to = it, from = minOf(o.from, it)) })
                    }
                }
                item {
                    FloralCard {
                        Text("Include", style = MaterialTheme.typography.titleMedium)
                        Toggle("Period dates", o.periodDates) { o = o.copy(periodDates = it) }
                        Toggle("Predicted dates (estimates)", o.predictedDates) { o = o.copy(predictedDates = it) }
                        Toggle("Cycle length", o.cycleLength) { o = o.copy(cycleLength = it) }
                        Toggle("Cycle phase", o.cyclePhase) { o = o.copy(cyclePhase = it) }
                        Toggle("Flow intensity", o.flow) { o = o.copy(flow = it) }
                        Toggle("Mood records", o.moods) { o = o.copy(moods = it) }
                        Toggle("Symptoms", o.symptoms) { o = o.copy(symptoms = it) }
                        Toggle("Statistics", o.statistics) { o = o.copy(statistics = it) }
                    }
                }
                item {
                    FloralCard {
                        Text("Sensitive (off by default)", style = MaterialTheme.typography.titleMedium)
                        Toggle("My name", o.includeName) { o = o.copy(includeName = it) }
                        Toggle("Date of birth", o.includeDob) { o = o.copy(includeDob = it) }
                        Toggle("Personal notes", o.notes) { o = o.copy(notes = it) }
                    }
                }
                }
                item { PrimaryButton("Preview", { step = 1 }) }
            } else LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    FloralCard {
                        Text("Review before sharing", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(8.dp))
                        PreviewRow("Report", o.type.label)
                        if (o.type == ReportType.CALENDAR) {
                            PreviewRow("Month", o.month.format(Dates.monthYear))
                            PreviewRow("Safe days", if (preview.calendar?.safeShown == true) "Shown" else if (o.safeDays) "Not enough history" else "Hidden")
                            PreviewRow("Name", if (preview.name != null) "Visible: ${preview.name}" else "Hidden")
                        } else {
                            PreviewRow("Date range", "${o.from.format(Dates.medium)} – ${o.to.format(Dates.medium)}")
                            PreviewRow("Included", includedList(o).ifEmpty { "Nothing selected" })
                            PreviewRow("Records", "${preview.recordCount()}")
                            PreviewRow("Name", if (preview.name != null) "Visible: ${preview.name}" else "Hidden")
                            PreviewRow("Date of birth", if (preview.dateOfBirth != null) "Visible" else "Hidden")
                            PreviewRow("Personal notes", if (o.notes) "Included" else "Not included")
                        }
                        PreviewRow("Format", "PNG image")
                    }
                }
                if (preview.isEmpty()) item {
                    FloralCard { Text("No records for this selection. Go back and widen it.", color = MaterialTheme.colorScheme.error) }
                }
                item { Text("The app you pick may send the image over the network. Floralis doesn't.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item { PrimaryButton(if (working) "Preparing…" else "Confirm & open share sheet", { generateAndShare() }, enabled = !working) }
                item { SoftButton("Back to options", { step = 0 }, Modifier.fillMaxWidth()) }
                item {
                    val n = remember(working) { ExportEngine.exportDir(ctx).listFiles()?.size ?: 0 }
                    if (n > 0) Text("Temporary images are deleted after an hour.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

private fun applyTemplate(t: ReportType, cur: ExportOptions): ExportOptions {
    val today = LocalDate.now()
    val base = cur.copy(type = t)
    return when (t) {
        ReportType.CALENDAR -> base
        ReportType.MONTHLY -> base.copy(from = today.withDayOfMonth(1), to = today, periodDates = true, predictedDates = true, cycleLength = true, moods = false, symptoms = false, statistics = true)
        ReportType.MOOD -> base.copy(from = today.minusMonths(3), to = today, periodDates = false, predictedDates = false, moods = true, symptoms = false, statistics = true)
        ReportType.HISTORY -> base.copy(from = today.minusYears(1), to = today, periodDates = true, predictedDates = false, cycleLength = true, flow = true, moods = false, symptoms = false, statistics = true)
        ReportType.YEARLY -> base.copy(from = LocalDate.of(today.year, 1, 1), to = today, periodDates = true, cycleLength = true, moods = true, symptoms = true, statistics = true)
        ReportType.CUSTOM -> base
    }
}

private fun includedList(o: ExportOptions) = listOfNotNull(
    "period dates".takeIf { o.periodDates }, "predictions".takeIf { o.predictedDates }, "cycle length".takeIf { o.cycleLength },
    "phase".takeIf { o.cyclePhase }, "flow".takeIf { o.flow && o.periodDates }, "moods".takeIf { o.moods }, "symptoms".takeIf { o.symptoms },
    "statistics".takeIf { o.statistics },
).joinToString()

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(value, onChange)
    }
}

@Composable
private fun PreviewRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, Modifier.weight(.4f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(v, Modifier.weight(.6f), style = MaterialTheme.typography.bodyMedium)
    }
}

