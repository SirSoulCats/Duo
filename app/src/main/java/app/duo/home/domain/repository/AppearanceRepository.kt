package app.duo.home.domain.repository

import app.duo.home.data.settings.AppearanceSettings
import app.duo.home.domain.model.DeviceInfo
import kotlinx.coroutines.flow.Flow

/** Настройки внешнего вида: локальный источник истины — DataStore. */
interface AppearanceRepository {
    val settings: Flow<AppearanceSettings>

    suspend fun current(): AppearanceSettings

    suspend fun setThemeMode(mode: app.duo.home.domain.model.DuoThemeMode)
    suspend fun setPalette(palette: app.duo.home.ui.theme.DuoPalette?)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setCustomSeed(argb: Int?)
    suspend fun setNothingMode(enabled: Boolean)
    suspend fun setAppIcon(icon: app.duo.home.domain.model.DuoAppIcon)
    suspend fun setPatternEnabled(enabled: Boolean)
    suspend fun setPatternOpacity(percent: Int)
    suspend fun markFirstRunDone(manufacturer: String)
}

/** Сведения об устройстве: для мульти-девайс синхронизации и «основного телефона со мной». */
interface DeviceRepository {
    /** Стабильный ID этого устройства (генерируется один раз и хранится в DataStore). */
    suspend fun deviceId(): String

    /** Человеческое имя: «Pixel 8», «Nothing Phone (3a) Pro». */
    fun deviceName(): String

    val devices: Flow<List<DeviceInfo>>

    suspend fun registerCurrentDevice(familyId: String, userId: String, fcmToken: String?)

    suspend fun setPrimaryDevice(deviceId: String, primary: Boolean)

    suspend fun updateFcmToken(familyId: String, userId: String, token: String)

    suspend fun markActive(deviceId: String)
}
