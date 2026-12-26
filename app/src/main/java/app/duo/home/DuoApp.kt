package app.duo.home

import android.app.Application
import android.os.Build
import android.os.StrictMode
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration as WorkConfiguration
import app.duo.home.core.theme.CozyPalette
import app.duo.home.core.util.CrashReporter
import app.duo.home.core.util.CacheClearGuard
import app.duo.home.core.theme.ThemeMode
import app.duo.home.data.preferences.AppearancePreferences
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.sync.DeviceHeartbeatWorker
import app.duo.home.sync.NotificationPollWorker
import app.duo.home.sync.NudgeWatcher
import app.duo.home.sync.PaymentReminderWatcher
import app.duo.home.sync.PokeWatcher
import app.duo.home.sync.StatusWatcher
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class DuoApp : Application(), WorkConfiguration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var appearance: AppearancePreferences
    @Inject lateinit var localState: LocalStatePreferences
    @Inject lateinit var pokeWatcher: PokeWatcher
    @Inject lateinit var nudgeWatcher: NudgeWatcher
    @Inject lateinit var paymentReminderWatcher: PaymentReminderWatcher
    @Inject lateinit var statusWatcher: StatusWatcher

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: WorkConfiguration
        get() = WorkConfiguration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        // До super.onCreate(): Hilt ещё ничего не создал, Firestore не запущен — можно безопасно всё почистить.
        CacheClearGuard.runIfNeeded(this)
        // RESEARCH §4 (23.12): StrictMode в debug-сборке — видим диски/сеть на главном потоке.
        // Только penaltyLog (лог в logcat), в release не ставится; включаем до super, чтобы
        // поймать и инициализацию Hilt/Firestore.
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build(),
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectLeakedRegistrationObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build(),
            )
        }
        super.onCreate()
        CrashReporter.install(this)
        DuoNotificationChannels.ensureCreated(this)
        appScope.launch { initAppearanceOnFirstLaunch() }
        // AUDIT §5.4 (23.12): разовая миграция ключа Gemini в зашифрованное хранилище.
        appScope.launch { localState.migrateGeminiKeyIfPlain() }
        DeviceHeartbeatWorker.schedule(this)
        // Уведомления «тык» / «подпихнуть» / платежи: слушатели живут столько, сколько процесс
        // (раньше — столько, сколько MainViewModel, и после закрытия экрана больше не перезапускались).
        pokeWatcher.start(appScope)
        nudgeWatcher.start(appScope)
        paymentReminderWatcher.start(appScope)
        statusWatcher.start(appScope)
        NotificationPollWorker.schedule(this)
    }

    /**
     * Первый запуск: на Nothing Phone включаем стиль Nothing OS, на остальных — уютный Material 3.
     * Затем синхронизируем иконку рабочего стола с темой.
     */
    private suspend fun initAppearanceOnFirstLaunch() {
        val current = appearance.current()
        if (!current.initialized) {
            val nothing = isNothingDevice()
            appearance.update {
                it.copy(
                    nothingMode = nothing,
                    themeMode = if (nothing) ThemeMode.DARK else ThemeMode.SYSTEM,
                    dynamicColor = !nothing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                    palette = if (nothing) CozyPalette.NOTHING_RED_MONO else CozyPalette.WARM_LATTE,
                    initialized = true,
                )
            }
        }
        // Иконку здесь не трогаем: смена alias-а на переднем плане закрывает приложение.
        // MainActivity запоминает нужную иконку и применяет её в onStop().
    }

    companion object {
        fun isNothingDevice(): Boolean =
            Build.MANUFACTURER.equals("Nothing", ignoreCase = true) || Build.BRAND.equals("Nothing", ignoreCase = true)
    }
}
