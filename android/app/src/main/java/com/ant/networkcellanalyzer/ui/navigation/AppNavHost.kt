package com.ant.networkcellanalyzer.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NetworkCell
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ant.networkcellanalyzer.ui.screens.auth.AuthViewModel
import com.ant.networkcellanalyzer.ui.screens.auth.LoginScreen
import com.ant.networkcellanalyzer.ui.screens.auth.RegisterScreen
import com.ant.networkcellanalyzer.ui.screens.devicedetail.DeviceDetailScreen
import com.ant.networkcellanalyzer.ui.screens.history.HistoryScreen
import com.ant.networkcellanalyzer.ui.screens.monitor.MonitorScreen
import com.ant.networkcellanalyzer.ui.screens.settings.SettingsScreen
import com.ant.networkcellanalyzer.ui.screens.stats.StatsScreen
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

private sealed class Screen(val route: String, val label: String, val icon: ImageVector) {
    data object Monitor  : Screen("monitor",  "Live",     Icons.Default.NetworkCell)
    data object History  : Screen("history",  "History",  Icons.Default.History)
    data object Stats    : Screen("stats",    "Stats",    Icons.Default.BarChart)
    data object Settings : Screen("settings", "Settings", Icons.Default.Settings)
}

private val mainScreens = listOf(Screen.Monitor, Screen.History, Screen.Stats, Screen.Settings)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val authViewModel: AuthViewModel = hiltViewModel()
    val authState by authViewModel.uiState.collectAsState()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    LaunchedEffect(authState.isLoggedIn) {
        if (!authState.isLoggedIn && currentRoute != "login" && currentRoute != "register") {
            navController.navigate("login") {
                popUpTo(0) { inclusive = true }
            }
        } else if (authState.isLoggedIn && (currentRoute == "login" || currentRoute == "register")) {
            navController.navigate(Screen.Monitor.route) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    val isMainScreen = currentRoute in mainScreens.map { it.route }

    Scaffold(
        bottomBar = {
            if (isMainScreen) {
                NavigationBar {
                    mainScreens.forEach { screen ->
                        NavigationBarItem(
                            icon = { Icon(screen.icon, contentDescription = screen.label) },
                            label = { Text(screen.label) },
                            selected = currentRoute == screen.route,
                            onClick = {
                                navController.navigate(screen.route) {
                                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = if (authState.isLoggedIn) Screen.Monitor.route else "login",
            modifier = Modifier.padding(padding),
        ) {
            composable("login") {
                LoginScreen(onNavigateToRegister = { navController.navigate("register") }, viewModel = authViewModel)
            }
            composable("register") {
                RegisterScreen(onNavigateBack = { navController.popBackStack() }, viewModel = authViewModel)
            }
            composable(Screen.Monitor.route)  { MonitorScreen() }
            composable(Screen.History.route)  { HistoryScreen() }
            composable(Screen.Stats.route) {
                StatsScreen(
                    onDeviceClick = { deviceId ->
                        val encoded = URLEncoder.encode(deviceId, StandardCharsets.UTF_8.toString())
                        navController.navigate("device/$encoded")
                    }
                )
            }
            composable(Screen.Settings.route) {
                SettingsScreen(onLogout = { authViewModel.logout() })
            }
            composable(
                route = "device/{deviceId}",
                arguments = listOf(navArgument("deviceId") { type = NavType.StringType }),
            ) {
                DeviceDetailScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
