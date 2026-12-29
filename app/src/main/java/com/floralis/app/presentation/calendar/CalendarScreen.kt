package com.floralis.app.presentation.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.data.models.*
import com.floralis.app.data.repository.FloralisRepository
import com.floralis.app.domain.Dates
import com.floralis.app.domain.cycle.FertilityAvailability
import com.floralis.app.domain.cycle.FertilityEstimate
import com.floralis.app.domain.cycle.FertilityEstimator
import com.floralis.app.domain.cycle.isSafeDay
import com.floralis.app.domain.cycle.MenstrualStatus
import com.floralis.app.domain.cycle.PeriodDays
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*
import com.floralis.app.ui.theme.LocalFloralisColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(vm: MainViewModel, navigate: (String) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val today = rememberToday()
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var selected by remember { mutableStateOf<LocalDate?>(null) }
    val colors = LocalFloralisColors.current
    // Recognised calendar methods on validated history; independent of the period colouring and of CycleEngine's predictions.
    val fertility = remember(data.periods, today) { FertilityEstimator.assess(data.periods, today) }
    val fertileOn = data.settings.showSafeDays && fertility.availability == FertilityAvailability.AVAILABLE
    val firstStart = remember(engine) { engine.periods.firstOrNull()?.let { LocalDate.parse(it.start) } }

    // Pre-index by date so each cell is O(1).
    val moodsByDate = remember(data.moods) { data.moods.groupBy { it.date } }
    val weightDates = remember(data.weights) { data.weights.map { it.date }.toSet() }
    val symptomDates = remember(data.symptoms) { data.symptoms.map { it.date }.toSet() }

    // Scrollable, with fixed-height day cells: a width-based aspect ratio produced overlapping, clipped rows whenever the
    // window was short (landscape, split-screen, foldables).
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
            Text(month.format(Dates.monthYear), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            IconButton({ month = month.plusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
            TextButton({ month = YearMonth.from(today) }) { Text("Today") }
            IconButton({
                vm.exportPreset = com.floralis.app.data.export.ExportOptions(type = com.floralis.app.data.export.ReportType.CALENDAR, month = month, safeDays = data.settings.showSafeDays)
                navigate(com.floralis.app.navigation.Routes.SHARE)
            }) { Icon(Icons.Default.Share, "Share this month as an image") }
        }
        val lead = month.atDay(1).dayOfWeek.value - 1
        val cells: List<LocalDate?> = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        val weeks = cells.chunked(7)
        FloralCard(Modifier.padding(top = 6.dp)) {
            // Inside the card so the weekday labels share the grid's padding and line up with the day columns.
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                val first = DayOfWeek.MONDAY
                val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales.get(0)
                (0..6).map { first.plus(it.toLong()) }.forEach {
                    Text(it.getDisplayName(TextStyle.SHORT, locale).take(2), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            weeks.forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    (week + List(7 - week.size) { null }).forEach { date ->
                        Box(Modifier.weight(1f).height(66.dp).padding(2.dp), Alignment.Center) {
                            if (date != null) {
                                val onLoggedPeriod = engine.periodOn(date) != null
                                // Only today and past days of a logged period are "actual". Later days of a period that is
                                // still open are just the expected length, so they use the predicted style.
                                val isPeriod = onLoggedPeriod && !date.isAfter(today)
                                val isPredicted = (onLoggedPeriod && date.isAfter(today)) || (!onLoggedPeriod && engine.isPredictedPeriodDay(date))
                                val isOv = engine.isEstimatedOvulation(date)
                                val dateStr = date.toString()
                                val moods = moodsByDate[dateStr].orEmpty()
                                // Flow intensity: a deeper pink for heavier flow. No fill + outline = flow recorded as none;
                                // full pink with an open ring below = nothing recorded yet for that day.
                                val dayFlow = if (isPeriod) engine.periodOn(date)?.let { PeriodDays.flowOn(it, date) } else null
                                val recorded = dayFlow != null
                                val periodAlpha = when (dayFlow) { null -> 1f; DailyFlow.NONE -> 0f; DailyFlow.SPOTTING -> .38f; DailyFlow.LIGHT -> .58f; DailyFlow.MEDIUM -> .8f; DailyFlow.HEAVY -> 1f }
                                // Phases are a thin bar under the day, never a fill, so they can't be mistaken for period days.
                                val phase = if (firstStart != null && !date.isBefore(firstStart)) engine.phaseOn(date)?.phase else null
                                val phaseBar = when (phase) {
                                    Phase.MENSTRUAL -> colors.periodActual; Phase.FOLLICULAR -> FollicularColor
                                    Phase.OVULATION -> colors.ovulation; Phase.LUTEAL -> LutealColor; null -> null
                                }
                                val bg = when {
                                    isPeriod -> colors.periodActual.copy(alpha = periodAlpha); isPredicted -> colors.periodPredicted; isOv -> colors.ovulation
                                    else -> Color.Transparent
                                }
                                val onDark = (isPeriod && periodAlpha >= .8f) || (!isPeriod && isOv)
                                val fg = if (onDark) Color.White else MaterialTheme.colorScheme.onSurface
                                Column(
                                    Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(bg)
                                        .clickable { selected = date }
                                        .then(when {
                                            date == today -> Modifier.androidxBorder(MaterialTheme.colorScheme.primary)
                                            dayFlow == DailyFlow.NONE -> Modifier.androidxBorder(colors.periodActual)
                                            else -> Modifier
                                        })
                                        .padding(top = 4.dp, bottom = 3.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("${date.dayOfMonth}", color = fg, fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp)
                                    }
                                    Text(moods.firstOrNull()?.emoji ?: "", fontSize = 13.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp)) {
                                        if (dateStr in weightDates) Box(Modifier.size(5.dp).clip(CircleShape).background(WeighInColor))
                                        if (dateStr in symptomDates) Box(Modifier.size(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = .6f)))
                                        if (fertileOn && fertility.fertilityOn(date) == FertilityEstimate.POTENTIALLY_FERTILE) Box(Modifier.size(5.dp).clip(CircleShape).background(colors.fertileMark))
                                        if (fertileOn && isSafeDay(fertility, engine, date)) Box(Modifier.size(5.dp).clip(CircleShape).background(SafeColor))
                                        if (isPeriod && !recorded) Box(Modifier.size(5.dp).border(1.dp, Color.White, CircleShape))
                                    }
                                    Box(Modifier.fillMaxWidth(.7f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(phaseBar ?: Color.Transparent))
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Legend(showFertile = fertileOn)
        if (data.periods.isNotEmpty()) {
            Text("Darker pink = heavier flow. Ring = flow not recorded.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
        if (data.settings.showSafeDays) {
            Text(if (fertileOn) SafeDayText.DISCLAIMER else fertility.explanation, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        if (data.periods.isEmpty()) Text("Tap a day to mark it as a period day.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    selected?.let { d ->
        ModalBottomSheet(onDismissRequest = { selected = null }, containerColor = MaterialTheme.colorScheme.background) {
            DayDetail(vm, d)
        }
    }
}

/** Distinct from the ovulation purple so the legend isn't ambiguous. */
private val WeighInColor = Color(0xFF3F9AA8)
private val SafeColor = Color(0xFF4FA36B)
private val FollicularColor = Color(0xFFE8A0B8)
private val LutealColor = Color(0xFFC9B3E8)

private fun Modifier.androidxBorder(c: Color) = this.border(BorderStroke(2.dp, c), RoundedCornerShape(14.dp))

@Composable
private fun Legend(showFertile: Boolean) {
    val c = LocalFloralisColors.current
    @Composable fun item(color: Color, label: String, bar: Boolean = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (bar) Box(Modifier.width(14.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(color))
            else Box(Modifier.size(12.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(4.dp)); Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRowCompat {
            item(c.periodActual, "Period"); item(c.periodPredicted, "Predicted"); item(c.ovulation, "Ovulation day")
            if (showFertile) { item(c.fertileMark, "Fertile"); item(SafeColor, "Safe") }
            item(WeighInColor, "Weigh-in")
        }
        FlowRowCompat {
            Text("Phase bar:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            item(c.periodActual, "Menstrual", bar = true); item(FollicularColor, "Follicular", bar = true)
            item(c.ovulation, "Ovulation", bar = true); item(LutealColor, "Luteal", bar = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowCompat(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}

@Composable
private fun DayDetail(vm: MainViewModel, date: LocalDate) {
    val data by vm.data.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val ds = date.toString()
    val period = engine.periodOn(date)
    val moods = data.moods.filter { it.date == ds }
    val symptoms = data.symptoms.filter { it.date == ds }
    val weight = data.weights.firstOrNull { it.date == ds }
    val info = engine.phaseOn(date)
    val today = LocalDate.now()
    val fertility = remember(data.periods, today) { FertilityEstimator.assess(data.periods, today) }
    // The logged period this day belongs to (if any), for per-day flow.
    val flowPeriod = period
    val canEnd = !date.isAfter(today) && PeriodDays.endedOn(data.periods, date) != null && period?.end != ds
    var message by remember { mutableStateOf<String?>(null) }
    var showMood by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Text(date.format(Dates.full), style = MaterialTheme.typography.headlineSmall)
            val status = when {
                period != null -> "Period day"
                engine.isPredictedPeriodDay(date) -> "Predicted period day"
                engine.isEstimatedOvulation(date) -> "Estimated ovulation"
                else -> null
            }
            status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            if (data.settings.showSafeDays && fertility.availability == FertilityAvailability.AVAILABLE) {
                val safe = isSafeDay(fertility, engine, date)
                Text(if (safe) "Safe day (estimate)" else "Not safe: ${notSafeReason(fertility, engine, date)}", style = MaterialTheme.typography.bodySmall)
            }
            info?.let { Text("Day ${it.cycleDay} · ${it.phase.label} phase${if (it.estimated) " (est.)" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        item {
            Text("Period", style = MaterialTheme.typography.titleMedium)
            val current = flowPeriod?.let { PeriodDays.flowOn(it, date) }
            Text(
                if (flowPeriod == null) "Not a period day" else "Period day · flow: ${current?.label ?: "not yet recorded"}",
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 2.dp),
            )
            if (date.isAfter(today)) {
                Text("Available once the day arrives.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    if (flowPeriod == null) "Pick a flow to mark a period day." else "Tap again to clear.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRowCompat {
                    // "None" only makes sense for a day that is already inside a period.
                    DailyFlow.entries.filter { flowPeriod != null || it != DailyFlow.NONE }.forEach { f ->
                        SoftChip(f.label, current == f, {
                            if (flowPeriod == null) vm.setPeriodDay(date, f) { message = it }
                            else vm.saveDailyFlow(flowPeriod.id, date, if (current == f) null else f) { message = it }
                        })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    if (flowPeriod == null) SoftButton("Period started", { vm.startPeriod(date) { message = it } })
                    if (canEnd) SoftButton("Period ended", { vm.endPeriod(date) { message = it } })
                }
                if (flowPeriod != null) SoftButton("Not a period day", { vm.setPeriodDay(date, null) { message = it } })
            }
        }
        item {
            Text("Mood", style = MaterialTheme.typography.titleMedium)
            moods.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${m.emoji} ${m.name} · intensity ${m.intensity} · ${m.time}", Modifier.weight(1f))
                    IconButton({ vm.deleteMood(m.id) }) { Icon(Icons.Default.Delete, "Delete mood") }
                }
            }
            SoftButton("Add mood", { showMood = true })
        }
        if (symptoms.isNotEmpty()) item {
            Text("Symptoms", style = MaterialTheme.typography.titleMedium)
            symptoms.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${s.name} · ${s.severity.lowercase()}", Modifier.weight(1f))
                    IconButton({ vm.deleteSymptom(s.id) }) { Icon(Icons.Default.Delete, "Delete symptom") }
                }
            }
        }
        if (weight != null) item {
            Text("Weight", style = MaterialTheme.typography.titleMedium)
            // The value lives in Weight & BMI; the cycle calendar only notes that a weigh-in happened.
            Text("⚖️ Weigh-in logged", style = MaterialTheme.typography.bodyMedium)
        }
    }

    if (showMood) MoodPickDialog(vm, date) { showMood = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoodPickDialog(vm: MainViewModel, date: LocalDate, onDismiss: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val all = DEFAULT_MOODS + data.customMoods.map { it.emoji to it.name }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How did you feel?") },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                all.forEach { (emoji, name) ->
                    AssistChip(onClick = {
                        // Past days get a neutral time; stamping them with the current clock time would be misleading.
                        val time = if (date == LocalDate.now()) Dates.nowTime() else "12:00"
                        vm.saveMood(MoodEntry(FloralisRepository.newId(), date.toString(), time, emoji, name, 3)); onDismiss()
                    }, label = { Text("$emoji $name") })
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("Close") } },
    )
}
