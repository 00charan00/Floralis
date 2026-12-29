package com.floralis.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.floralis.app.FloralisApp
import com.floralis.app.notifications.Notifier
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/** Writes backups into the user's chosen SAF folder. Never overwrites an existing file. */
object BackupWriter {
    const val PREFIX = "Floralis_Backup_"

    sealed class Outcome {
        data class Saved(val name: String) : Outcome()
        data class Failed(val reason: String) : Outcome()
    }

    fun folderStatus(ctx: Context, uriStr: String?): String? {
        if (uriStr == null) return "No backup folder selected."
        val uri = Uri.parse(uriStr)
        val granted = ctx.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
        if (!granted) return "Floralis no longer has permission to the backup folder. Please choose it again."
        val doc = DocumentFile.fromTreeUri(ctx, uri)
        if (doc == null || !doc.exists() || !doc.canWrite()) return "The backup folder is unavailable (storage removed or folder deleted)."
        return null
    }

    suspend fun writeBackup(ctx: Context, password: CharArray?): Outcome {
        val app = ctx.applicationContext as FloralisApp
        val repo = app.repository
        if (!repo.loaded.value) repo.load()
        val settings = repo.data.value.settings
        folderStatus(ctx, settings.backupFolderUri)?.let { return Outcome.Failed(it) }
        val dir = DocumentFile.fromTreeUri(ctx, Uri.parse(settings.backupFolderUri))!!
        return try {
            val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "1"
            val (bytes, enc) = BackupManager.create(repo, version, password)
            val wanted = BackupManager.fileName(LocalDate.now(), enc)
            val name = uniqueName(dir, wanted)
            val file = dir.createFile(BackupManager.mimeType(enc), name) ?: return Outcome.Failed("Couldn't create a file in the backup folder.")
            ctx.contentResolver.openOutputStream(file.uri, "wt")!!.use { it.write(bytes) }
            // Verify what we wrote can be read back.
            val check = ctx.contentResolver.openInputStream(file.uri)!!.use { it.readBytes() }
            if (!check.contentEquals(bytes)) { file.delete(); return Outcome.Failed("The backup could not be verified after writing.") }
            repo.updateSettings { it.copy(lastBackupDate = LocalDate.now().toString()) }
            prune(dir, settings.backupRetention, name)
            Outcome.Saved(file.name ?: name)
        } catch (e: Exception) {
            Outcome.Failed("Backup failed: ${e.javaClass.simpleName}")
        }
    }

    /** SAF providers may rename or overwrite on collision; pick a free name ourselves. */
    private fun uniqueName(dir: DocumentFile, wanted: String): String {
        if (dir.findFile(wanted) == null) return wanted
        val dot = wanted.indexOf('.')
        val stem = wanted.substring(0, dot); val ext = wanted.substring(dot)
        var i = 2
        while (dir.findFile("$stem-$i$ext") != null) i++
        return "$stem-$i$ext"
    }

    private fun prune(dir: DocumentFile, keep: Int, justWritten: String) {
        if (keep <= 0) return
        val backups = dir.listFiles().filter { (it.name ?: "").startsWith(PREFIX) }
            .sortedWith(compareBy({ it.lastModified() }, { it.name }))
        val excess = backups.size - keep
        if (excess > 0) backups.filter { it.name != justWritten }.take(excess).forEach { it.delete() }
    }
}

object BackupScheduler {
    private const val WORK = "floralis_auto_backup"

    /** Pure rule: is an automatic backup due? Also catches up when earlier runs were missed. */
    fun isDue(last: String?, frequencyDays: Int, today: LocalDate = LocalDate.now()): Boolean {
        val lastDate = last?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return true
        return ChronoUnit.DAYS.between(lastDate, today) >= frequencyDays
    }

    /**
     * WorkManager is best-effort: Android may delay or batch this work. The worker runs daily and checks
     * [isDue], so a missed run is automatically caught up the next time the system lets us run.
     */
    fun schedule(ctx: Context) {
        val app = ctx.applicationContext as FloralisApp
        val wm = WorkManager.getInstance(ctx)
        val s = app.repository.data.value.settings
        // Automatic backup is mandatory: it runs whenever a backup folder has been chosen.
        if (s.backupFolderUri != null) {
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS).build())
        } else wm.cancelUniqueWork(WORK)
    }
}

class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FloralisApp
        if (!app.repository.loaded.value) app.repository.load()
        val s = app.repository.data.value.settings
        if (s.backupFolderUri == null) return Result.success()
        if (!BackupScheduler.isDue(s.lastBackupDate, s.backupFrequencyDays)) return Result.success()
        return when (val r = BackupWriter.writeBackup(applicationContext, null)) {
            is BackupWriter.Outcome.Saved -> {
                Notifier.show(applicationContext, Notifier.CH_BACKUP, "Backup complete", "Saved ${r.name}", 9001); Result.success()
            }
            is BackupWriter.Outcome.Failed -> {
                Notifier.show(applicationContext, Notifier.CH_BACKUP, "Backup failed", r.reason, 9002); Result.success()
            }
        }
    }
}
