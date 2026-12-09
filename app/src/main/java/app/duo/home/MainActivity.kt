package app.duo.home

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.icon.AppIconManager
import app.duo.home.core.theme.DuoTheme
import app.duo.home.presentation.DuoAppRoot
import app.duo.home.presentation.settings.SettingsViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val viewModel: SettingsViewModel = hiltViewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()

            // Авто-смена иконки при старте, если выбран режим «Автоматически»
            androidx.compose.runtime.LaunchedEffect(systemDark, settings.iconMode) {
                viewModel.updateSystemDark(systemDark)
                if (settings.iconMode == app.duo.home.domain.model.IconMode.AUTO) {
                    AppIconManager.apply(
                        this@MainActivity,
                        AppIconManager.activeIcon(viewModel.settings.value, systemDark),
                    )
                }
            }

            DuoTheme(settings = settings) {
                DuoAppRoot(settingsViewModel = viewModel)
            }
        }
    }
}
