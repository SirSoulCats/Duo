package app.duo.home.core.util

import android.content.Context
import android.os.Build
import android.provider.Settings
import app.duo.home.domain.model.DeviceInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Кто мы и на чём. Нужно для мульти-девайс аккаунта: у каждого телефона свой
 * стабильный идентификатор, по которому мы понимаем, с какого устройства
 * отправлять статус «Еду домой» и куда слать push.
 */
@Singleton
class DeviceIdentityProvider @Inject constructor(
    @ApplicationContext context: Context
) {
    private val appContext = context.applicationContext

    val manufacturer: String = Build.MANUFACTURER.orEmpty()

    val model: String = Build.MODEL.orEmpty()

    val sdkInt: Int = Build.VERSION.SDK_INT

    /** Nothing Phone узнаём по производителю — как и требует экосистема Nothing OS. */
    val isNothingDevice: Boolean =
        manufacturer.equals("Nothing", ignoreCase = true) ||
            model.contains("Nothing", ignoreCase = true) ||
            model.startsWith("A06", ignoreCase = true)

    /**
     * ANDROID_ID стабилен для пары «устройство + ключ подписи», поэтому debug- и
     * release-сборки выглядят как разные устройства — это удобно при тестах.
     */
    val deviceId: String = run {
        val androidId = runCatching {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
        if (androidId.isNullOrBlank()) "duo-${manufacturer}-${model}".lowercase().replace(" ", "-")
        else "duo-$androidId"
    }

    val deviceName: String =
        if (isNothingDevice) "Nothing Phone" else listOf(manufacturer, model).filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Android" }

    fun currentDevice(now: Long = System.currentTimeMillis()): DeviceInfo = DeviceInfo(
        deviceId = deviceId,
        deviceName = deviceName,
        isPrimaryForStatus = false,
        lastActiveAt = now,
        manufacturer = manufacturer,
        model = model,
        sdkInt = sdkInt,
        isNothingDevice = isNothingDevice
    )
}
