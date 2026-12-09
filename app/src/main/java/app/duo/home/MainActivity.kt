package app.duo.home

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.ui.AppViewModel
import app.duo.home.ui.navigation.DuoNavGraph
import app.duo.home.ui.theme.DuoTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Единственная Activity Duo.
 *
 * В манифесте у неё четыре `activity-alias` (Light/Dark/Nothing/Cozy) — поэтому
 * пользователь запускает приложение с любой из четырёх иконок, а внутри это всегда
 * один и тот же код. Смена иконки не перезапускает приложение и не теряет состояние.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Сплэш-экран: тёплый фон + иконка дома, как на рабочем столе.
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Splash висит ровно до первого кадра Compose — без искусственных задержек.
        var ready = false
        splash.setKeepOnScreenCondition { !ready }

        setContent {
            val appViewModel: AppViewModel = hiltViewModel()
            val appearance by appViewModel.appearance.collectAsStateWithLifecycle()
            val view = LocalView.current

            // Иконки в статусбаре должны быть контрастны теме — иначе на AMOLED белый текст пропадает.
            androidx.compose.runtime.LaunchedEffect(appearance.themeMode, appearance.nothingMode) {
                val window = (view.context as? ComponentActivity)?.window ?: return@LaunchedEffect
                val dark = appearance.nothingMode ||
                    appearance.themeMode == app.duo.home.domain.model.DuoThemeMode.DARK ||
                    appearance.themeMode == app.duo.home.domain.model.DuoThemeMode.AMOLED
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }

            DuoTheme(appearance = appearance) {
                DuoNavGraph(appViewModel = appViewModel)
                ready = true
            }
        }
    }

    /** Deep links из пушей: `duo://parcel/{id}`, `duo://task/{id}` (появятся в своих фазах). */
    fun deepLink(): Uri? = intent?.data
}
