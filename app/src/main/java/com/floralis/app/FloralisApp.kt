package com.floralis.app

import android.app.Application
import com.floralis.app.data.repository.FloralisRepository
import com.floralis.app.notifications.Notifier
import com.floralis.app.widgets.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FloralisApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var repository: FloralisRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = FloralisRepository.from(this)
        Notifier.createChannels(this)
        repository.onChanged = {
            appScope.launch {
                WidgetUpdater.updateAll(this@FloralisApp)
                Notifier.rescheduleAll(this@FloralisApp, repository.data.value)
                com.floralis.app.data.backup.BackupScheduler.schedule(this@FloralisApp)
            }
        }
        appScope.launch {
            repository.load()
            WidgetUpdater.updateAll(this@FloralisApp)
            Notifier.rescheduleAll(this@FloralisApp, repository.data.value)
            com.floralis.app.data.backup.BackupScheduler.schedule(this@FloralisApp)
        }
    }
}
