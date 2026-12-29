package com.floralis.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.floralis.app.FloralisApp
import kotlinx.coroutines.launch

/**
 * Handles fired alarms plus BOOT_COMPLETED / MY_PACKAGE_REPLACED / TIME_SET / TIMEZONE_CHANGED,
 * which all simply re-derive and reschedule every alarm from stored data.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as FloralisApp
        val pending = goAsync()
        app.appScope.launch {
            try {
                if (!app.repository.loaded.value) app.repository.load()
                if (intent.action == "com.floralis.app.REMINDER") {
                    val key = intent.getStringExtra(Notifier.EXTRA_KEY).orEmpty()
                    Notifier.show(
                        context,
                        intent.getStringExtra("channel") ?: Notifier.CH_DAILY,
                        intent.getStringExtra("title") ?: "Floralis",
                        intent.getStringExtra("text") ?: "You have a reminder",
                        key.hashCode(),
                    )
                }
                Notifier.rescheduleAll(context, app.repository.data.value)
                com.floralis.app.data.backup.BackupScheduler.schedule(context)
            } finally {
                pending.finish()
            }
        }
    }
}
