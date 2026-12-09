package app.duo.home.presentation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.duo.home.core.design.BackgroundMotif
import app.duo.home.core.nav.DuoBottomBar
import app.duo.home.core.nav.DuoRoutes
import app.duo.home.core.nav.TopLevelDestination
import app.duo.home.core.theme.DuoTheme
import app.duo.home.domain.model.AppearanceSettings
import app.duo.home.presentation.appearance.AppearanceScreen
import app.duo.home.presentation.appearance.AppearanceViewModel
import app.duo.home.presentation.auth.AuthErrorMessage
import app.duo.home.presentation.auth.AuthFormScreen
import app.duo.home.presentation.auth.AuthViewModel
import app.duo.home.presentation.auth.FamilySetupScreen
import app.duo.home.presentation.auth.FamilySetupViewModel
import app.duo.home.presentation.auth.WelcomeScreen
import app.duo.home.presentation.common.DuoBootSplash
import app.duo.home.presentation.common.SoonScreen
import app.duo.home.presentation.devices.DevicesScreen
import app.duo.home.presentation.home.HomeScreen
import app.duo.home.presentation.settings.SettingsScreen

/**
 * Корень приложения: тема → сессия → нужный экран.
 * Здесь же живёт синхронизация иконки рабочего стола с выбранной темой.
 */
@Composable
fun AppRoot(
    sessionViewModel: SessionViewModel = hiltViewModel(),
    appearanceViewModel: AppearanceViewModel = hiltViewModel(),
    authViewModel: AuthViewModel = hiltViewModel(),
    familySetupViewModel: FamilySetupViewModel = hiltViewModel()
) {
    val appearanceState by appearanceViewModel.settings.collectAsStateWithLifecycle()
    val session by sessionViewModel.state.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()

    val fallbackSettings = remember { AppearanceSettings() }
    val settings = appearanceState ?: fallbackSettings

    LaunchedEffect(appearanceState, systemDark) {
        appearanceState?.let { appearanceViewModel.syncLauncherIcon(it, systemDark) }
    }

    DuoTheme(appearance = settings, systemDark = systemDark) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            if (appearanceState == null) {
                DuoBootSplash()
            } else {
                when (val current = session) {
                    SessionState.Loading -> DuoBootSplash()

                    SessionState.SignedOut -> AuthFlow(authViewModel = authViewModel)

                    is SessionState.NeedsFamily -> FamilySetupScreen(
                        userUid = current.user.uid,
                        displayName = current.user.displayName
                            ?: current.user.email
                            ?: "Дорогой человек",
                        viewModel = familySetupViewModel,
                        onSignOut = { authViewModel.signOut() }
                    )

                    is SessionState.Ready -> MainContent(
                        session = current,
                        settings = settings,
                        appearanceViewModel = appearanceViewModel,
                        onSignOut = { authViewModel.signOut() }
                    )

                    is SessionState.Failure -> AuthErrorMessage(
                        message = current.message,
                        onRetry = { authViewModel.signOut() }
                    )
                }
            }
        }
    }
}

private enum class AuthStep { WELCOME, SIGN_IN, SIGN_UP }

@Composable
private fun AuthFlow(authViewModel: AuthViewModel) {
    var step by rememberSaveable { mutableStateOf(AuthStep.WELCOME) }

    AnimatedContent(
        targetState = step,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "auth-flow"
    ) { current ->
        when (current) {
            AuthStep.WELCOME -> WelcomeScreen(
                onSignIn = {
                    authViewModel.clearError()
                    step = AuthStep.SIGN_IN
                },
                onSignUp = {
                    authViewModel.clearError()
                    step = AuthStep.SIGN_UP
                }
            )

            AuthStep.SIGN_IN -> AuthFormScreen(
                isSignUp = false,
                viewModel = authViewModel,
                onBack = { step = AuthStep.WELCOME },
                onSwitchMode = { step = AuthStep.SIGN_UP }
            )

            AuthStep.SIGN_UP -> AuthFormScreen(
                isSignUp = true,
                viewModel = authViewModel,
                onBack = { step = AuthStep.WELCOME },
                onSwitchMode = { step = AuthStep.SIGN_IN }
            )
        }
    }
}

@Composable
private fun MainContent(
    session: SessionState.Ready,
    settings: AppearanceSettings,
    appearanceViewModel: AppearanceViewModel,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val topLevelRoutes = TopLevelDestination.entries.map { it.route }

    val bottomBar: @Composable () -> Unit = {
        if (currentRoute in topLevelRoutes) {
            DuoBottomBar(currentRoute = currentRoute) { destination ->
                navController.navigate(destination.route) {
                    popUpTo(TopLevelDestination.TODAY.route) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = TopLevelDestination.TODAY.route
    ) {
        composable(TopLevelDestination.TODAY.route) {
            HomeScreen(
                session = session,
                settings = settings,
                bottomBar = bottomBar,
                onOpenSettings = { navController.navigate(DuoRoutes.SETTINGS) },
                onOpenAppearance = { navController.navigate(DuoRoutes.APPEARANCE) },
                onOpenDevices = { navController.navigate(DuoRoutes.DEVICES) },
                onOpenSection = { route -> navController.navigate(route) }
            )
        }

        composable(TopLevelDestination.TASKS.route) {
            SoonScreen(
                title = "Дела",
                phase = "2",
                description = "Приоритеты, теги, подзадачи, ротация «чья очередь», вежливый «подпихнуть» и автозапись в Google Calendar.",
                motif = BackgroundMotif.TASKS,
                bottomBar = bottomBar,
                onBack = { navController.popBackStack() }
            )
        }

        composable(TopLevelDestination.SHOPPING.route) {
            SoonScreen(
                title = "Покупки",
                phase = "3",
                description = "Realtime-список с сортировкой по отделам, режим «В магазине» и холодильник с плашкой «Съешь меня скоро».",
                motif = BackgroundMotif.KITCHEN,
                bottomBar = bottomBar,
                onBack = { navController.popBackStack() }
            )
        }

        composable(TopLevelDestination.RECIPES.route) {
            SoonScreen(
                title = "Ужин",
                phase = "4",
                description = "Рецепты по ссылке, масштабирование порций, таймеры из шагов и план меню на неделю.",
                motif = BackgroundMotif.KITCHEN,
                bottomBar = bottomBar,
                onBack = { navController.popBackStack() }
            )
        }

        composable(TopLevelDestination.FINANCE.route) {
            SoonScreen(
                title = "Деньги",
                phase = "5",
                description = "Расходы 50/50, сканер QR чеков ФНС, повторяющиеся платежи и показания счётчиков.",
                motif = BackgroundMotif.FINANCE,
                bottomBar = bottomBar,
                onBack = { navController.popBackStack() }
            )
        }

        composable(DuoRoutes.SETTINGS) {
            SettingsScreen(
                session = session,
                onBack = { navController.popBackStack() },
                onOpenAppearance = { navController.navigate(DuoRoutes.APPEARANCE) },
                onOpenDevices = { navController.navigate(DuoRoutes.DEVICES) },
                onSignOut = onSignOut
            )
        }

        composable(DuoRoutes.APPEARANCE) {
            AppearanceScreen(
                settings = settings,
                viewModel = appearanceViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        composable(DuoRoutes.DEVICES) {
            DevicesScreen(
                session = session,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
