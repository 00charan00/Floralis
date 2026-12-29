package com.floralis.app.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.floralis.app.R
import com.floralis.app.presentation.MainViewModel

fun canUseBiometrics(activity: FragmentActivity): Boolean =
    BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

fun promptBiometric(activity: FragmentActivity, onSuccess: () -> Unit, onFail: () -> Unit = {}) {
    val prompt = BiometricPrompt(
        activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onFail()
        },
    )
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Floralis").setSubtitle("Confirm it's you")
            .setNegativeButtonText("Use PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK).build(),
    )
}

private val KEY_ROWS = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("bio", "0", "del"))

@Composable
fun LockScreen(vm: MainViewModel, activity: FragmentActivity) {
    val settings by vm.data.collectAsState()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val bio = settings.settings.biometric && canUseBiometrics(activity)
    // Known PIN length: check exactly when that many digits are entered, so a wrong PIN gets immediate feedback.
    // A PIN stored without a length (older data) falls back to trying from 4 digits up.
    val knownLength = settings.settings.pinLength.takeIf { it in 4..6 }
    val maxDigits = knownLength ?: 6

    LaunchedEffect(Unit) { if (bio) promptBiometric(activity, { vm.unlockWithBiometric() }) }

    fun press(k: String) {
        error = false
        when (k) {
            "del" -> pin = pin.dropLast(1)
            "bio" -> promptBiometric(activity, { vm.unlockWithBiometric() })
            else -> if (pin.length < maxDigits) {
                pin += k
                if (knownLength != null) {
                    if (pin.length == knownLength) { if (!vm.tryUnlock(pin)) error = true; pin = "" }
                } else if (pin.length >= 4 && vm.tryUnlock(pin)) pin = ""
                else if (pin.length == 6) { error = true; pin = "" }
            }
        }
    }

    // Scrollable so the keypad stays reachable in landscape / small windows (a fixed column cut it off).
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.drawable.floralis_logo), "Floralis logo", Modifier.size(80.dp))
        Text("Floralis", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text(if (error) "That PIN didn't match. Try again." else "Enter your PIN", color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(maxDigits) { i ->
                Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < pin.length) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = .4f)))
            }
        }
        Spacer(Modifier.height(20.dp))
        Column(Modifier.widthIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            KEY_ROWS.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { k ->
                        Box(
                            Modifier.weight(1f).height(64.dp).clip(CircleShape).clickable(enabled = k != "bio" || bio) { press(k) },
                            Alignment.Center,
                        ) {
                            when (k) {
                                "bio" -> if (bio) Icon(Icons.Default.Fingerprint, "Use biometrics", tint = MaterialTheme.colorScheme.primary)
                                "del" -> Icon(Icons.AutoMirrored.Filled.Backspace, "Delete")
                                else -> Text(k, style = MaterialTheme.typography.headlineSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
