package com.floralis.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.floralis.app.FloralisApp
import com.floralis.app.data.backup.BackupScheduler
import kotlinx.coroutines.launch

/** Re-creates every alarm after reboot, app update, clock/timezone change or exact-alarm permission change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Ignore anything that isn't one of the system broadcasts we registered for (guards against spoofed intents).
        if (intent.action !in HANDLED) return
        val app = context.applicationContext as FloralisApp
        val pending = goAsync()
        app.appScope.launch {
            try {
                if (!app.repository.loaded.value) app.repository.load()
                Notifier.rescheduleAll(context, app.repository.data.value)
                BackupScheduler.schedule(context)
            } finally { pending.finish() }
        }
    }

    private companion object {
        val HANDLED = setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
