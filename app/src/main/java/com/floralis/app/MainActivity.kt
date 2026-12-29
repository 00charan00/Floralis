package com.floralis.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.floralis.app.navigation.FloralisNav
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.presentation.onboarding.OnboardingScreen
import com.floralis.app.presentation.onboarding.RequiredSetupScreen
import com.floralis.app.security.LockScreen
import com.floralis.app.ui.components.GradientBackground
import com.floralis.app.ui.theme.FloralisAppTheme

class MainActivity : FragmentActivity() {
    private val vm: MainViewModel by viewModels()
    private val pendingRoute = mutableStateOf<String?>(null)

    /** Locks immediately when the screen turns off. */
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { vm.lockNow() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is light-only (single Blush Pink theme), so always use dark system-bar icons.
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.light(transparent, transparent),
            navigationBarStyle = androidx.activity.SystemBarStyle.light(transparent, transparent),
        )
        androidx.core.content.ContextCompat.registerReceiver(
            this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        pendingRoute.value = intent.getStringExtra("route")
        setContent {
            val data by vm.data.collectAsStateWithLifecycle()
            val loaded by vm.loaded.collectAsStateWithLifecycle()
            val locked by vm.locked.collectAsStateWithLifecycle()
            // Hoisted above the lock/onboarding switch so the user's place in the app survives a re-lock.
            val navController = rememberNavController()

            LaunchedEffect(loaded) { if (loaded) vm.evaluateLock() }

            // Keep sensitive content out of screenshots / recents when a PIN lock is on.
            LaunchedEffect(data.settings.pinHash != null) {
                if (data.settings.pinHash != null) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }

            FloralisAppTheme {
                // Provides the default text colour (plum) for everything that doesn't set one explicitly.
                Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
                    GradientBackground {
                        when {
                            !loaded -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                            locked && data.settings.pinHash != null -> LockScreen(vm, this@MainActivity)
                            !data.profile.onboarded -> OnboardingScreen(vm)
                            // A name and a backup folder are mandatory (also for people who set up an earlier version).
                            data.profile.name.isBlank() || data.settings.backupFolderUri == null -> RequiredSetupScreen(vm)
                            else -> FloralisNav(vm, navController, pendingRoute.value) { pendingRoute.value = null }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingRoute.value = intent.getStringExtra("route")
    }

    override fun onStart() {
        super.onStart()
        vm.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.onAppBackgrounded()
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(screenOffReceiver) }
    }
}
