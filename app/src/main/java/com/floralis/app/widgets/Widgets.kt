package com.floralis.app.widgets

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.floralis.app.FloralisApp
import com.floralis.app.MainActivity
import com.floralis.app.data.models.MoodEntry
import com.floralis.app.data.models.DEFAULT_MOODS
import com.floralis.app.data.repository.FloralisRepository
import com.floralis.app.domain.Dates
import com.floralis.app.domain.cycle.CycleEngine
import java.time.LocalDate
import java.time.YearMonth

object WidgetUpdater {
    suspend fun updateAll(ctx: Context) {
        runCatching { PeriodCountdownWidget().updateAll(ctx) }
        runCatching { CycleStatusWidget().updateAll(ctx) }
        runCatching { MoodWidget().updateAll(ctx) }
        runCatching { MiniCalendarWidget().updateAll(ctx) }
    }
}

// ---- Shared helpers --------------------------------------------------------------------------

private suspend fun loadedRepository(ctx: Context): FloralisRepository {
    val repo = (ctx.applicationContext as FloralisApp).repository
    if (!repo.loaded.value) repo.load()
    return repo
}

/** Widget palette: pastel in light mode, deep plum in dark mode. */
private object P {
    val bg = ColorProvider(day = Color(0xFFFFEEF2), night = Color(0xFF2A1D38))
    val bgLavender = ColorProvider(day = Color(0xFFF1EAFB), night = Color(0xFF2A2340))
    val bgPeach = ColorProvider(day = Color(0xFFFFEFE6), night = Color(0xFF33242A))
    val text = ColorProvider(day = Color(0xFF4A2640), night = Color(0xFFF4E6EE))
    val sub = ColorProvider(day = Color(0xFF8A6A80), night = Color(0xFFC9B3C3))
    val accent = ColorProvider(day = Color(0xFFC2506E), night = Color(0xFFF0A3B9))
    val period = ColorProvider(day = Color(0xFFC2506E), night = Color(0xFFD4688A))
    val predicted = ColorProvider(day = Color(0xFFF6D3DE), night = Color(0xFF5A2A45))
    val ovulation = ColorProvider(day = Color(0xFFB9A4E6), night = Color(0xFF6C58A8))
    val cell = ColorProvider(day = Color(0x00FFFFFF), night = Color(0x00000000))
    val onPeriod = ColorProvider(day = Color.White, night = Color.White)
}

private fun open(ctx: Context, route: String? = null) =
    actionStartActivity(
        android.content.ComponentName(ctx, MainActivity::class.java),
        if (route != null) androidx.glance.action.actionParametersOf(ActionParameters.Key<String>("route") to route) else androidx.glance.action.actionParametersOf(),
    )

private val sizes = setOf(DpSize(110.dp, 110.dp), DpSize(180.dp, 110.dp), DpSize(250.dp, 180.dp))

// ---- 1. Period countdown ---------------------------------------------------------------------

class PeriodCountdownWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(sizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = loadedRepository(context)
        provideContent {
            // Observe the repository so the widget recomposes on every data change. Capturing a one-time snapshot here
            // made widgets go stale whenever Glance reused an already-open session.
            val d by repo.data.collectAsState()
            val e = CycleEngine(d.periods, d.profile.avgCycleLength, d.profile.avgPeriodLength)
            val today = LocalDate.now()
            val days = e.daysUntilNextPeriod(today)
            val ongoing = e.periodOn(today) != null
            val big = when {
                ongoing -> "Day ${java.time.temporal.ChronoUnit.DAYS.between(e.lastStart!!, today) + 1}"
                days == null -> "—"
                days == 0 -> "Today"
                days < 0 -> "${-days}d late"
                else -> "$days"
            }
            val label = when {
                ongoing -> "of your period"
                days == null -> "Log a period to begin"
                days > 0 -> if (days == 1) "day until estimated period" else "days until estimated period"
                days == 0 -> "estimated start"
                else -> "since estimated start"
            }
            Column(
                GlanceModifier.fillMaxSize().background(P.bg).cornerRadius(24.dp).padding(14.dp)
                    .clickable(open(context)),
                verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("🌸 Period", style = TextStyle(color = P.sub, fontSize = 12.sp))
                Text(big, style = TextStyle(color = P.accent, fontSize = 34.sp, fontWeight = FontWeight.Bold))
                Text(label, style = TextStyle(color = P.text, fontSize = 12.sp, textAlign = TextAlign.Center))
                e.nextPrediction(today)?.let {
                    Text("Predicted ${it.start.format(Dates.dayMonth)}", style = TextStyle(color = P.sub, fontSize = 11.sp))
                }
            }
        }
    }
}

class PeriodCountdownReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = PeriodCountdownWidget() }

// ---- 2. Cycle status -------------------------------------------------------------------------

class CycleStatusWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(sizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = loadedRepository(context)
        provideContent {
            // Observe the repository so the widget recomposes on every data change. Capturing a one-time snapshot here
            // made widgets go stale whenever Glance reused an already-open session.
            val d by repo.data.collectAsState()
            val e = CycleEngine(d.periods, d.profile.avgCycleLength, d.profile.avgPeriodLength)
            val info = e.phaseOn(LocalDate.now())
            Column(
                GlanceModifier.fillMaxSize().background(P.bgLavender).cornerRadius(24.dp).padding(14.dp)
                    .clickable(open(context)),
                verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (info == null) {
                    Text("🌙 Cycle", style = TextStyle(color = P.sub, fontSize = 12.sp))
                    Text("Log your first period to see your cycle", style = TextStyle(color = P.text, fontSize = 13.sp, textAlign = TextAlign.Center))
                } else {
                    Text("Cycle day ${info.cycleDay}", style = TextStyle(color = P.accent, fontSize = 24.sp, fontWeight = FontWeight.Bold))
                    Text("${info.phase.label} phase${if (info.estimated) " (est.)" else ""}", style = TextStyle(color = P.text, fontSize = 13.sp))
                    Spacer(GlanceModifier.height(8.dp))
                    // Real progress bar: the previous two equal-weight boxes always drew 50% regardless of progress.
                    val done = (info.cycleDay.toFloat() / info.cycleLength).coerceIn(0.03f, 1f)
                    LinearProgressIndicator(progress = done, modifier = GlanceModifier.fillMaxWidth().height(8.dp), color = P.accent, backgroundColor = P.predicted)
                    Text("Next: ${info.nextPhase.label} in ${info.daysUntilNextPhase}d", style = TextStyle(color = P.sub, fontSize = 11.sp))
                }
            }
        }
    }
}

class CycleStatusReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = CycleStatusWidget() }

// ---- 3. Mood ---------------------------------------------------------------------------------

private val QUICK_MOODS = DEFAULT_MOODS.take(6)

class QuickMoodAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val name = parameters[MOOD_NAME] ?: return
        val emoji = parameters[MOOD_EMOJI] ?: return
        val repo = (context.applicationContext as FloralisApp).repository
        if (!repo.loaded.value) repo.load()
        repo.saveMood(MoodEntry(FloralisRepository.newId(), LocalDate.now().toString(), Dates.nowTime(), emoji, name, 3))
    }
    companion object {
        val MOOD_NAME = ActionParameters.Key<String>("moodName")
        val MOOD_EMOJI = ActionParameters.Key<String>("moodEmoji")
    }
}

class MoodWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(sizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = loadedRepository(context)
        provideContent {
            // Observe the repository so the widget recomposes on every data change. Capturing a one-time snapshot here
            // made widgets go stale whenever Glance reused an already-open session.
            val d by repo.data.collectAsState()
            val today = LocalDate.now().toString()
            val moods = d.moods.filter { it.date == today }
            Column(
                GlanceModifier.fillMaxSize().background(P.bgPeach).cornerRadius(24.dp).padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (moods.isEmpty()) "How are you feeling?" else "Today: " + moods.joinToString(" ") { it.emoji },
                    style = TextStyle(color = P.text, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    modifier = GlanceModifier.clickable(open(context, "moods")),
                )
                Spacer(GlanceModifier.height(8.dp))
                QUICK_MOODS.chunked(3).forEach { row ->
                    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        row.forEach { mood ->
                            val emoji = mood.first
                            val name = mood.second
                            Box(
                                GlanceModifier.padding(horizontal = 6.dp, vertical = 2.dp).clickable(
                                    actionRunCallback<QuickMoodAction>(
                                        androidx.glance.action.actionParametersOf(QuickMoodAction.MOOD_NAME to name, QuickMoodAction.MOOD_EMOJI to emoji),
                                    ),
                                ),
                            ) { Text(emoji, style = TextStyle(fontSize = 24.sp)) }
                        }
                    }
                }
                Spacer(GlanceModifier.height(4.dp))
                Text("Mood history ›", style = TextStyle(color = P.accent, fontSize = 11.sp), modifier = GlanceModifier.clickable(open(context, "moods")))
            }
        }
    }
}

class MoodReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = MoodWidget() }

// ---- 4. Mini calendar ------------------------------------------------------------------------

class MiniCalendarWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(180.dp, 180.dp), DpSize(250.dp, 250.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = loadedRepository(context)
        provideContent {
            // Observe the repository so the widget recomposes on every data change. Capturing a one-time snapshot here
            // made widgets go stale whenever Glance reused an already-open session.
            val d by repo.data.collectAsState()
            val e = CycleEngine(d.periods, d.profile.avgCycleLength, d.profile.avgPeriodLength)
            val today = LocalDate.now()
            val ym = YearMonth.from(today)
            val first = ym.atDay(1)
            val lead = first.dayOfWeek.value - 1 // Monday-first
            val cells: List<LocalDate?> = List(lead) { null } + (1..ym.lengthOfMonth()).map { ym.atDay(it) }
            Column(
                GlanceModifier.fillMaxSize().background(P.bg).cornerRadius(24.dp).padding(10.dp).clickable(open(context, "calendar")),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(ym.format(Dates.monthYear), style = TextStyle(color = P.text, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                Row(GlanceModifier.fillMaxWidth()) {
                    listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                        Text(it, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = P.sub, fontSize = 10.sp, textAlign = TextAlign.Center))
                    }
                }
                cells.chunked(7).forEach { week ->
                    Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        (week + List(7 - week.size) { null }).forEach { date ->
                            // Only today and past days of a logged period are "actual". Later days of a period that is
                            // still open are just its expected length, so they use the predicted style (as in the app).
                            val logged = date != null && e.periodOn(date) != null
                            val actual = logged && !date.isAfter(today)
                            val bg = when {
                                date == null -> P.cell
                                actual -> P.period
                                logged -> P.predicted
                                e.isEstimatedOvulation(date) -> P.ovulation
                                e.isPredictedPeriodDay(date) -> P.predicted
                                else -> P.cell
                            }
                            val fg = if (actual) P.onPeriod else P.text
                            Box(GlanceModifier.defaultWeight().fillMaxHeight().padding(1.dp), contentAlignment = Alignment.Center) {
                                Box(
                                    GlanceModifier.fillMaxSize().background(bg).cornerRadius(8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        date?.dayOfMonth?.toString() ?: "",
                                        style = TextStyle(
                                            color = fg, fontSize = 10.sp,
                                            fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

class MiniCalendarReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = MiniCalendarWidget() }
