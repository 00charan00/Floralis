package com.floralis.app.presentation.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floralis.app.data.models.CustomReminder
import com.floralis.app.data.repository.FloralisRepository
import com.floralis.app.navigation.Routes
import com.floralis.app.notifications.Notifier
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.security.canUseBiometrics
import com.floralis.app.security.promptBiometric
import com.floralis.app.ui.components.*

@Composable
fun SettingsScreen(vm: MainViewModel, navigate: (String) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s = data.settings
    val p = data.profile
    val ctx = LocalContext.current
    var showPinSetup by remember { mutableStateOf(false) }
    var showPinRemove by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf(false) }
    var confirmSafeDays by remember { mutableStateOf(false) }
    var newReminder by remember { mutableStateOf(false) }
    var notifGranted by remember { mutableStateOf(Notifier.hasPermission(ctx)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifGranted = it }

    fun requestNotif() { if (Build.VERSION.SDK_INT >= 33 && !notifGranted) permission.launch(Manifest.permission.POST_NOTIFICATIONS) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Column(Modifier.statusBarsPadding()) { Text("Settings", style = MaterialTheme.typography.headlineLarge) } }

        item {
            FloralCard {
                Text("Profile & cycle", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (p.name.isBlank()) "No name set" else p.name, Modifier.weight(1f))
                    TextButton({ editName = true }) { Text("Edit") }
                }
                Text("Starting cycle length: ${p.avgCycleLength} days", style = MaterialTheme.typography.labelLarge)
                Slider(p.avgCycleLength.toFloat(), { v -> vm.updateProfile { it.copy(avgCycleLength = v.toInt()) } }, valueRange = 21f..45f, steps = 23)
                Text("Starting period length: ${p.avgPeriodLength} days", style = MaterialTheme.typography.labelLarge)
                Slider(p.avgPeriodLength.toFloat(), { v -> vm.updateProfile { it.copy(avgPeriodLength = v.toInt()) } }, valueRange = 2f..10f, steps = 7)
                Text("These are only used until you've logged enough periods for Floralis to learn your real averages.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            FloralCard {
                Text(SafeDayText.TITLE, style = MaterialTheme.typography.titleMedium)
                ToggleRow("Show estimated fertile window", s.showSafeDays) { on -> if (on) confirmSafeDays = true else vm.updateSettings { it.copy(showSafeDays = false) } }
                Text(SafeDayText.SETTINGS_INTRO, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            FloralCard {
                Text("Notifications", style = MaterialTheme.typography.titleMedium)
                if (!notifGranted && Build.VERSION.SDK_INT >= 33) {
                    Text("Android notifications are turned off for Floralis.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    SoftButton("Allow notifications", { requestNotif() })
                }
                ToggleRow("Upcoming period reminder", s.periodReminder) { on -> if (on) requestNotif(); vm.updateSettings { it.copy(periodReminder = on) } }
                if (s.periodReminder) {
                    Text("Remind me ${s.periodReminderDaysBefore} day${if (s.periodReminderDaysBefore == 1) "" else "s"} before (predictions are estimates)", style = MaterialTheme.typography.bodySmall)
                    Slider(s.periodReminderDaysBefore.toFloat(), { v -> vm.updateSettings { it.copy(periodReminderDaysBefore = v.toInt()) } }, valueRange = 0f..7f, steps = 6)
                }
                ToggleRow("Daily mood reminder", s.moodReminder) { on -> if (on) requestNotif(); vm.updateSettings { it.copy(moodReminder = on) } }
                if (s.moodReminder) TimeField("Time", s.moodReminderTime, { t -> vm.updateSettings { it.copy(moodReminderTime = t) } })
                ToggleRow("Daily check-in reminder", s.checkInReminder) { on -> if (on) requestNotif(); vm.updateSettings { it.copy(checkInReminder = on) } }
                if (s.checkInReminder) TimeField("Time", s.checkInReminderTime, { t -> vm.updateSettings { it.copy(checkInReminderTime = t) } })
                ToggleRow("Monthly weight check-in", s.weightReminder) { on -> if (on) requestNotif(); vm.updateSettings { it.copy(weightReminder = on) } }
                if (s.weightReminder) Text("Reminds you once a month at 9:00, then weekly until you log your weight.", style = MaterialTheme.typography.bodySmall)
                ToggleRow("Discreet notifications", s.discreetNotifications) { on -> vm.updateSettings { it.copy(discreetNotifications = on) } }
                Text("Discreet mode hides what a reminder is about: it just says “You have a reminder”.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (Build.VERSION.SDK_INT >= 31 && !Notifier.canScheduleExact(ctx)) {
                    Text("Exact alarms are not allowed, so reminders may arrive a few minutes late.", style = MaterialTheme.typography.bodySmall)
                    SoftButton("Allow exact alarms", {
                        runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) }
                    })
                }
                Spacer(Modifier.height(6.dp))
                Text("Custom reminders", style = MaterialTheme.typography.titleSmall)
                data.reminders.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(r.title); Text(r.time, style = MaterialTheme.typography.labelSmall) }
                        Switch(r.enabled, { on -> vm.saveReminder(r.copy(enabled = on)) })
                        IconButton({ vm.deleteReminder(r.id) }) { Icon(Icons.Default.Delete, "Delete reminder") }
                    }
                }
                SoftButton("Add custom reminder", { newReminder = true })
            }
        }

        item {
            FloralCard {
                Text("Privacy & security", style = MaterialTheme.typography.titleMedium)
                val hasPin = s.pinHash != null
                ToggleRow("PIN lock", hasPin) { on -> if (on) showPinSetup = true else showPinRemove = true }
                if (hasPin) {
                    SoftButton("Change PIN", { showPinSetup = true })
                    val act = ctx as? FragmentActivity
                    val bioOk = act != null && canUseBiometrics(act)
                    ToggleRow("Unlock with biometrics", s.biometric && bioOk, enabled = bioOk) { on ->
                        if (on && act != null) promptBiometric(act, { vm.updateSettings { it.copy(biometric = true) } }) else vm.updateSettings { it.copy(biometric = false) }
                    }
                    if (!bioOk) Text("No biometrics enrolled on this device.", style = MaterialTheme.typography.bodySmall)
                }
                Text("With a PIN set, Floralis hides its screen in recent apps and blocks screenshots. Your PIN is stored only as a salted hash.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            FloralCard {
                Text("More", style = MaterialTheme.typography.titleMedium)
                NavRow("Periods & cycle history") { navigate(Routes.PERIOD) }
                NavRow("Insights") { navigate(Routes.INSIGHTS) }
                NavRow("Yearly reports") { navigate(Routes.REPORTS) }
                NavRow("Weight & BMI") { navigate(Routes.WEIGHT) }
                NavRow("Pregnancy & safer sex") { navigate(Routes.WELLNESS) }
                NavRow("Medication reminders") { navigate(Routes.MEDS) }
                NavRow("Share & Export Center") { navigate(Routes.SHARE) }
                NavRow("Backup & Restore") { navigate(Routes.BACKUP) }
            }
        }

        item {
            FloralCard {
                Text("Your data", style = MaterialTheme.typography.titleMedium)
                Text("Everything lives in private storage on this device. Floralis has no internet permission, no accounts and no analytics.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                OutlinedButton({ confirmDelete = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete all my data") }
            }
        }
        item { Text("Floralis 1.0 · Your little space to bloom 🌸\nPredictions are estimates, not medical advice or contraception guidance.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

    if (editName) {
        var name by remember { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { editName = false }, title = { Text("Your name") },
            text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.updateProfile { it.copy(name = name.trim()) }; editName = false }) { Text("Save") } },
            dismissButton = { TextButton({ editName = false }) { Text("Cancel") } },
        )
    }
    if (confirmSafeDays) {
        AlertDialog(
            onDismissRequest = { confirmSafeDays = false }, title = { Text("Before you turn this on") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(SafeDayText.DISCLAIMER)
                    Text("Estimates need a validated period history: at least 3 completed cycles from the last year for the Standard Days Method (cycles of 26 to 32 days), or 6 for the Calendar Rhythm Method. When your history is too short, irregular, has gaps, or your period is late, Floralis says it can't estimate instead of guessing. Days outside the estimated window are not safe days.")
                }
            },
            confirmButton = { TextButton({ vm.updateSettings { it.copy(showSafeDays = true) }; confirmSafeDays = false }) { Text("I understand, turn on") } },
            dismissButton = { TextButton({ confirmSafeDays = false }) { Text("Cancel") } },
        )
    }
    if (newReminder) {
        var title by remember { mutableStateOf("") }; var time by remember { mutableStateOf("09:00") }
        AlertDialog(
            onDismissRequest = { newReminder = false }, title = { Text("Custom reminder") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it.take(60) }, label = { Text("What should we remind you of?") }, singleLine = true)
                    TimeField("Time (daily)", time, { time = it })
                }
            },
            confirmButton = {
                TextButton(enabled = title.isNotBlank(), onClick = {
                    requestNotif(); vm.saveReminder(CustomReminder(FloralisRepository.newId(), title.trim(), time)); newReminder = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton({ newReminder = false }) { Text("Cancel") } },
        )
    }
    if (showPinSetup) PinSetupDialog(vm, requireCurrent = s.pinHash != null, onDone = { showPinSetup = false })
    if (showPinRemove) {
        var pin by remember { mutableStateOf("") }; var wrong by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showPinRemove = false }, title = { Text("Turn off PIN lock") },
            text = {
                Column {
                    OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6); wrong = false }, label = { Text("Current PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                    if (wrong) Text("Incorrect PIN", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = { TextButton({ if (vm.checkPin(pin)) { vm.setPin(null); showPinRemove = false } else wrong = true }) { Text("Turn off") } },
            dismissButton = { TextButton({ showPinRemove = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        var typed by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { confirmDelete = false }, title = { Text("Delete everything?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This permanently erases all periods, moods, symptoms, weights, medications and settings from this device. It can't be undone — consider making a backup first.")
                    OutlinedTextField(typed, { typed = it }, label = { Text("Type DELETE to confirm") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = typed == "DELETE", onClick = { confirmDelete = false; vm.deleteEverything {} }) { Text("Delete everything", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PinSetupDialog(vm: MainViewModel, requireCurrent: Boolean, onDone: () -> Unit) {
    var current by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }; var confirm by remember { mutableStateOf("") }
    var currentWrong by remember { mutableStateOf(false) }
    val valid = pin.length in 4..6 && pin == confirm && (!requireCurrent || current.length >= 4)
    AlertDialog(
        onDismissRequest = onDone, title = { Text(if (requireCurrent) "Change PIN" else "Set a PIN") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (requireCurrent) {
                    OutlinedTextField(current, { current = it.filter(Char::isDigit).take(6); currentWrong = false }, label = { Text("Current PIN") }, singleLine = true, isError = currentWrong, visualTransformation = PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                    if (currentWrong) Text("That isn't your current PIN.", color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6) }, label = { Text("PIN (4–6 digits)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                OutlinedTextField(confirm, { confirm = it.filter(Char::isDigit).take(6) }, label = { Text("Confirm PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                if (confirm.isNotEmpty() && pin != confirm) Text("PINs don't match.", color = MaterialTheme.colorScheme.error)
                Text("If you forget your PIN you'll need to reinstall the app, which erases your data unless you have a backup.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                if (requireCurrent && !vm.checkPin(current)) { currentWrong = true; return@TextButton }
                vm.setPin(pin); onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onDone) { Text("Cancel") } },
    )
}

@Composable
private fun ToggleRow(label: String, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(value, onChange, enabled = enabled)
    }
}

@Composable
private fun NavRow(label: String, onClick: () -> Unit) {
    TextButton(onClick, Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

