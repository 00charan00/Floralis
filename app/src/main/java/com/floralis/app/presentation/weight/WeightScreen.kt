package com.floralis.app.presentation.weight

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.domain.Dates
import com.floralis.app.domain.health.Bmi
import com.floralis.app.domain.health.BmiAgeNote
import com.floralis.app.domain.insights.SeriesPoint
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*
import java.time.LocalDate

@Composable
fun WeightScreen(vm: MainViewModel, onBack: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val summary = remember(data.weights, data.profile) { Bmi.summary(data.weights, data.profile, today) }
    var weightText by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today) }
    var error by remember { mutableStateOf<String?>(null) }
    var editHeight by remember { mutableStateOf(false) }
    val sorted = data.weights.sortedByDescending { it.date }
    val age = Bmi.ageYears(data.profile.dateOfBirth, today)

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        FloralTopBar("Weight & BMI", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (summary.dueForUpdate) item {
                FloralCard {
                    Text("⏰ Time for your monthly weigh-in", style = MaterialTheme.typography.titleMedium)
                    Text(if (summary.latest == null) "Add your first weight below." else "Your last entry was on ${LocalDate.parse(summary.latest.date).format(Dates.medium)}.", style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                FloralCard {
                    Text("Body mass index", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    when {
                        summary.heightCm == null -> {
                            Text("Add your height to see your BMI.", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp)); SoftButton("Set height", { editHeight = true })
                        }
                        summary.latest == null -> Text("Log a weight to see your BMI.")
                        else -> {
                            val b = summary.bmi
                            if (b != null) {
                                Text("%.1f".format(b.value), style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary)
                                Text(b.category?.label ?: "No category shown", style = MaterialTheme.typography.titleMedium)
                                Text("International (WHO) adult classification", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(10.dp))
                                BmiBar(b.value.toFloat())
                                b.asian?.let {
                                    Spacer(Modifier.height(10.dp))
                                    Text(it.label, style = MaterialTheme.typography.titleSmall)
                                    Text("Asian-population thresholds (WHO 2004: 18.5, 23 and 27.5). A separate screening guide, shown in addition to the international one. Floralis doesn't assume your background; use whichever your clinician recommends.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                when (b.ageNote) {
                                    BmiAgeNote.AGE_UNKNOWN_ASSUMED_ADULT -> Text("These categories assume you are 20 or over, because no date of birth is saved.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                                    BmiAgeNote.UNDER_20_NOT_CLASSIFIED -> Text("Adult BMI categories don't apply under 20. For children and teenagers BMI has to be read against age- and sex-specific growth charts, which Floralis doesn't include. A doctor or nurse can do this for you.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                                    BmiAgeNote.ADULT -> {}
                                }
                            } else if (age != null && age < Bmi.MIN_BMI_AGE) {
                                Text("BMI isn't shown for children under 2.", style = MaterialTheme.typography.bodyMedium)
                            }
                            Text("${"%.1f".format(summary.latest.kg)} kg · ${summary.heightCm!!.let { "%.0f".format(it) }} cm", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                            TextButton({ editHeight = true }, contentPadding = PaddingValues(0.dp)) { Text("Change height") }
                        }
                    }
                    Text("BMI is a general screening number, not a diagnosis. It doesn't reflect muscle, bone, age or body type. For health advice, please talk to a healthcare professional.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                FloralCard {
                    Text("Log weight", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        weightText, { weightText = it.filter { c -> c.isDigit() || c == '.' }.take(5); error = null },
                        label = { Text("Weight (kg)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = error != null, supportingText = { error?.let { Text(it) } },
                    )
                    DateField("Date", date, { if (!it.isAfter(today)) date = it })
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton("Save", enabled = weightText.isNotBlank(), onClick = {
                        val kg = weightText.toFloatOrNull()
                        if (kg == null) { error = "Enter a number, e.g. 58.5"; return@PrimaryButton }
                        vm.logWeight(kg, date) { err -> if (err == null) { weightText = ""; date = today } else error = err }
                    })
                    Text("One entry per day: saving again on the same date replaces it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
            }
            if (sorted.size >= 2) item {
                FloralCard {
                    Text("Trend", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    val pts = sorted.reversed().takeLast(12).map { SeriesPoint(it.date.substring(5), it.kg) }
                    LineChart(pts, MaterialTheme.colorScheme.primary, unit = " kg")
                    summary.changeSinceLastMonthKg?.let { Text("Change over the last month: ${"%+.1f".format(it)} kg", Modifier.padding(top = 6.dp)) }
                    summary.changeSinceFirstKg?.let { Text("Since your first entry: ${"%+.1f".format(it)} kg", style = MaterialTheme.typography.bodySmall) }
                }
            }
            item { SectionTitle("History") }
            if (sorted.isEmpty()) item { EmptyState("⚖️", "No weights yet", "Log your weight once a month and Floralis will track your BMI over time.") }
            items(sorted, key = { it.id }) { w ->
                // The height in effect on this weight's own date, never a later one.
                val bmi = Bmi.heightOn(data.profile, LocalDate.parse(w.date))?.let { h -> Bmi.value(w.kg, h) }
                FloralCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${"%.1f".format(w.kg)} kg", style = MaterialTheme.typography.titleMedium)
                            Text(LocalDate.parse(w.date).format(Dates.medium) + (bmi?.let { " · BMI ${"%.1f".format(it)}" } ?: ""), style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton({ vm.deleteWeight(w.id) }) { Icon(Icons.Default.Delete, "Delete weight entry") }
                    }
                }
            }
        }
    }

    if (editHeight) {
        var h by remember { mutableStateOf(data.profile.heightCm?.let { "%.0f".format(it) } ?: "") }
        val v = h.toFloatOrNull()
        val valid = v != null && v in Bmi.MIN_HEIGHT_CM..Bmi.MAX_HEIGHT_CM
        var correction by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { editHeight = false }, title = { Text("Your height") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        h, { h = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("Height (cm)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = h.isNotEmpty() && !valid,
                        supportingText = { if (h.isNotEmpty() && !valid) Text("Between ${Bmi.MIN_HEIGHT_CM.toInt()} and ${Bmi.MAX_HEIGHT_CM.toInt()} cm") },
                    )
                    if (data.profile.heightCm != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(correction, { correction = it })
                            Text("This fixes a mistake: apply it to all earlier entries too", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Otherwise it applies from today, and earlier weights keep the height they were measured with.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = { TextButton(enabled = valid, onClick = { vm.setHeight(v!!, correction); editHeight = false }) { Text("Save") } },
            dismissButton = { TextButton({ editHeight = false }) { Text("Cancel") } },
        )
    }
}

/** Colour scale from 15 to 40 BMI with a marker; cut-offs at 18.5, 25 and 30. */
@Composable
private fun BmiBar(bmi: Float) {
    val lo = 15f; val hi = 40f
    val track = listOf(18.5f to Color(0xFFB9A4E6), 25f to Color(0xFFA8D8B9), 30f to Color(0xFFF6C98D), hi to Color(0xFFF08FA0))
    val markerColor = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.fillMaxWidth().height(18.dp)) {
        var start = lo
        track.forEach { (end, color) ->
            val x0 = size.width * (start - lo) / (hi - lo); val x1 = size.width * (end - lo) / (hi - lo)
            drawRoundRect(color, Offset(x0, 5.dp.toPx()), Size(x1 - x0, 8.dp.toPx()), CornerRadius(4.dp.toPx()))
            start = end
        }
        val x = size.width * (bmi.coerceIn(lo, hi) - lo) / (hi - lo)
        drawCircle(Color.White, 9.dp.toPx(), Offset(x, size.height / 2))
        drawCircle(markerColor, 6.dp.toPx(), Offset(x, size.height / 2))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("15", "18.5", "25", "30", "40").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
