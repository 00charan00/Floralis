package com.floralis.app.presentation.medication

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
import com.floralis.app.data.models.Medication
import com.floralis.app.data.repository.FloralisRepository
import com.floralis.app.domain.Dates
import com.floralis.app.notifications.Notifier
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*
import java.time.LocalDate

@Composable
fun MedicationScreen(vm: MainViewModel, onBack: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Medication?>(null) }
    var deleting by remember { mutableStateOf<Medication?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val ctx = androidx.compose.ui.platform.LocalContext.current

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        FloralTopBar("Medication", onBack, actions = {
            TextButton({ showHistory = !showHistory }) { Text(if (showHistory) "Reminders" else "History") }
            IconButton({ editing = Medication("", "", startDate = today.toString()) }) { Icon(Icons.Default.Add, "Add medication") }
        })
        if (!showHistory) LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!Notifier.hasPermission(ctx) && data.medications.isNotEmpty()) item {
                FloralCard { Text("Notifications are off, so reminders won't show. Enable them in Android settings.", style = MaterialTheme.typography.bodySmall) }
            }
            if (data.medications.isEmpty()) item {
                EmptyState("💊", "No medication reminders", "Add a reminder with your own name, dose and schedule. Floralis never suggests medication.") {
                    PrimaryButton("Add medication", { editing = Medication("", "", startDate = today.toString()) })
                }
            }
            items(data.medications.sortedBy { it.time }, key = { it.id }) { m ->
                val log = data.medicationLogs.firstOrNull { it.medicationId == m.id && it.date == today.toString() }
                val active = LocalDate.parse(m.startDate) <= today && (m.endDate == null || LocalDate.parse(m.endDate) >= today)
                FloralCard(onClick = { editing = m }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.titleMedium)
                            Text(listOf(m.dosage, m.time, m.repeat.lowercase().replaceFirstChar { it.uppercase() }).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            Text("From ${LocalDate.parse(m.startDate).format(Dates.medium)}${m.endDate?.let { " until ${LocalDate.parse(it).format(Dates.medium)}" } ?: ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ deleting = m }) { Icon(Icons.Default.Delete, "Delete medication") }
                    }
                    if (m.notes.isNotBlank()) Text(m.notes, style = MaterialTheme.typography.bodySmall)
                    if (active) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SoftChip("✓ Taken", log?.status == "TAKEN", { vm.logMedication(m.id, today, "TAKEN") })
                            SoftChip("Skipped", log?.status == "SKIPPED", { vm.logMedication(m.id, today, "SKIPPED") })
                            if (log != null) Text("today", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        } else LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val logs = data.medicationLogs.sortedByDescending { it.date + it.time }
            if (logs.isEmpty()) item { EmptyState("🗒️", "No history yet", "Mark doses as taken or skipped and they'll show up here.") }
            items(logs, key = { it.id }) { l ->
                val name = data.medications.firstOrNull { it.id == l.medicationId }?.name ?: "Removed medication"
                FloralCard {
                    Text("$name — ${if (l.status == "TAKEN") "✓ taken" else "skipped"}", style = MaterialTheme.typography.titleSmall)
                    Text("${LocalDate.parse(l.date).format(Dates.medium)} ${l.time}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    editing?.let { m -> MedicationEditor(vm, m) { editing = null } }
    deleting?.let { m ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("Delete ${m.name}?") },
            text = { Text("The reminder and its history will be removed.") },
            confirmButton = { TextButton({ vm.deleteMedication(m.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun MedicationEditor(vm: MainViewModel, initial: Medication, onClose: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var dosage by remember { mutableStateOf(initial.dosage) }
    var time by remember { mutableStateOf(initial.time) }
    var start by remember { mutableStateOf(LocalDate.parse(initial.startDate)) }
    var end by remember { mutableStateOf(initial.endDate?.let { LocalDate.parse(it) }) }
    var repeat by remember { mutableStateOf(initial.repeat) }
    var notes by remember { mutableStateOf(initial.notes) }
    val endBeforeStart = end != null && end!!.isBefore(start)

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (initial.id.isEmpty()) "New reminder" else "Edit reminder") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text("Medication name") }, singleLine = true)
                OutlinedTextField(dosage, { dosage = it.take(60) }, label = { Text("Dosage (e.g. 1 tablet)") }, singleLine = true)
                TimeField("Time", time, { time = it })
                DateField("Start", start, { start = it })
                DateField("End", end, { end = it }, allowClear = true, onClear = { end = null })
                if (endBeforeStart) Text("The end date is before the start date.", color = MaterialTheme.colorScheme.error)
                Text("Repeat", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("DAILY" to "Daily", "WEEKLY" to "Weekly", "ONCE" to "Once").forEach { SoftChip(it.second, repeat == it.first, { repeat = it.first }) }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, minLines = 2)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !endBeforeStart, onClick = {
                vm.saveMedication(initial.copy(id = initial.id.ifEmpty { FloralisRepository.newId() }, name = name.trim(), dosage = dosage.trim(), time = time, startDate = start.toString(), endDate = end?.toString(), repeat = repeat, notes = notes.trim()))
                onClose()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

