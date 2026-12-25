package app.duo.home

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.duo.home.core.effects.DuoEdgeGlowOverlay
import app.duo.home.core.effects.EdgeGlowBus
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.input.VolumeKeys
import app.duo.home.core.nothing.DuoGlyphManager
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.preferences.NotificationPreferences
import app.duo.home.quick.QuickAction
import app.duo.home.quick.QuickActionActivity
import app.duo.home.ui.BrandSplash
import app.duo.home.ui.CrashReportDialog
import app.duo.home.ui.navigation.DuoRoot
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
/**
 * Единственная Activity приложения. Наследует [FragmentActivity] (а не ComponentActivity) ради
 * `BiometricPrompt` — биометрического сейфа раздела «Документы».
 */
class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels()

    @Inject lateinit var notificationPrefs: NotificationPreferences
    @Inject lateinit var haptics: DuoHaptics

    private val handler = Handler(Looper.getMainLooper())
    private var volumeHold: Runnable? = null
    @Volatile private var volumeSuppress = false
    @Volatile private var volumeQuickAddEnabled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        splash.setKeepOnScreenCondition { viewModel.settings.value == null }
        handleIntent(intent)

        // Glyph SDK (Nothing Phone): менеджер инициализируется один раз; тумблер — из настроек.
        DuoGlyphManager.init(this)

        // «Долгое зажатие громкости → быстрая шторка Duo» (настраивается в «Уведомления и забота»).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                notificationPrefs.settings.collect {
                    volumeQuickAddEnabled = it.volumeLongPressQuickAdd
                    DuoGlyphManager.enabled = it.glyphEnabled
                    // Выключили глифы (в т.ч. с другого экрана) — гасим горящее кольцо.
                    if (!it.glyphEnabled) DuoGlyphManager.turnOffAll()
                }
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val current = settings ?: return@setContent
            val systemDark = isSystemInDarkTheme()

            LaunchedEffect(current.themeMode, current.nothingMode, current.iconMode, current.manualIcon, current.animalTheme, systemDark) {
                viewModel.syncAppIcon(systemDark)
            }

            // RESEARCH §4 (23.12): TTFD-маркер reportFullyDrawn — без него витрины считают
            // только TTID и ленивый контент не попадает в Baseline Profile. Ждём первые кадры
            // и конец заставки BrandSplash (700 мс + выход 450 мс), чтобы маркер совпал с
            // моментом, когда контент реально виден.
            LaunchedEffect(Unit) {
                withFrameNanos { }
                withFrameNanos { }
                delay(1_200)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) reportFullyDrawn()
            }

            DuoTheme(settings = current) {
                Box(Modifier.fillMaxSize()) {
                    DuoRoot(viewModel = viewModel)
                    BrandSplash(icon = viewModel.currentIcon(current, systemDark))
                    CrashReportDialog()
                    // Световая волна по краям экрана («❤️ Обнимашки» / новый рисунок).
                    DuoEdgeGlowOverlay()
                }
            }
        }

        // Синхронно со свечением: тактильный стук сердца + Glyph-импульс (только Nothing Phone).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                EdgeGlowBus.events.collect {
                    haptics.heartbeat()
                    DuoGlyphManager.playHeartbeatGlyph()
                }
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
     * [VolumeKeys] и листает шаги (вниз — следующий, вверх — предыдущий). В остальное время —
     * системная громкость; если включено «долгое зажатие → Duo», удержание ≥ 600 мс открывает
     * быструю шторку (короткое нажатие продолжает регулировать громкость как обычно).
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (VolumeKeys.onKeyDown(keyCode, event?.repeatCount ?: 0)) return true
        if (isVolumeKey(keyCode)) {
            if (event?.repeatCount == 0 && volumeQuickAddEnabled && volumeHold == null) {
                volumeSuppress = false
                val hold = Runnable {
                    volumeHold = null
                    volumeSuppress = true
                    haptics.tap()
                    runCatching {
                        startActivity(
                            Intent(this, QuickActionActivity::class.java)
                                .putExtra(QuickActionActivity.EXTRA_ACTION, QuickAction.QUICK_ADD.id)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
                volumeHold = hold
                handler.postDelayed(hold, LONG_PRESS_MS)
                return false // первый шаг громкости — системе (короткое нажатие работает как обычно)
            }
            if (volumeSuppress) return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (VolumeKeys.consumes(keyCode)) return true
        if (isVolumeKey(keyCode)) {
            volumeHold?.let { handler.removeCallbacks(it) }
            volumeHold = null
            if (volumeSuppress) {
                volumeSuppress = false
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun isVolumeKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        // duo://join?… (QR сопряжения) и duo://widget_nav/{route} (кнопки виджета 2.0).
        val raw = intent.dataString ?: intent.getStringExtra(EXTRA_DEEP_LINK)
        viewModel.onDeepLink(raw)
    }

    companion object {
        const val EXTRA_DEEP_LINK = "app.duo.home.extra.DEEP_LINK"
        private const val LONG_PRESS_MS = 600L
    }
}
