package app.duo.home.presentation.main

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.duo.home.core.common.AppIconManager
import app.duo.home.core.datastore.DuoPreferences
import app.duo.home.core.datastore.PreferencesRepository
import app.duo.home.core.theme.DuoTheme
import app.duo.home.presentation.auth.AuthViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    @Inject
    lateinit var appIconManager: AppIconManager

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestNotificationPermission()
        observeIconChoice()
        lifecycleScope.launch { preferencesRepository.ensureDeviceIdentity() }

        window.isNavigationBarContrastEnforced = false

        setContent {
            val prefsState = preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = DuoPreferences()
            )
            val current = prefsState.value

            val authViewModel: AuthViewModel = hiltViewModel()
            val authState by authViewModel.uiState.collectAsStateWithLifecycle()
            val formState by authViewModel.formState.collectAsStateWithLifecycle()

            DuoTheme(
                themeMode = current.themeMode,
                preset = current.preset,
                customSeed = current.customSeedArgb?.let { Color(it) },
                nothingOsMode = current.nothingOsMode,
                useDynamicColor = current.useDynamicColor
            ) {
                DuoRoot(
                    prefs = current,
                    authState = authState,
                    formState = formState,
                    authViewModel = authViewModel,
                    callbacks = DuoCallbacks(
                        onSignIn = authViewModel::signIn,
                        onSignUp = authViewModel::signUp,
                        onJoinFamily = authViewModel::joinFamily,
                        onSignOut = authViewModel::signOut,
                        onClearError = authViewModel::clearError,
                        onThemeModeChange = preferencesRepository::setThemeMode,
                        onPresetChange = preferencesRepository::setPreset,
                        onCustomSeedChange = preferencesRepository::setCustomSeed,
                        onNothingModeChange = preferencesRepository::setNothingMode,
                        onDynamicColorChange = preferencesRepository::setDynamicColor,
                        onIconChoiceChange = preferencesRepository::setIconChoice,
                        onBackgroundsEnabledChange = preferencesRepository::setBackgroundsEnabled,
                        onBackgroundOpacityChange = preferencesRepository::setBackgroundOpacity,
                        onPrimaryDeviceChange = preferencesRepository::setPrimaryStatusDevice
                    )
                )
            }
        }
    }

    /** Иконка на рабочем столе всегда соответствует выбранному режиму и теме. */
    private fun observeIconChoice() {
        lifecycleScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                appIconManager.apply(
                    choice = prefs.iconChoice,
                    themeMode = prefs.themeMode,
                    nothingMode = prefs.nothingOsMode,
                    systemDark = isSystemDark()
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Системная тема могла смениться, пока приложение было в фоне.
        lifecycleScope.launch {
            val prefs = preferencesRepository.preferences.first()
            appIconManager.apply(
                choice = prefs.iconChoice,
                themeMode = prefs.themeMode,
                nothingMode = prefs.nothingOsMode,
                systemDark = isSystemDark()
            )
        }
    }

    private fun isSystemDark(): Boolean {
        val mode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
