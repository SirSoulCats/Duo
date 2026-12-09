package app.duo.home

import android.app.Application
import app.duo.home.domain.repository.AppearanceRepository
import app.duo.home.service.DuoNotificationChannels
import app.duo.home.util.FirebaseStatus
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Точка входа Duo.
 *
 * Приложение приватное и офлайн-первое: Firebase — это бонус для синхронизации,
 * а не условие запуска. Поэтому здесь нет жёсткой инициализации, которая уронила бы
 * приложение без `google-services.json` (например, в CI-сборке на форке).
 */
@HiltAndroidApp
class DuoApp : Application() {

    @Inject
    lateinit var appearanceRepository: AppearanceRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        DuoNotificationChannels.createAll(this)

        appScope.launch {
            // Первый запуск: определяем «мир» по производителю устройства.
            val settings = appearanceRepository.current()
            if (!settings.firstRunDone) {
                val manufacturer = android.os.Build.MANUFACTURER
                val defaults = app.duo.home.data.settings.AppearanceRepositoryImpl.defaultsFor(manufacturer)
                if (defaults.nothingMode) {
                    appearanceRepository.setThemeMode(defaults.themeMode)
                    appearanceRepository.setPalette(defaults.palette)
                    appearanceRepository.setNothingMode(true)
                    appearanceRepository.setPatternOpacity(defaults.patternOpacity)
                }
                appearanceRepository.markFirstRunDone(manufacturer)
            }
            // Мягко подчищаем неактуальные токены и подтягиваем настройки устройства.
            runCatching { appearanceRepository.settings.first() }
        }

        if (!FirebaseStatus.isConfigured(this)) {
            // Никаких всплывающих ошибок: приложение полностью работает офлайн.
            android.util.Log.i(
                "Duo",
                "Firebase не настроен (нет google-services.json): облачная синхронизация отключена, локальный режим включён.",
            )
        }
    }

}
