package app.duo.home.presentation.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.duo.home.core.datastore.AppIconChoice
import app.duo.home.core.datastore.DuoPreferences
import app.duo.home.core.theme.CozyPreset
import app.duo.home.core.theme.ThemeMode
import app.duo.home.presentation.auth.AuthFormState
import app.duo.home.presentation.auth.AuthScreen
import app.duo.home.presentation.auth.AuthUiState
import app.duo.home.presentation.auth.AuthViewModel
import app.duo.home.presentation.components.DuoLoadingState
import app.duo.home.presentation.home.HomeScreen
import app.duo.home.presentation.settings.AppearanceScreen
import app.duo.home.presentation.settings.DevicesScreen
import app.duo.home.presentation.settings.IconsScreen
import app.duo.home.presentation.settings.PermissionsScreen
import app.duo.home.presentation.settings.SettingsScreen

/** Все действия, которые экраны могут вызвать в корне приложения. */
data class DuoCallbacks(
    val onSignIn: (String, String) -> Unit,
    val onSignUp: (String, String, String, String, Boolean) -> Unit,
    val onJoinFamily: (String, String, Boolean) -> Unit,
    val onSignOut: () -> Unit,
    val onClearError: () -> Unit,
    val onThemeModeChange: suspend (ThemeMode) -> Unit,
    val onPresetChange: suspend (CozyPreset) -> Unit,
    val onCustomSeedChange: suspend (Int?) -> Unit,
    val onNothingModeChange: suspend (Boolean) -> Unit,
    val onDynamicColorChange: suspend (Boolean) -> Unit,
    val onIconChoiceChange: suspend (AppIconChoice) -> Unit,
    val onBackgroundsEnabledChange: suspend (Boolean) -> Unit,
    val onBackgroundOpacityChange: suspend (Float) -> Unit,
    val onPrimaryDeviceChange: suspend (Boolean) -> Unit
)

/** Корень: проверка авторизации → вход/регистрация → основное приложение. */
@Composable
fun DuoRoot(
    prefs: DuoPreferences,
    authState: AuthUiState,
    formState: AuthFormState,
    callbacks: DuoCallbacks,
    authViewModel: AuthViewModel
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        AnimatedContent(
            targetState = when (authState.signedIn) {
                null -> "loading"
                false -> "auth"
                true -> "app"
            },
            transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(220)) },
            label = "root"
        ) { screen ->
            when (screen) {
                "loading" -> DuoLoadingState()
                "auth" -> AuthScreen(
                    prefs = prefs,
                    state = formState,
                    onSignIn = callbacks.onSignIn,
                    onSignUp = callbacks.onSignUp,
                    onJoinFamily = callbacks.onJoinFamily,
                    onToggleMode = authViewModel::toggleMode,
                    onClearError = callbacks.onClearError
                )
                else -> MainScaffold(
                    prefs = prefs,
                    authState = authState,
                    callbacks = callbacks
                )
            }
        }
    }
}

@Composable
private fun MainScaffold(
    prefs: DuoPreferences,
    authState: AuthUiState,
    callbacks: DuoCallbacks
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = currentRoute == DuoDestinations.TODAY ||
        currentRoute == DuoDestinations.SETTINGS

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                DuoBottomBar(
                    currentRoute = currentRoute,
                    nothingMode = prefs.nothingOsMode,
                    onNavigate = { route ->
                        navController.navigate(route) {
                            popUpTo(DuoDestinations.TODAY) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            NavHost(
                navController = navController,
                startDestination = DuoDestinations.TODAY
            ) {
                composable(DuoDestinations.TODAY) {
                    HomeScreen(
                        prefs = prefs,
                        authState = authState,
                        onOpenSettings = { navController.navigate(DuoDestinations.SETTINGS) }
                    )
                }
                composable(DuoDestinations.SETTINGS) {
                    SettingsScreen(
                        prefs = prefs,
                        authState = authState,
                        onOpenAppearance = { navController.navigate(DuoDestinations.APPEARANCE) },
                        onOpenIcons = { navController.navigate(DuoDestinations.ICONS) },
                        onOpenDevices = { navController.navigate(DuoDestinations.DEVICES) },
                        onOpenPermissions = { navController.navigate(DuoDestinations.PERMISSIONS) },
                        onSignOut = callbacks.onSignOut
                    )
                }
                composable(DuoDestinations.APPEARANCE) {
                    AppearanceScreen(
                        prefs = prefs,
                        onBack = { navController.popBackStack() },
                        onThemeModeChange = callbacks.onThemeModeChange,
                        onPresetChange = callbacks.onPresetChange,
                        onCustomSeedChange = callbacks.onCustomSeedChange,
                        onNothingModeChange = callbacks.onNothingModeChange,
                        onDynamicColorChange = callbacks.onDynamicColorChange,
                        onBackgroundsEnabledChange = callbacks.onBackgroundsEnabledChange,
                        onBackgroundOpacityChange = callbacks.onBackgroundOpacityChange
                    )
                }
                composable(DuoDestinations.ICONS) {
                    IconsScreen(
                        prefs = prefs,
                        onBack = { navController.popBackStack() },
                        onIconChoiceChange = callbacks.onIconChoiceChange
                    )
                }
                composable(DuoDestinations.DEVICES) {
                    DevicesScreen(
                        prefs = prefs,
                        onBack = { navController.popBackStack() },
                        onPrimaryDeviceChange = callbacks.onPrimaryDeviceChange
                    )
                }
                composable(DuoDestinations.PERMISSIONS) {
                    PermissionsScreen(
                        prefs = prefs,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
