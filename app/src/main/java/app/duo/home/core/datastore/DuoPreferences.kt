package app.duo.home.core.datastore

import app.duo.home.core.theme.CozyPreset
import app.duo.home.core.theme.ThemeMode

/** Режим иконки на рабочем столе: авто под тему либо вручную выбранная. */
enum class AppIconChoice { AUTO, LIGHT, DARK, NOTHING, COZY }

/**
 * Все локальные настройки Duo (DataStore).
 * Чистая модель без Android-зависимостей — удобно тестировать и передавать в Compose.
 */
data class DuoPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val preset: CozyPreset = CozyPreset.WARM_LATTE,
    val customSeedArgb: Int? = null,
    val nothingOsMode: Boolean = false,
    val useDynamicColor: Boolean = false,
    val iconChoice: AppIconChoice = AppIconChoice.AUTO,
    val backgroundsEnabled: Boolean = true,
    val backgroundOpacity: Float = 0.07f,
    val familyId: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val isPrimaryStatusDevice: Boolean = true,
    val fcmToken: String? = null
)
