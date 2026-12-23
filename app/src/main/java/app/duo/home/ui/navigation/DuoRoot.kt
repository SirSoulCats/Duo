package app.duo.home.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.duo.home.Gate
import app.duo.home.MainViewModel
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.LoadingState
import app.duo.home.ui.auth.AuthScreen
import app.duo.home.ui.home.HomeShell
import app.duo.home.ui.pairing.CelebrationOverlay
import app.duo.home.ui.pairing.NewDeviceDialog
import app.duo.home.ui.pairing.PairingScreen
import app.duo.home.ui.pairing.QrScannerScreen
import app.duo.home.ui.profile.ProfileScreen
import app.duo.home.ui.profile.ProfileSetupScreen
import app.duo.home.ui.settings.AppearanceScreen
import app.duo.home.ui.settings.PermissionsScreen
import kotlinx.serialization.Serializable

// ---- Маршруты (type-safe Navigation Compose) ----
@Serializable object HomeRoute
@Serializable object AppearanceRoute
@Serializable object ProfileRoute
@Serializable object PermissionsRoute
@Serializable object CareRoute
@Serializable object BackupRoute
@Serializable object GlyphRoute
@Serializable object TagsRoute
@Serializable object PairingRoute
@Serializable object QrScannerRoute

/**
 * Корень приложения. «Ворота» (вход → профиль → пара → дом) переключаются данными из [MainViewModel],
 * внутри ворот «Дом» и «Пара» работают свои NavHost-ы.
 */
@Composable
fun DuoRoot(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingJoin by viewModel.pendingJoin.collectAsStateWithLifecycle()
    val pendingTab by viewModel.pendingTab.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = state.gate,
            transitionSpec = {
                (fadeIn(tween(350)) + scaleIn(initialScale = 0.97f, animationSpec = tween(350)))
                    .togetherWith(fadeOut(tween(250)))
            },
            label = "gate",
        ) { gate ->
            when (gate) {
                Gate.LOADING -> DuoScreenContainer(kind = BackgroundKind.PLAIN) { LoadingState(message = "Открываем дверь…") }
                Gate.AUTH -> AuthScreen()
                Gate.PROFILE_SETUP -> ProfileSetupScreen()
                Gate.PAIRING -> PairingNavHost(
                    pendingJoin = pendingJoin,
                    onPendingJoinConsumed = viewModel::consumePendingJoin,
                )
                Gate.HOME -> HomeNavHost(pendingTab = pendingTab, onPendingTabConsumed = viewModel::consumePendingTab)
            }
        }

        state.newDeviceDialog?.let { registration ->
            NewDeviceDialog(
                name = registration.member.displayName,
                deviceName = registration.device.name,
                onMakePrimary = { viewModel.onNewDeviceChoice(makePrimary = true) },
                onKeepSecondary = { viewModel.onNewDeviceChoice(makePrimary = false) },
            )
        }

        if (state.celebrate) {
            CelebrationOverlay(
                partnerName = state.partner?.displayName,
                onFinished = viewModel::onCelebrationFinished,
            )
        }
    }
}

@Composable
private fun PairingNavHost(
    pendingJoin: app.duo.home.core.util.InviteCodes.JoinPayload?,
    onPendingJoinConsumed: () -> Unit,
) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = PairingRoute,
        enterTransition = { slideInHorizontally(tween(300)) { it / 4 } + fadeIn(tween(300)) },
        exitTransition = { fadeOut(tween(200)) },
        popEnterTransition = { fadeIn(tween(300)) },
        popExitTransition = { slideOutHorizontally(tween(300)) { it / 4 } + fadeOut(tween(200)) },
    ) {
        composable<PairingRoute> {
            PairingScreen(
                pendingJoin = pendingJoin,
                onPendingJoinConsumed = onPendingJoinConsumed,
                onScanQr = { navController.navigate(QrScannerRoute) },
                scannedPayload = it.savedStateHandle.get<String>(KEY_SCANNED_PAYLOAD),
                onScannedConsumed = { it.savedStateHandle.remove<String>(KEY_SCANNED_PAYLOAD) },
            )
        }
        composable<QrScannerRoute> {
            QrScannerScreen(
                onResult = { raw ->
                    navController.previousBackStackEntry?.savedStateHandle?.set(KEY_SCANNED_PAYLOAD, raw)
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() },
            )
        }
    }
}

@Composable
private fun HomeNavHost(pendingTab: String?, onPendingTabConsumed: () -> Unit) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        enterTransition = { slideInHorizontally(tween(300)) { it / 4 } + fadeIn(tween(300)) },
        exitTransition = { fadeOut(tween(200)) },
        popEnterTransition = { fadeIn(tween(300)) },
        popExitTransition = { slideOutHorizontally(tween(300)) { it / 4 } + fadeOut(tween(200)) },
    ) {
        composable<HomeRoute> {
            HomeShell(
                pendingTab = pendingTab,
                onPendingTabConsumed = onPendingTabConsumed,
                onOpenProfile = { navController.navigate(ProfileRoute) },
                onOpenAppearance = { navController.navigate(AppearanceRoute) },
                onOpenPermissions = { navController.navigate(PermissionsRoute) },
                onOpenCare = { navController.navigate(CareRoute) },
                onOpenBackup = { navController.navigate(BackupRoute) },
                onOpenGlyph = { navController.navigate(GlyphRoute) },
                onOpenTags = { navController.navigate(TagsRoute) },
            )
        }
        composable<AppearanceRoute> { AppearanceScreen(onBack = { navController.popBackStack() }) }
        composable<ProfileRoute> { ProfileScreen(onBack = { navController.popBackStack() }) }
        composable<PermissionsRoute> { PermissionsScreen(onBack = { navController.popBackStack() }) }
        composable<CareRoute> { app.duo.home.ui.settings.CareSettingsScreen(onBack = { navController.popBackStack() }) }
        composable<BackupRoute> { app.duo.home.ui.settings.BackupUpdateScreen(onBack = { navController.popBackStack() }) }
        composable<GlyphRoute> { app.duo.home.ui.settings.GlyphSettingsScreen(onBack = { navController.popBackStack() }) }
        composable<TagsRoute> { app.duo.home.ui.settings.TagsCategoriesScreen(onBack = { navController.popBackStack() }) }
    }
}

private const val KEY_SCANNED_PAYLOAD = "scanned_payload"
