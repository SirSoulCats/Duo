package app.duo.home

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.input.VolumeKeys
import app.duo.home.core.theme.DuoTheme
import app.duo.home.ui.BrandSplash
import app.duo.home.ui.CrashReportDialog
import app.duo.home.ui.navigation.DuoRoot
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
/**
 * Единственная Activity приложения. Наследует [FragmentActivity] (а не ComponentActivity) ради
 * `BiometricPrompt` — биометрического сейфа раздела «Документы».
 */
class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        splash.setKeepOnScreenCondition { viewModel.settings.value == null }
        handleIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val current = settings ?: return@setContent
            val systemDark = isSystemInDarkTheme()

            LaunchedEffect(current.themeMode, current.nothingMode, current.iconMode, current.manualIcon, current.animalTheme, systemDark) {
                viewModel.syncAppIcon(systemDark)
            }

            DuoTheme(settings = current) {
                DuoRoot(viewModel = viewModel)
                BrandSplash(icon = viewModel.currentIcon(current, systemDark))
                CrashReportDialog()
            }
        }
    }

    /**
     * Смена alias-а иконки завершает текущую задачу (система «убирает» activity выключенного компонента),
     * поэтому применяем её только когда экран уже скрыт — пользователь ничего не заметит.
     */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            viewModel.applyPendingIcon()
            viewModel.refreshWidget()
        }
    }

    /**
     * Физические кнопки громкости: пока открыт «Режим готовки (без рук)», он перехватывает их через
     * [VolumeKeys] и листает шаги (вниз — следующий, вверх — предыдущий). В остальное время — системная громкость.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (VolumeKeys.onKeyDown(keyCode, event?.repeatCount ?: 0)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (VolumeKeys.consumes(keyCode)) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        // Плитка шторки попросила включить VPN — экран «VPN» увидит флаг и пройдёт диалог согласия
        if (intent.getBooleanExtra(EXTRA_START_VPN, false)) {
            app.duo.home.vpn.VpnRuntime.requestStart()
        }
        val raw = intent.dataString ?: intent.getStringExtra(EXTRA_DEEP_LINK)
        viewModel.onDeepLink(raw)
    }

    companion object {
        const val EXTRA_DEEP_LINK = "app.duo.home.extra.DEEP_LINK"
        const val EXTRA_START_VPN = "app.duo.home.extra.START_VPN"
    }
}
