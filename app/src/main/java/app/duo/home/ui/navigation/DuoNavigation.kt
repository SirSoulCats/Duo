package app.duo.home.ui.navigation

import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.duo.home.ui.AppViewModel
import app.duo.home.ui.screens.appearance.AppearanceScreen
import app.duo.home.ui.screens.devices.DevicesScreen
import app.duo.home.ui.screens.permissions.PermissionsScreen
import app.duo.home.ui.screens.settings.SettingsScreen
import app.duo.home.ui.screens.today.TodayScreen
import app.duo.home.ui.theme.DuoTheme
import app.duo.home.ui.theme.DuoWorld

/** Маршруты Duo. Строки, чтобы не плодить сериализацию ради двух экранов. */
object DuoRoutes {
    const val TODAY = "today"
    const val SETTINGS = "settings"
    const val APPEARANCE = "settings/appearance"
    const val DEVICES = "settings/devices"
    const val PERMISSIONS = "settings/permissions"
}

private data class BottomDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val bottomDestinations = listOf(
    BottomDestination(DuoRoutes.TODAY, "Сегодня", Icons.Rounded.Home),
    BottomDestination(DuoRoutes.SETTINGS, "Настройки", Icons.Rounded.Settings),
)

/**
 * Корень навигации: нижняя панель с двумя «настоящими» разделами Фазы 0
 * (Сегодня и Настройки) и вложенными экранами оформления, иконок и устройств.
 *
 * Переходы: мягкая пружина в Cozy, быстрый слайд в Nothing — скорость сама
 * сообщает, в каком мире мы находимся.
 */
@Composable
fun DuoNavGraph(
    appViewModel: AppViewModel,
    navController: NavHostController = rememberNavController(),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route.orEmpty()
    val world = DuoTheme.extended.world

    LaunchedEffect(Unit) {
        appViewModel.messages.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (bottomDestinations.any { it.route == currentRoute }) {
                NavigationBar(
                    containerColor = when (world) {
                        DuoWorld.NOTHING -> MaterialTheme.colorScheme.surface
                        DuoWorld.COZY -> MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    tonalElevation = 0.dp,
                ) {
                    bottomDestinations.forEach { destination ->
                        val selected = currentRoute == destination.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    navController.navigate(destination.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = {
                                Text(
                                    if (world == DuoWorld.NOTHING) destination.label.uppercase()
                                    else destination.label,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                indicatorColor = if (world == DuoWorld.NOTHING) {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = DuoRoutes.TODAY,
            modifier = Modifier.padding(padding),
            enterTransition = {
                if (world == DuoWorld.NOTHING) {
                    slideInHorizontally(initialOffsetX = { it / 6 }) + fadeIn()
                } else {
                    fadeIn(animationSpec = spring(stiffness = 220f))
                }
            },
            exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() },
            popExitTransition = {
                if (world == DuoWorld.NOTHING) {
                    slideOutHorizontally(targetOffsetX = { it / 6 }) + fadeOut()
                } else {
                    fadeOut(animationSpec = spring(stiffness = 220f))
                }
            },
        ) {
            composable(DuoRoutes.TODAY) {
                TodayScreen(
                    appViewModel = appViewModel,
                    onOpenSettings = { navController.navigate(DuoRoutes.SETTINGS) },
                )
            }
            composable(DuoRoutes.SETTINGS) {
                SettingsScreen(
                    appViewModel = appViewModel,
                    onOpenAppearance = { navController.navigate(DuoRoutes.APPEARANCE) },
                    onOpenDevices = { navController.navigate(DuoRoutes.DEVICES) },
                    onOpenPermissions = { navController.navigate(DuoRoutes.PERMISSIONS) },
                )
            }
            composable(DuoRoutes.APPEARANCE) {
                AppearanceScreen(appViewModel = appViewModel, onBack = { navController.popBackStack() })
            }
            composable(DuoRoutes.DEVICES) {
                DevicesScreen(onBack = { navController.popBackStack() })
            }
            composable(DuoRoutes.PERMISSIONS) {
                PermissionsScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
