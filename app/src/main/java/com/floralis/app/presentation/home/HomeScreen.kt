package com.floralis.app.presentation.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.R
import com.floralis.app.data.models.DailyFlow
import com.floralis.app.data.models.Phase
import com.floralis.app.domain.cycle.CycleHistoryValidator
import com.floralis.app.domain.cycle.MissedPeriods
import com.floralis.app.domain.cycle.PeriodDays
import com.floralis.app.domain.Dates
import com.floralis.app.domain.cycle.PhaseInfo
import com.floralis.app.domain.health.Bmi
import com.floralis.app.navigation.Routes
import com.floralis.app.notifications.Notifier
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*
import com.floralis.app.ui.theme.LocalFloralisColors
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit

@Composable
fun HomeScreen(vm: MainViewModel, navigate: (String) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val today = rememberToday()
    val todayStr = today.toString()
    val info = engine.phaseOn(today)
    val next = engine.nextPrediction(today)
    val days = engine.daysUntilNextPeriod(today)
    val onPeriod = engine.periodOn(today) != null
    val history = remember(data.periods, today) { CycleHistoryValidator.validate(data.periods, today) }
    val missed = remember(history, engine, today, onPeriod) { MissedPeriods.status(history.starts, engine.stats.avgCycle, engine.stats.cycleLengths, today, onPeriod) }
    val longGap = missed != null && missed.level >= MissedPeriods.Level.LONGER_THAN_USUAL
    val st = engine.stats
    val todaysMoods = data.moods.filter { it.date == todayStr }
    val todaysSymptoms = data.symptoms.filter { it.date == todayStr }
    val weight = remember(data.weights, data.profile) { Bmi.summary(data.weights, data.profile, today) }
    val ctx = LocalContext.current
    val notificationsAllowed = remember { Notifier.hasPermission(ctx) }
    val backupProblem = remember(data.settings.backupFolderUri) { com.floralis.app.data.backup.BackupWriter.folderStatus(ctx, data.settings.backupFolderUri) }
    var message by remember { mutableStateOf<String?>(null) }
    var showPeriodDay by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); message = null } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Row(Modifier.statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Dates.greeting(data.profile.name), style = MaterialTheme.typography.headlineMedium)
                        Text(today.format(Dates.full), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Image(painterResource(R.drawable.floralis_logo), "Floralis", Modifier.size(48.dp))
                }
            }

            // ---- Attention items: only shown when something needs doing ----
            val attention = buildList {
                backupProblem?.let { add("Backup folder unavailable ($it). Pick it again in Settings > Backup & Restore.") }
                if (!notificationsAllowed && anyReminderOn(data)) add("Notifications are off, so reminders won't show.")
                if (days != null && days < 0 && !onPeriod && !longGap) add("Period is ${-days} day${if (days == -1) "" else "s"} late. Mark period days when it starts.")
            }
            if (attention.isNotEmpty()) item {
                FloralCard { attention.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp)) } }
            }
            if (longGap && missed != null) item {
                FloralCard(onClick = { navigate(Routes.PERIOD) }) {
                    Text("No period for ${missed.daysSince} days", style = MaterialTheme.typography.titleMedium)
                    if (missed.expectedMissed >= 1) Text("About ${missed.expectedMissed} expected period${if (missed.expectedMissed == 1) "" else "s"} missed.", style = MaterialTheme.typography.bodyMedium)
                    if (missed.level == MissedPeriods.Level.SEE_PROFESSIONAL) {
                        Text("Consider seeing a healthcare professional. A pregnancy test may help.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                    } else {
                        Text("Longer than the usual 24 to 38 days. Mark any period days you've had.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (data.settings.weightReminder && weight.dueForUpdate) item {
                FloralCard(onClick = { navigate(Routes.WEIGHT) }) {
                    Text("⏰ Monthly weigh-in", style = MaterialTheme.typography.titleMedium)
                    Text(if (weight.latest == null) "Add your weight to start tracking BMI." else "Time to update your weight.", style = MaterialTheme.typography.bodySmall)
                }
            }

            // ---- Cycle ----
            item {
                FloralCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CycleRing(info, Modifier.size(132.dp))
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            if (info == null) {
                                Text("Welcome 🌸", style = MaterialTheme.typography.titleLarge)
                                Text("Mark a period day to start predictions.", style = MaterialTheme.typography.bodyMedium)
                            } else {
                                Text("${info.phase.label} phase${if (info.estimated) " (est.)" else ""}", style = MaterialTheme.typography.titleLarge)
                                Text(if (onPeriod) "Period in progress" else "Not on your period", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(6.dp))
                                Text("Cycle day ${info.cycleDay} of ~${info.cycleLength}", style = MaterialTheme.typography.bodySmall)
                                Text("Next: ${info.nextPhase.label} in ${info.daysUntilNextPhase} day${if (info.daysUntilNextPhase == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            val flowPeriod = if (onPeriod) data.periods.firstOrNull { PeriodDays.bounds(it)?.contains(today) == true } else null
            if (flowPeriod != null) item {
                FloralCard {
                    val current = PeriodDays.flowOn(flowPeriod, today)
                    Text("Today's flow", style = MaterialTheme.typography.titleMedium)
                    Text(current?.label ?: "Not recorded yet", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Tapping the selected option again clears it back to "not recorded".
                        DailyFlow.entries.forEach { f ->
                            SoftChip(f.label, current == f, { vm.saveDailyFlow(flowPeriod.id, today, if (current == f) null else f) { message = it } })
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    SoftButton("Today isn't a period day", { vm.setPeriodDay(today, null) { message = it } })
                }
            }
            item {
                FloralCard {
                    Text("Next period (prediction)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (next == null || longGap) {
                        Text(if (longGap) "Waiting for your next period" else "Not enough data yet", style = MaterialTheme.typography.titleLarge)
                        Text(if (longGap && missed != null) "Last one started ${missed.lastStart.format(Dates.medium)}." else "Mark your period days to get predictions.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(next.start.format(Dates.full), style = MaterialTheme.typography.titleLarge)
                        Text(
                            when {
                                days == null -> ""
                                days > 1 -> "In about $days days"
                                days == 1 -> "Tomorrow, approximately"
                                days == 0 -> "Estimated to start today"
                                else -> "${-days} day${if (days == -1) "" else "s"} past the estimate"
                            },
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text("Expected to last about ${st.avgPeriod} days (${next.start.format(Dates.dayMonth)} – ${next.end.format(Dates.dayMonth)})", style = MaterialTheme.typography.bodySmall)
                        engine.lastStart?.let { last ->
                            val cycleStartForOv = if (!next.start.isBefore(today)) last else next.start
                            val ov = engine.ovulationFor(cycleStartForOv)
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .3f))
                            Spacer(Modifier.height(8.dp))
                            Text("Ovulation, roughly: ${ov.format(Dates.dayMonth)}${relative(ov, today)}", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            st.confidence.label + if (st.usingDefaults) " · starting estimate" else " · ${st.cycleLengths.size} cycle${if (st.cycleLengths.size == 1) "" else "s"} logged",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            if (data.settings.showSafeDays) item {
                val fertility = remember(data.periods, today) { com.floralis.app.domain.cycle.FertilityEstimator.assess(data.periods, today) }
                SafeDaysCard(fertility, engine, today)
            }
            if (engine.periods.isNotEmpty()) item {
                FloralCard(onClick = { navigate(Routes.PERIOD) }) {
                    Text("Cycle at a glance", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Stat(if (st.usingDefaults) "${st.avgCycle}*" else "${st.avgCycle}", "avg cycle (days)", Modifier.weight(1f))
                        Stat(if (st.periodLengths.isEmpty()) "${st.avgPeriod}*" else "${st.avgPeriod}", "avg period (days)", Modifier.weight(1f))
                        Stat(if (st.shortestCycle != null) "${st.shortestCycle}–${st.longestCycle}" else "—", "cycle range", Modifier.weight(1f))
                    }
                    engine.lastStart?.let { Text("Last period started ${it.format(Dates.medium)} (${ChronoUnit.DAYS.between(it, today).toInt().let { n -> if (n == 0) "today" else "${Dates.days(n)} ago" }})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                    Text("${engine.periods.size} period${if (engine.periods.size == 1) "" else "s"} logged" + if (st.usingDefaults || st.periodLengths.isEmpty()) " · * estimate" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // ---- Today ----
            item {
                FloralCard {
                    Text("Today", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    if (todaysMoods.isEmpty()) Text("No mood logged yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Text("Mood: " + todaysMoods.joinToString("  ") { "${it.emoji} ${it.name}" })
                    if (todaysSymptoms.isEmpty()) Text("No symptoms logged", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Text("Symptoms: " + todaysSymptoms.joinToString { "${it.name} (${it.severity.lowercase()})" })
                    val dueMeds = data.medications.filter { m ->
                        LocalDate.parse(m.startDate) <= today && (m.endDate == null || LocalDate.parse(m.endDate) >= today) &&
                            when (m.repeat) { "ONCE" -> m.startDate == todayStr; "WEEKLY" -> LocalDate.parse(m.startDate).dayOfWeek == today.dayOfWeek; else -> true }
                    }.sortedBy { it.time }
                    if (dueMeds.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Medication", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        dueMeds.forEach { m ->
                            val log = data.medicationLogs.firstOrNull { it.medicationId == m.id && it.date == todayStr }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${m.time}  ${m.name}${if (m.dosage.isNotBlank()) " · ${m.dosage}" else ""}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                SoftChip(if (log?.status == "TAKEN") "✓ Taken" else "Taken", log?.status == "TAKEN", { vm.logMedication(m.id, today, "TAKEN") })
                            }
                        }
                    }
                }
            }

            // ---- Body: weight & BMI ----
            item {
                FloralCard(onClick = { navigate(Routes.WEIGHT) }) {
                    Text("Weight & BMI", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    val latest = weight.latest
                    if (latest == null) Text("No weight logged yet. Tap to add one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else {
                        Row(Modifier.fillMaxWidth()) {
                            Stat("${"%.1f".format(latest.kg)} kg", "weight", Modifier.weight(1f))
                            Stat(weight.bmi?.let { "%.1f".format(it.value) } ?: "—", "BMI", Modifier.weight(1f))
                            Stat(weight.changeSinceLastMonthKg?.let { "%+.1f".format(it) } ?: "—", "kg vs last month", Modifier.weight(1f))
                        }
                        weight.bmi?.category?.let { Text(it.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp)) }
                        if (weight.heightCm == null) Text("Add your height to see BMI.", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Logged ${LocalDate.parse(latest.date).format(Dates.medium)} · next update " + (weight.nextDue?.let { if (weight.dueForUpdate) "due now" else "around ${it.format(Dates.dayMonth)}" } ?: "now"),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ---- Last 7 days ----
            item {
                FloralCard(onClick = { navigate(Routes.CHECKIN) }) {
                    Text("Your week", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
                    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales.get(0)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        week.forEach { d ->
                            val m = data.moods.filter { it.date == d.toString() }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).take(2), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(m.firstOrNull()?.emoji ?: "·", style = MaterialTheme.typography.headlineSmall)
                                val isPeriod = engine.periodOn(d) != null
                                Canvas(Modifier.size(6.dp)) { if (isPeriod) drawCircle(Color(0xFFC2506E)) }
                            }
                        }
                    }
                    val logged = week.count { d -> data.moods.any { it.date == d.toString() } || data.symptoms.any { it.date == d.toString() } }
                    Text("Checked in on $logged of 7 days · ● period day", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }

            // ---- Coming up ----
            item { ComingUp(vm) }

            item {
                SectionTitle("Quick actions")
                // Two even rows of three, so every action gets the same width.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        IconBadge(Icons.Default.WaterDrop, "Period day", { showPeriodDay = true }, Modifier.weight(1f))
                        IconBadge(Icons.Default.EmojiEmotions, "Log mood", { navigate(Routes.CHECKIN) }, Modifier.weight(1f))
                        IconBadge(Icons.Default.Healing, "Log symptoms", { navigate(Routes.CHECKIN) }, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth()) {
                        IconBadge(Icons.Default.MonitorWeight, "Log weight", { navigate(Routes.WEIGHT) }, Modifier.weight(1f))
                        IconBadge(Icons.Default.CalendarMonth, "Calendar", { navigate(Routes.CALENDAR) }, Modifier.weight(1f))
                        IconBadge(Icons.Default.Medication, "Medication", { navigate(Routes.MEDS) }, Modifier.weight(1f))
                    }
                }
            }
            item {
                SectionTitle("Explore")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExploreButton(Icons.Default.Insights, "Insights", { navigate(Routes.INSIGHTS) }, Modifier.weight(1f))
                    ExploreButton(Icons.Default.WaterDrop, "Periods", { navigate(Routes.PERIOD) }, Modifier.weight(1f))
                    ExploreButton(Icons.Default.Assessment, "Reports", { navigate(Routes.REPORTS) }, Modifier.weight(1f))
                }
            }
            item { Text("Estimates only. Everything stays on this device.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
    if (showPeriodDay) {
        val todayPeriod = data.periods.firstOrNull { PeriodDays.bounds(it)?.contains(today) == true }
        val current = todayPeriod?.let { PeriodDays.flowOn(it, today) }
        AlertDialog(
            onDismissRequest = { showPeriodDay = false },
            title = { Text(if (todayPeriod == null) "Is today a period day?" else "Today's flow") },
            text = {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DailyFlow.entries.filter { todayPeriod != null || it != DailyFlow.NONE }.forEach { f ->
                        SoftChip(f.label, current == f, {
                            if (todayPeriod == null) vm.setPeriodDay(today, f) { message = it ?: "Period day recorded 💗" }
                            else vm.saveDailyFlow(todayPeriod.id, today, if (current == f) null else f) { message = it }
                            showPeriodDay = false
                        })
                    }
                }
            },
            confirmButton = {
                if (todayPeriod != null) TextButton({ vm.setPeriodDay(today, null) { message = it }; showPeriodDay = false }) { Text("Not a period day") }
            },
            dismissButton = { TextButton({ showPeriodDay = false }) { Text("Close") } },
        )
    }
}

/** Equal-width card with the icon above a single-line label, so long words never wrap mid-word. */
@Composable
private fun ExploreButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick, modifier.heightIn(min = 72.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        }
    }
}

private fun anyReminderOn(d: com.floralis.app.data.models.AppData) =
    d.settings.periodReminder || d.settings.moodReminder || d.settings.checkInReminder || d.settings.weightReminder || d.medications.isNotEmpty()

private fun relative(date: LocalDate, today: LocalDate): String {
    val n = ChronoUnit.DAYS.between(today, date).toInt()
    return when { n > 1 -> " (in $n days)"; n == 1 -> " (tomorrow)"; n == 0 -> " (today)"; n == -1 -> " (yesterday)"; else -> " (${-n} days ago)" }
}

@Composable
private fun ComingUp(vm: MainViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val reminders = remember(data) { Notifier.computeReminders(data).sortedBy { it.at }.take(3) }
    FloralCard {
        Text("Coming up", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        if (reminders.isEmpty()) Text("Nothing scheduled. Add reminders in Settings.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        reminders.forEach {
            val whenText = if (it.at.toLocalDate() == today) "Today" else if (it.at.toLocalDate() == today.plusDays(1)) "Tomorrow" else it.at.toLocalDate().format(Dates.dayMonth)
            Text("🔔 $whenText ${"%02d:%02d".format(it.at.hour, it.at.minute)} · ${if (data.settings.discreetNotifications) "Reminder" else it.title}", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Circular cycle progression with the four phases drawn as arcs and a marker for today. */
@Composable
fun CycleRing(info: PhaseInfo?, modifier: Modifier = Modifier) {
    val colors = LocalFloralisColors.current
    val phaseColors = mapOf(
        // Each phase needs a colour that is clearly visible on the white card (the palette's `secondary` is too pale).
        Phase.MENSTRUAL to colors.periodActual, Phase.FOLLICULAR to Color(0xFFE8A0B8),
        Phase.OVULATION to colors.ovulation, Phase.LUTEAL to Color(0xFFC9B3E8),
    )
    val track = MaterialTheme.colorScheme.outline.copy(alpha = .25f)
    Box(modifier, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 16.dp.toPx()
            val d = Size(size.width - stroke, size.height - stroke)
            val tl = Offset(stroke / 2, stroke / 2)
            if (info == null) {
                drawArc(track, 0f, 360f, false, tl, d, style = Stroke(stroke, cap = StrokeCap.Round))
            } else {
                // approximate phase proportions for drawing only
                val len = info.cycleLength.toFloat()
                val period = (len * .18f)
                val ov = (len * .14f)
                val seg = listOf(Phase.MENSTRUAL to period, Phase.FOLLICULAR to (len - 14f - period - ov / 2), Phase.OVULATION to ov, Phase.LUTEAL to (len - (len - 14f + ov / 2)))
                var start = -90f
                seg.forEach { s ->
                    val sweep = s.second / len * 360f
                    drawArc(phaseColors.getValue(s.first).copy(alpha = if (s.first == info.phase) 1f else .5f), start + 2f, (sweep - 4f).coerceAtLeast(1f), false, tl, d, style = Stroke(stroke, cap = StrokeCap.Round))
                    start += sweep
                }
                // today marker
                val ang = Math.toRadians((-90f + (info.cycleDay - 0.5f) / len * 360f).toDouble())
                val r = d.width / 2
                val c = Offset(size.width / 2 + (r * Math.cos(ang)).toFloat(), size.height / 2 + (r * Math.sin(ang)).toFloat())
                drawCircle(Color.White, stroke * .75f, c)
                drawCircle(phaseColors.getValue(info.phase), stroke * .5f, c)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (info == null) Text("🌸", style = MaterialTheme.typography.headlineLarge)
            else {
                Text("Day", style = MaterialTheme.typography.labelSmall)
                Text("${info.cycleDay}", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            }
        }
    }
}
