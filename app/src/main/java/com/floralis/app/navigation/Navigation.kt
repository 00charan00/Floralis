package com.floralis.app.navigation

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.NavHostController
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.presentation.backup.BackupScreen
import com.floralis.app.presentation.calendar.CalendarScreen
import com.floralis.app.presentation.checkin.CheckInScreen
import com.floralis.app.presentation.home.HomeScreen
import com.floralis.app.presentation.insights.InsightsScreen
import com.floralis.app.presentation.medication.MedicationScreen
import com.floralis.app.presentation.period.PeriodScreen
import com.floralis.app.presentation.reports.ReportsScreen
import com.floralis.app.presentation.weight.WeightScreen
import com.floralis.app.presentation.wellness.SexualWellnessScreen
import com.floralis.app.presentation.settings.SettingsScreen
import com.floralis.app.presentation.sharing.ShareExportScreen

object Routes {
    const val HOME = "home"; const val CALENDAR = "calendar"; const val CHECKIN = "checkin"
    const val SETTINGS = "settings"
    const val PERIOD = "period"; const val WEIGHT = "weight"; const val INSIGHTS = "insights"
    const val MEDS = "meds"; const val REPORTS = "reports"; const val SHARE = "share"; const val BACKUP = "backup"
    const val WELLNESS = "wellness"
    val tabs = listOf(HOME, CALENDAR, CHECKIN, SETTINGS)
}

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selected: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab(Routes.CALENDAR, "Calendar", Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth),
    Tab(Routes.CHECKIN, "Check-in", Icons.Outlined.FavoriteBorder, Icons.Filled.Favorite),
    Tab(Routes.SETTINGS, "Settings", Icons.Outlined.Settings, Icons.Filled.Settings),
)

@Composable
fun FloralisNav(vm: MainViewModel, nav: NavHostController, pendingRoute: String?, onRouteConsumed: () -> Unit) {
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route

    LaunchedEffect(pendingRoute) {
        pendingRoute?.let {
            val route = when (it) { "moods" -> Routes.CHECKIN; else -> it }
            if (route in Routes.tabs || route in listOf(Routes.PERIOD, Routes.MEDS, Routes.WEIGHT)) {
                nav.navigate(route) { launchSingleTop = true }
            }
            onRouteConsumed()
        }
    }

    fun go(route: String) {
        nav.navigate(route) {
            if (route in Routes.tabs) {
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                restoreState = true
            }
            launchSingleTop = true
        }
    }
    val back: () -> Unit = { nav.popBackStack() }

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            if (current in Routes.tabs) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .94f)) {
                    tabs.forEach { t ->
                        val sel = current == t.route
                        NavigationBarItem(
                            selected = sel, onClick = { go(t.route) },
                            icon = { Icon(if (sel) t.selected else t.icon, t.label) },
                            label = { Text(t.label) },
                            // Material's default selected label colour is `secondary`, which is a very pale lavender
                            // in this palette and was unreadable on the pink bar.
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            nav, startDestination = Routes.HOME, modifier = Modifier.padding(padding),
            enterTransition = { fadeIn() + slideInHorizontally { it / 12 } },
            exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() },
            popExitTransition = { fadeOut() + slideOutHorizontally { it / 12 } },
        ) {
            composable(Routes.HOME) { HomeScreen(vm, ::go) }
            composable(Routes.CALENDAR) { CalendarScreen(vm, ::go) }
            composable(Routes.CHECKIN) { CheckInScreen(vm) }
            composable(Routes.SETTINGS) { SettingsScreen(vm, ::go) }
            composable(Routes.PERIOD) { PeriodScreen(vm, back) }
            composable(Routes.WEIGHT) { WeightScreen(vm, back) }
            composable(Routes.INSIGHTS) { InsightsScreen(vm, back, ::go) }
            composable(Routes.MEDS) { MedicationScreen(vm, back) }
            composable(Routes.REPORTS) { ReportsScreen(vm, back, ::go) }
            composable(Routes.SHARE) { ShareExportScreen(vm, back) }
            composable(Routes.BACKUP) { BackupScreen(vm, back) }
            composable(Routes.WELLNESS) { SexualWellnessScreen(back) }
        }
    }
}
