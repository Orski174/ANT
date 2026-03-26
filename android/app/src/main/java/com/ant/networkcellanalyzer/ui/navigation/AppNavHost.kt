package com.ant.networkcellanalyzer.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.NetworkCell
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ant.networkcellanalyzer.ui.screens.monitor.MonitorScreen
import com.ant.networkcellanalyzer.ui.screens.stats.StatsScreen

private sealed class Screen(val route: String, val label: String, val icon: ImageVector) {
    data object Monitor : Screen("monitor", "Live", Icons.Default.NetworkCell)
    data object Stats   : Screen("stats",   "Stats", Icons.Default.BarChart)
}

private val screens = listOf(Screen.Monitor, Screen.Stats)

/**
 * Root navigation host with a bottom navigation bar.
 */
@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                screens.forEach { screen ->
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
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Monitor.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(Screen.Monitor.route) { MonitorScreen() }
            composable(Screen.Stats.route)   { StatsScreen() }
        }
    }
}
