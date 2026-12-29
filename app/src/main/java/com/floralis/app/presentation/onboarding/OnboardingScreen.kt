package com.floralis.app.presentation.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.floralis.app.R
import com.floralis.app.data.models.PeriodRecord
import com.floralis.app.data.repository.FloralisRepository
import com.floralis.app.domain.health.Bmi
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.ui.components.*
import java.time.LocalDate

@Composable
fun OnboardingScreen(vm: MainViewModel) {
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var dob by remember { mutableStateOf<LocalDate?>(null) }
    var heightText by remember { mutableStateOf("") }
    var weightText by remember { mutableStateOf("") }
    var lastPeriod by remember { mutableStateOf<LocalDate?>(null) }
    var cycleLen by remember { mutableFloatStateOf(28f) }
    var periodLen by remember { mutableFloatStateOf(5f) }
    var periodReminder by remember { mutableStateOf(true) }
    var dailyReminder by remember { mutableStateOf(false) }
    var weightReminder by remember { mutableStateOf(true) }
    // Errors are derived from the current input (not stored), so they disappear as soon as the input is fixed.
    var showErrors by remember { mutableStateOf(false) }
    val steps = 4

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val height = heightText.toFloatOrNull()
    val weight = weightText.toFloatOrNull()
    val bmiPreview = if (height != null && weight != null) Bmi.result(weight, height, Bmi.ageYears(dob?.toString(), LocalDate.now())) else null

    fun finish() {
        vm.updateProfile {
            val p = it.copy(
                name = name.trim(), dateOfBirth = dob?.toString(), lastPeriodStart = lastPeriod?.toString(),
                avgCycleLength = cycleLen.toInt(), avgPeriodLength = periodLen.toInt(), onboarded = true,
            )
            height?.takeIf { h -> h in Bmi.MIN_HEIGHT_CM..Bmi.MAX_HEIGHT_CM }?.let { h -> Bmi.withHeight(p, h, LocalDate.now()) } ?: p
        }
        vm.updateSettings { it.copy(periodReminder = periodReminder, moodReminder = dailyReminder, weightReminder = weightReminder) }
        weight?.let { vm.logWeight(it) }
        lastPeriod?.let {
            // The user-entered date becomes the first *actual* record; everything after it is a prediction.
            vm.savePeriod(PeriodRecord(FloralisRepository.newId(), it.toString(), it.plusDays(periodLen.toLong() - 1).takeIf { e -> !e.isAfter(LocalDate.now()) }?.toString()))
        }
        if ((periodReminder || dailyReminder || weightReminder) && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** Returns an error message if the current step's input is invalid. */
    fun validate(): String? = when (step) {
        0 -> if (name.isBlank()) "Please tell us what to call you to continue." else null
        1 -> when {
            heightText.isNotBlank() && (height == null || height !in Bmi.MIN_HEIGHT_CM..Bmi.MAX_HEIGHT_CM) -> "Height should be between ${Bmi.MIN_HEIGHT_CM.toInt()} and ${Bmi.MAX_HEIGHT_CM.toInt()} cm."
            weightText.isNotBlank() && (weight == null || weight !in 20f..400f) -> "Weight should be between 20 and 400 kg."
            else -> null
        }
        2 -> if (lastPeriod?.isAfter(LocalDate.now()) == true) "Please choose a date that isn't in the future." else null
        else -> null
    }

    val problem = if (showErrors) validate() else null
    val nameBad = problem != null && step == 0
    val heightBad = problem != null && step == 1 && heightText.isNotBlank() && (height == null || height !in Bmi.MIN_HEIGHT_CM..Bmi.MAX_HEIGHT_CM)
    val weightBad = problem != null && step == 1 && weightText.isNotBlank() && (weight == null || weight !in 20f..400f)

    // imePadding keeps the Back/Continue buttons above the on-screen keyboard.
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(24.dp)) {
        LinearProgressIndicator(progress = { (step + 1f) / steps }, Modifier.fillMaxWidth(), trackColor = MaterialTheme.colorScheme.primaryContainer)
        Spacer(Modifier.height(16.dp))
        AnimatedContent(step, Modifier.weight(1f), label = "onboarding") { s ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (s) {
                    0 -> {
                        Image(painterResource(R.drawable.floralis_logo), "Floralis logo", Modifier.size(140.dp).align(Alignment.CenterHorizontally))
                        Text("Floralis", style = MaterialTheme.typography.displayLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
                        Text("Your little space to bloom.", style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.CenterHorizontally), color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(4.dp))
                        FloralCard {
                            Text("Private by design", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(6.dp))
                            Text("Everything you enter stays on this device. Floralis works completely offline, has no accounts, no ads, no analytics and doesn't even have permission to use the internet.", style = MaterialTheme.typography.bodyMedium)
                        }
                        OutlinedTextField(name, { name = it.take(40) }, label = { Text("What should we call you?") }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = nameBad)
                    }
                    1 -> {
                        Text("About you", style = MaterialTheme.typography.headlineMedium)
                        Text("All optional, and only ever stored on this device. Height and weight let Floralis show your BMI.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        DateField("Date of birth", dob, { dob = it }, allowClear = true, onClear = { dob = null })
                        OutlinedTextField(
                            heightText, { heightText = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                            label = { Text("Height (cm)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = heightBad,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        OutlinedTextField(
                            weightText, { weightText = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                            label = { Text("Current weight (kg)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = weightBad,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        bmiPreview?.let {
                            FloralCard {
                                Text("BMI ${"%.1f".format(it.value)}${it.category?.let { c -> " · ${c.label}" } ?: ""}", style = MaterialTheme.typography.titleMedium)
                                Text("BMI is a rough screening number, not a diagnosis. It doesn't account for muscle, age or body type.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    2 -> {
                        Text("Your cycle", style = MaterialTheme.typography.headlineMedium)
                        Text("These are just starting points. Floralis learns from the periods you log.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        DateField("Last period started", lastPeriod, { lastPeriod = it }, allowClear = true, onClear = { lastPeriod = null })
                        Text("Average cycle length: ${cycleLen.toInt()} days", style = MaterialTheme.typography.titleSmall)
                        Slider(cycleLen, { cycleLen = it }, valueRange = 21f..45f, steps = 23)
                        Text("Average period length: ${periodLen.toInt()} days", style = MaterialTheme.typography.titleSmall)
                        Slider(periodLen, { periodLen = it }, valueRange = 2f..10f, steps = 7)
                        Text("Skip anything you're unsure of. Predictions will say when they're low-confidence.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> {
                        Text("Gentle reminders", style = MaterialTheme.typography.headlineMedium)
                        Text("You can change these any time in Settings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FloralCard {
                            Row(verticalAlignment = Alignment.CenterVertically) { Text("Upcoming period reminder", Modifier.weight(1f)); Switch(periodReminder, { periodReminder = it }) }
                            Row(verticalAlignment = Alignment.CenterVertically) { Text("Monthly weight check-in", Modifier.weight(1f)); Switch(weightReminder, { weightReminder = it }) }
                            Row(verticalAlignment = Alignment.CenterVertically) { Text("Daily mood reminder (8 pm)", Modifier.weight(1f)); Switch(dailyReminder, { dailyReminder = it }) }
                        }
                        Text("Android will ask for notification permission. If you say no, Floralis keeps working without reminders.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 10.dp)) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) SoftButton("Back", { step--; showErrors = false })
            val nothingEntered = (step == 1 && dob == null && heightText.isBlank() && weightText.isBlank()) || (step == 2 && lastPeriod == null)
            PrimaryButton(
                if (step == steps - 1) "Start blooming" else if (nothingEntered) "Skip" else "Continue",
                onClick = {
                    if (validate() != null) { showErrors = true; return@PrimaryButton }
                    showErrors = false
                    if (step == steps - 1) finish() else step++
                },
                modifier = Modifier.weight(1f),
            )
        }
        Text("Step ${step + 1} of $steps", Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
    }
}
