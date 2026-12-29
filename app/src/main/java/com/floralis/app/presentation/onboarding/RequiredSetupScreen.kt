package com.floralis.app.presentation.onboarding

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.R
import com.floralis.app.data.backup.BackupScheduler
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*

/**
 * Shown after onboarding (and to people who set up an earlier version) until the two required items exist:
 * a name, and a backup folder for the mandatory automatic backups.
 */
@Composable
fun RequiredSetupScreen(vm: MainViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val needName = data.profile.name.isBlank()
    var name by remember { mutableStateOf("") }
    val hasFolder = data.settings.backupFolderUri != null

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            vm.updateSettings { it.copy(backupFolderUri = uri.toString(), autoBackup = true) }
            BackupScheduler.schedule(ctx)
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(painterResource(R.drawable.floralis_logo), "Floralis logo", Modifier.size(96.dp).align(Alignment.CenterHorizontally))
            Text("Almost there", style = MaterialTheme.typography.headlineMedium)
            Text("Floralis needs two things before you start.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (needName) {
                FloralCard {
                    Text("Your name", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(name, { name = it.take(40) }, label = { Text("What should we call you?") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
            FloralCard {
                Text("Automatic backup", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Floralis keeps everything on this device only, so a lost or reset phone means lost records. Choose a folder and Floralis will back up to it automatically (monthly by default; you can change how often later). This is required and can't be turned off.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(if (hasFolder) "Backup folder chosen ✓" else "No folder chosen yet", color = if (hasFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                SoftButton(if (hasFolder) "Change folder" else "Choose backup folder", { vm.beginExternalFlow(); folderPicker.launch(null) })
                Text("Tip: pick a folder that syncs off your phone (such as one your cloud-storage app watches) for the safest copy. Floralis itself never connects to the internet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
        PrimaryButton("Continue", onClick = { if (needName) vm.updateProfile { it.copy(name = name.trim()) } }, enabled = hasFolder && (!needName || name.isNotBlank()), modifier = Modifier.fillMaxWidth())
    }
}
