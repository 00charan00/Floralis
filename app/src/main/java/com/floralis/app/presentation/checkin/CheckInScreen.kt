package com.floralis.app.presentation.checkin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.data.models.*
import com.floralis.app.data.repository.FloralisRepository
import com.floralis.app.domain.Dates
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckInScreen(vm: MainViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    var date by remember { mutableStateOf(LocalDate.now()) }
    var tab by remember { mutableIntStateOf(0) }
    val ds = date.toString()

    // mood form
    var selectedMoods by remember { mutableStateOf(setOf<String>()) } // by name
    var intensity by remember { mutableFloatStateOf(3f) }
    var moodNotes by remember { mutableStateOf("") }
    var showCustomMood by remember { mutableStateOf(false) }
    // symptom form
    var selectedSymptoms by remember { mutableStateOf(setOf<String>()) }
    var severity by remember { mutableStateOf(Severity.MILD) }
    var showCustomSymptom by remember { mutableStateOf(false) }
    var savedNote by remember { mutableStateOf<String?>(null) }

    val allMoods = DEFAULT_MOODS + data.customMoods.map { it.emoji to it.name }
    val allSymptoms = DEFAULT_SYMPTOMS + data.customSymptoms.map { it.name }
    val dayMoods = data.moods.filter { it.date == ds }.sortedBy { it.time }
    val daySymptoms = data.symptoms.filter { it.date == ds }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("Daily check-in", style = MaterialTheme.typography.headlineLarge)
            Text("How are you, really?", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { DateField("Date", date, { if (!it.isAfter(LocalDate.now())) { date = it; savedNote = null } }) }
        item {
            PrimaryTabRow(tab, containerColor = androidx.compose.ui.graphics.Color.Transparent) {
                Tab(tab == 0, { tab = 0; savedNote = null }, text = { Text("Mood") })
                Tab(tab == 1, { tab = 1; savedNote = null }, text = { Text("Symptoms") })
            }
        }
        savedNote?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
        if (tab == 0) {
            item {
                FloralCard {
                    Text("Choose one or more", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        allMoods.forEach { (emoji, name) ->
                            SoftChip("$emoji $name", name in selectedMoods, { selectedMoods = if (name in selectedMoods) selectedMoods - name else selectedMoods + name })
                        }
                        AssistChip({ showCustomMood = true }, { Text("＋ Custom") })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Intensity: ${intensity.toInt()} / 5", style = MaterialTheme.typography.labelLarge)
                    Slider(intensity, { intensity = it }, valueRange = 1f..5f, steps = 3)
                    OutlinedTextField(moodNotes, { moodNotes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Save mood", enabled = selectedMoods.isNotEmpty(), onClick = {
                        val time = if (date == LocalDate.now()) Dates.nowTime() else "12:00"
                        allMoods.filter { it.second in selectedMoods }.forEach { (emoji, name) ->
                            vm.saveMood(MoodEntry(FloralisRepository.newId(), ds, time, emoji, name, intensity.toInt(), moodNotes.trim()))
                        }
                        savedNote = "Saved ${selectedMoods.size} mood${if (selectedMoods.size == 1) "" else "s"} 🌸"
                        selectedMoods = emptySet(); moodNotes = ""
                    })
                }
            }
            item { SectionTitle("Logged for this day") }
            if (dayMoods.isEmpty()) item { EmptyState("🌤️", "No moods yet", "Pick how you feel above. It only takes a few seconds.") }
            items(dayMoods, key = { it.id }) { m ->
                FloralCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(m.emoji, style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${m.name} · ${m.intensity}/5", style = MaterialTheme.typography.titleMedium)
                            Text(m.time + if (m.notes.isNotBlank()) " · ${m.notes}" else "", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton({ vm.deleteMood(m.id) }) { Icon(Icons.Default.Delete, "Delete mood") }
                    }
                }
            }
        } else {
            item {
                FloralCard {
                    Text("What are you feeling physically?", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        allSymptoms.forEach { name ->
                            SoftChip(name, name in selectedSymptoms, { selectedSymptoms = if (name in selectedSymptoms) selectedSymptoms - name else selectedSymptoms + name })
                        }
                        AssistChip({ showCustomSymptom = true }, { Text("＋ Custom") })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Severity", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Severity.entries.forEach { s -> SoftChip(s.label, severity == s, { severity = s }) }
                    }
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Save symptoms", enabled = selectedSymptoms.isNotEmpty(), onClick = {
                        selectedSymptoms.forEach { n ->
                            // Re-logging the same symptom on the same day updates it rather than duplicating.
                            val existing = daySymptoms.firstOrNull { it.name == n }
                            vm.saveSymptom((existing ?: SymptomEntry(FloralisRepository.newId(), ds, n)).copy(severity = severity.name))
                        }
                        savedNote = "Symptoms saved 🌸"; selectedSymptoms = emptySet()
                    })
                }
            }
            item { SectionTitle("Logged for this day") }
            if (daySymptoms.isEmpty()) item { EmptyState("🍃", "No symptoms logged", "Nothing to record? That's a good day too.") }
            items(daySymptoms, key = { it.id }) { s ->
                FloralCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${s.name} · ${s.severity.lowercase()}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        IconButton({ vm.deleteSymptom(s.id) }) { Icon(Icons.Default.Delete, "Delete symptom") }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showCustomMood) {
        var emoji by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCustomMood = false }, title = { Text("Custom mood") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(emoji, { emoji = it.take(4) }, label = { Text("Emoji") }, singleLine = true)
                    OutlinedTextField(name, { name = it.take(24) }, label = { Text("Name") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = emoji.isNotBlank() && name.isNotBlank() && allMoods.none { it.second.equals(name.trim(), true) }, onClick = {
                    vm.addCustomMood(emoji.trim(), name.trim()); showCustomMood = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton({ showCustomMood = false }) { Text("Cancel") } },
        )
    }
    if (showCustomSymptom) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCustomSymptom = false }, title = { Text("Custom symptom") },
            text = { OutlinedTextField(name, { name = it.take(30) }, label = { Text("Name") }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && allSymptoms.none { it.equals(name.trim(), true) }, onClick = {
                    vm.addCustomSymptom(name.trim()); showCustomSymptom = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton({ showCustomSymptom = false }) { Text("Cancel") } },
        )
    }
}
