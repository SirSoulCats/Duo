package app.duo.home.presentation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.duo.home.presentation.home.HomeScreen
import app.duo.home.presentation.settings.AccountScreen
import app.duo.home.presentation.settings.AppearanceScreen
import app.duo.home.presentation.settings.AppIconScreen
import app.duo.home.presentation.settings.DevicesScreen
import app.duo.home.presentation.settings.SettingsHomeScreen
import app.duo.home.presentation.settings.SettingsViewModel

object DuoDestinations {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val APPEARANCE = "settings/appearance"
    const val ICON = "settings/icon"
    const val DEVICES = "settings/devices"
    const val ACCOUNT = "settings/account"

    val topLevel = setOf(HOME, SETTINGS)
}

private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

private val bottomTabs = listOf(
    BottomTab(DuoDestinations.HOME, "Главная", Icons.Filled.Home),
    BottomTab(DuoDestinations.SETTINGS, "Настройки", Icons.Filled.Settings),
)

/** Корень приложения: Scaffold + BottomBar + NavHost с плавными переходами. */
@Composable
fun DuoAppRoot(settingsViewModel: SettingsViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            if (currentRoute in DuoDestinations.topLevel) {
                DuoBottomBar(currentRoute = currentRoute, navController = navController)
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = DuoDestinations.HOME,
            modifier = Modifier.padding(padding),
        ) {
            composable(DuoDestinations.HOME) {
                HomeScreen(
                    settingsViewModel = settingsViewModel,
                    onOpenSettings = { navController.navigate(DuoDestinations.SETTINGS) },
                    onOpenAppearance = { navController.navigate(DuoDestinations.APPEARANCE) },
                    onOpenIcon = { navController.navigate(DuoDestinations.ICON) },
                    onOpenAccount = { navController.navigate(DuoDestinations.ACCOUNT) },
                )
            }
            composable(DuoDestinations.SETTINGS) {
                SettingsHomeScreen(
                    onOpenAppearance = { navController.navigate(DuoDestinations.APPEARANCE) },
                    onOpenIcon = { navController.navigate(DuoDestinations.ICON) },
                    onOpenDevices = { navController.navigate(DuoDestinations.DEVICES) },
                    onOpenAccount = { navController.navigate(DuoDestinations.ACCOUNT) },
                )
            }
            composable(DuoDestinations.APPEARANCE) {
                AppearanceScreen(
                    viewModel = settingsViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(DuoDestinations.ICON) {
                AppIconScreen(
                    viewModel = settingsViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(DuoDestinations.DEVICES) {
                DevicesScreen(onBack = { navController.popBackStack() })
            }
            composable(DuoDestinations.ACCOUNT) {
                AccountScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

@Composable
private fun DuoBottomBar(currentRoute: String?, navController: NavHostController) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        bottomTabs.forEach { tab ->
            NavigationBarItem(
                selected = currentRoute == tab.route,
                onClick = {
                    if (currentRoute != tab.route) {
                        navController.navigate(tab.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label) },
            )
        }
    }
}
