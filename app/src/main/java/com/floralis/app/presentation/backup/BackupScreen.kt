package com.floralis.app.presentation.backup

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.data.backup.*
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "1 period" / "3 periods". */
private fun count(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

@Composable
fun BackupScreen(vm: MainViewModel, onBack: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s = data.settings
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var usePassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var restorePassword by remember { mutableStateOf("") }
    var askRestorePassword by remember { mutableStateOf(false) }
    var restoreError by remember { mutableStateOf<String?>(null) }
    var validated by remember { mutableStateOf<ValidatedBackup?>(null) }
    val folderProblem = remember(s.backupFolderUri, message) { BackupWriter.folderStatus(ctx, s.backupFolderUri) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            vm.updateSettings { it.copy(backupFolderUri = uri.toString()) }
            BackupScheduler.schedule(ctx)
            message = "Backup folder saved."
        }
    }

    fun runValidation(uri: Uri, pw: String?) {
        scope.launch {
            busy = true; restoreError = null
            val result = withContext(Dispatchers.Default) {
                val bytes = runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }.getOrNull()
                    ?: return@withContext BackupResult.Err("Couldn't read that file.")
                BackupManager.validate(bytes, pw?.toCharArray())
            }
            busy = false
            when (result) {
                is BackupResult.Ok -> { validated = result.value; askRestorePassword = false }
                is BackupResult.NeedsPassword -> { askRestorePassword = true; if (pw != null) restoreError = "Wrong password, or the file is damaged." }
                is BackupResult.Err -> { message = result.message; askRestorePassword = false; pendingRestoreUri = null }
            }
        }
    }

    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pendingRestoreUri = uri; restorePassword = ""; runValidation(uri, null) }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        FloralTopBar("Backup & Restore", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            message?.let { m -> item { FloralCard { Text(m) } } }
            item {
                FloralCard {
                    Text("Back up now", style = MaterialTheme.typography.titleMedium)
                    Text("Saves all your records and settings into a folder you choose. Existing backups are never overwritten.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Text(if (s.backupFolderUri == null) "No folder chosen" else folderProblem ?: "Folder ready ✓", color = if (folderProblem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    SoftButton(if (s.backupFolderUri == null) "Choose backup folder" else "Change folder", { vm.beginExternalFlow(); folderPicker.launch(null) })
                    Row(verticalAlignment = Alignment.CenterVertically) { Switch(usePassword, { usePassword = it }); Spacer(Modifier.width(8.dp)); Text("Password-protect this backup") }
                    if (usePassword) {
                        OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                        Text("Encrypted with AES-256-GCM. If you forget this password the backup cannot be recovered — not even by us.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(if (busy) "Working…" else "Back up now", enabled = !busy && folderProblem == null && s.backupFolderUri != null && (!usePassword || password.length >= 6), onClick = {
                        scope.launch {
                            busy = true
                            val outcome = withContext(Dispatchers.Default) { BackupWriter.writeBackup(ctx, if (usePassword) password.toCharArray() else null) }
                            busy = false
                            message = when (outcome) { is BackupWriter.Outcome.Saved -> "Backup saved as ${outcome.name} 🌸"; is BackupWriter.Outcome.Failed -> outcome.reason }
                        }
                    })
                    if (usePassword && password.length in 1..5) Text("Use at least 6 characters.", style = MaterialTheme.typography.bodySmall)
                    s.lastBackupDate?.let { Text("Last backup: $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            item {
                FloralCard {
                    Text("Automatic backup", style = MaterialTheme.typography.titleMedium)
                    Text("Always on", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text("Floralis backs up to your chosen folder automatically so your records are never lost. This can't be turned off.", style = MaterialTheme.typography.bodySmall)
                    if (s.backupFolderUri == null) Text("Choose a backup folder above to start.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Text("How often", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(7 to "Weekly", 14 to "2 weeks", 30 to "Monthly").forEach { (d, label) -> SoftChip(label, s.backupFrequencyDays == d, { vm.updateSettings { it.copy(backupFrequencyDays = d) } }) }
                    }
                    Text("Keep the last ${s.backupRetention} backups", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    Slider(s.backupRetention.toFloat(), { v -> vm.updateSettings { it.copy(backupRetention = v.toInt()) } }, valueRange = 1f..24f, steps = 22)
                    Text("Automatic backups are not password-protected because Floralis never stores your password. Use “Back up now” for an encrypted copy.", style = MaterialTheme.typography.bodySmall)
                    Text("Android runs background work on a best-effort basis and may delay it (for example in battery saver). If a backup is missed, Floralis catches up the next time Android lets it run, and you'll get a notification when it succeeds or fails.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    if (s.backupFolderUri != null && BackupScheduler.isDue(s.lastBackupDate, s.backupFrequencyDays)) Text("A backup is currently due.", color = MaterialTheme.colorScheme.primary)
                }
            }
            item {
                FloralCard {
                    Text("Restore", style = MaterialTheme.typography.titleMedium)
                    Text("Pick a Floralis backup (.json or .enc). It's fully checked before anything on this device is changed, and you'll see a preview first.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    SoftButton("Choose backup file", { vm.beginExternalFlow(); restorePicker.launch(arrayOf("*/*")) }, enabled = !busy)
                }
            }
        }
    }

    if (askRestorePassword) {
        AlertDialog(
            onDismissRequest = { askRestorePassword = false; pendingRestoreUri = null },
            title = { Text("This backup is password-protected") },
            text = {
                Column {
                    OutlinedTextField(restorePassword, { restorePassword = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                    restoreError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(enabled = restorePassword.isNotEmpty() && !busy, onClick = { pendingRestoreUri?.let { runValidation(it, restorePassword) } }) { Text("Unlock") } },
            dismissButton = { TextButton({ askRestorePassword = false; pendingRestoreUri = null }) { Text("Cancel") } },
        )
    }

    validated?.let { v ->
        val p = v.preview()
        AlertDialog(
            onDismissRequest = { validated = null },
            title = { Text("Restore this backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Created: ${p.createdAt.take(16).replace('T', ' ')}")
                    Text("App version: ${p.appVersion} · format ${p.backupVersion}")
                    Text("${count(p.periods, "period")}, ${count(p.moods, "mood")}, ${count(p.symptoms, "symptom")}")
                    Text("${count(p.weights, "weight entry", "weight entries")}, ${count(p.medications, "medication")}")
                    Text("✓ Integrity check passed${if (p.encrypted) " · decrypted" else ""}", color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text("This replaces the records currently in Floralis. Your PIN and backup folder on this device are kept.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val toRestore = v; validated = null
                    scope.launch {
                        busy = true
                        val r = runCatching { BackupManager.restore(vm.repo, toRestore) }
                        busy = false
                        message = if (r.isSuccess) "Restore complete. Widgets and reminders have been refreshed 🌸" else "Restore failed: ${r.exceptionOrNull()?.javaClass?.simpleName}. Your previous data is still on this device."
                        if (r.isSuccess) BackupScheduler.schedule(ctx)
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton({ validated = null }) { Text("Cancel") } },
        )
    }
}
