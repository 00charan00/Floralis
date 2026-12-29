package com.floralis.app.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.floralis.app.MainActivity
import com.floralis.app.R
import com.floralis.app.data.models.AppData
import com.floralis.app.domain.cycle.CycleEngine
import com.floralis.app.domain.health.Bmi
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** A single scheduled local notification. */
data class Reminder(val key: String, val channel: String, val title: String, val text: String, val at: LocalDateTime)

object Notifier {
    const val CH_PERIOD = "period"
    const val CH_DAILY = "daily"
    const val CH_MEDS = "meds"
    const val CH_BACKUP = "backup"
    const val EXTRA_KEY = "key"
    private const val PREFS = "floralis_alarms"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        listOf(
            NotificationChannel(CH_PERIOD, "Period reminders", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_DAILY, "Daily check-ins & weight", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_MEDS, "Medication reminders", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CH_BACKUP, "Backups", NotificationManager.IMPORTANCE_LOW),
        ).forEach { nm.createNotificationChannel(it) }
    }

    fun hasPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun canScheduleExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun parseTime(s: String): LocalTime = runCatching { LocalTime.parse(s) }.getOrDefault(LocalTime.of(9, 0))

    private fun nextDaily(time: LocalTime, now: LocalDateTime): LocalDateTime {
        val today = now.toLocalDate().atTime(time)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    /** Pure function: every reminder that should currently be scheduled, with its next fire time. */
    fun computeReminders(d: AppData, now: LocalDateTime = LocalDateTime.now()): List<Reminder> {
        val s = d.settings
        val out = mutableListOf<Reminder>()
        fun txt(real: String) = if (s.discreetNotifications) "You have a reminder" else real
        fun ttl(real: String) = if (s.discreetNotifications) "Floralis" else real

        if (s.periodReminder) {
            val engine = CycleEngine(d.periods, d.profile.avgCycleLength, d.profile.avgPeriodLength)
            val next = engine.nextPrediction(now.toLocalDate())
            if (next != null) {
                val at = next.start.minusDays(s.periodReminderDaysBefore.toLong()).atTime(9, 0)
                if (at.isAfter(now)) out += Reminder(
                    "period", CH_PERIOD, ttl("Period coming up 🌸"),
                    txt("Your period is estimated to start in ${s.periodReminderDaysBefore} days (this is a prediction)."), at,
                )
            }
        }
        if (s.moodReminder) out += Reminder("mood", CH_DAILY, ttl("How are you feeling?"), txt("Take a moment to log your mood."), nextDaily(parseTime(s.moodReminderTime), now))
        if (s.checkInReminder) out += Reminder("checkin", CH_DAILY, ttl("Daily check-in"), txt("Time for your little daily check-in."), nextDaily(parseTime(s.checkInReminderTime), now))
        if (s.weightReminder && d.profile.onboarded) {
            val last = d.weights.maxByOrNull { it.date }?.let { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            out += Reminder("weight", CH_DAILY, ttl("Monthly weight check-in"), txt("Time to update your weight so your BMI stays current."), Bmi.nextReminder(last, now))
        }

        d.reminders.filter { it.enabled }.forEach {
            out += Reminder("custom_${it.id}", CH_DAILY, ttl(it.title), txt(it.title), nextDaily(parseTime(it.time), now))
        }
        d.medications.forEach { m ->
            nextMedicationTime(m.startDate, m.endDate, m.repeat, m.time, now)?.let { at ->
                out += Reminder("med_${m.id}", CH_MEDS, ttl("Medication reminder"), txt("Time for ${m.name}${if (m.dosage.isNotBlank()) " (${m.dosage})" else ""}."), at)
            }
        }
        return out
    }

    fun nextMedicationTime(start: String, end: String?, repeat: String, time: String, now: LocalDateTime): LocalDateTime? {
        val startDate = runCatching { LocalDate.parse(start) }.getOrNull() ?: return null
        val endDate = end?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val t = parseTime(time)
        var day = maxOf(startDate, now.toLocalDate())
        repeat(8) {
            val candidate = day.atTime(t)
            val matches = when (repeat) {
                "WEEKLY" -> day.dayOfWeek == startDate.dayOfWeek
                "ONCE" -> day == startDate
                else -> true
            }
            if (matches && candidate.isAfter(now) && (endDate == null || !day.isAfter(endDate))) return candidate
            if (endDate != null && day.isAfter(endDate)) return null
            day = day.plusDays(1)
        }
        return null
    }

    private fun pendingIntent(ctx: Context, r: Reminder?, key: String): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).setAction("com.floralis.app.REMINDER")
            .putExtra(EXTRA_KEY, key)
        if (r != null) i.putExtra("channel", r.channel).putExtra("title", r.title).putExtra("text", r.text)
        return PendingIntent.getBroadcast(ctx, key.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Cancels everything previously scheduled and schedules the current set. Fallback: inexact when exact alarms are denied. */
    fun rescheduleAll(ctx: Context, data: AppData) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getStringSet("keys", emptySet())!!.forEach { am.cancel(pendingIntent(ctx, null, it)) }
        val reminders = computeReminders(data)
        reminders.forEach { r ->
            val millis = r.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = pendingIntent(ctx, r, r.key)
            runCatching {
                if (canScheduleExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            }
        }
        prefs.edit().putStringSet("keys", reminders.map { it.key }.toSet()).apply()
    }

    // POST_NOTIFICATIONS is verified by hasPermission() below, which lint cannot see through.
    @android.annotation.SuppressLint("MissingPermission")
    fun show(ctx: Context, channel: String, title: String, text: String, id: Int) {
        if (!hasPermission(ctx)) return
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }

}
