package com.floralis.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.floralis.app.domain.Dates
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerDialogFloral(initial: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({
                state.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialogFloral(initial: LocalTime, onDismiss: () -> Unit, onPicked: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ onPicked(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        text = { Box(Modifier.fillMaxWidth(), Alignment.Center) { TimePicker(state) } },
    )
}

/** A tappable read-only field that opens a date picker. */
@Composable
fun DateField(label: String, value: LocalDate?, onChange: (LocalDate) -> Unit, modifier: Modifier = Modifier, allowClear: Boolean = false, onClear: () -> Unit = {}) {
    var open by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton({ open = true }, Modifier.weight(1f).heightIn(min = 52.dp)) {
            Icon(Icons.Default.CalendarMonth, null); Spacer(Modifier.width(8.dp))
            Text("$label: ${value?.format(Dates.medium) ?: "Not set"}")
        }
        if (allowClear && value != null) TextButton(onClear) { Text("Clear") }
    }
    if (open) DatePickerDialogFloral(value ?: LocalDate.now(), { open = false }, onChange)
}

@Composable
fun TimeField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val t = runCatching { LocalTime.parse(value) }.getOrDefault(LocalTime.of(9, 0))
    OutlinedButton({ open = true }, modifier.heightIn(min = 48.dp)) {
        Icon(Icons.Default.Schedule, null); Spacer(Modifier.width(8.dp)); Text("$label: $value")
    }
    if (open) TimePickerDialogFloral(t, { open = false }) { onChange("%02d:%02d".format(it.hour, it.minute)) }
}
