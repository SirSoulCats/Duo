package app.duo.home.data.repository

import app.duo.home.data.model.DeviceInfo

/**
 * Склейка дублей смартфонов в `devices` (0.8.2.1).
 *
 * `deviceId` берётся из `ANDROID_ID`, а он меняется при смене подписи сборки (debug → release) и иногда после
 * сброса телефона, поэтому один и тот же аппарат после переустановки появлялся в профиле дважды. При регистрации
 * текущего устройства записи **с тем же именем** (`Build.MANUFACTURER + MODEL`), но другим `deviceId`, считаются
 * старыми копиями этого же телефона: они удаляются, а их «основной» статус и push-токен (если своего нет) наследуются.
 */
object DeviceDedup {
    data class Result(
        val devices: List<DeviceInfo>,
        val current: DeviceInfo,
        val activeStatusDeviceId: String,
        /** Устройство впервые появилось в профиле (не было ни по id, ни как дубль по имени). */
        val isNewDevice: Boolean,
        /** Сколько старых копий этого аппарата склеено. */
        val mergedDuplicates: Int,
    )

    fun register(
        existing: List<DeviceInfo>,
        activeStatusDeviceId: String,
        deviceId: String,
        deviceName: String,
        fcmToken: String,
        now: Long,
    ): Result {
        val byId = existing.firstOrNull { it.deviceId == deviceId }
        val duplicates = existing.filter { it.deviceId != deviceId && sameHardware(it.name, deviceName) }
        val isFirstDevice = existing.isEmpty()
        val inheritPrimary = byId?.isPrimaryForStatus ?: (duplicates.any { it.isPrimaryForStatus } || isFirstDevice)
        val inheritToken = fcmToken.ifBlank { byId?.fcmToken.orEmpty() }.ifBlank { duplicates.maxByOrNull { it.lastActiveAt }?.fcmToken.orEmpty() }
        val current = DeviceInfo(
            deviceId = deviceId,
            name = deviceName,
            fcmToken = inheritToken,
            isPrimaryForStatus = inheritPrimary,
            lastActiveAt = now,
        )
        val dupIds = duplicates.map { it.deviceId }.toSet()
        val others = existing.filter { it.deviceId != deviceId && it.deviceId !in dupIds }
        val active = when {
            activeStatusDeviceId == deviceId -> deviceId
            activeStatusDeviceId in dupIds -> deviceId
            activeStatusDeviceId.isNotBlank() && others.any { it.deviceId == activeStatusDeviceId } -> activeStatusDeviceId
            isFirstDevice || inheritPrimary -> deviceId
            else -> activeStatusDeviceId
        }
        val devices = (others + current).map { it.copy(isPrimaryForStatus = it.deviceId == active) }
        return Result(
            devices = devices,
            current = devices.first { it.deviceId == deviceId },
            activeStatusDeviceId = active,
            isNewDevice = byId == null && duplicates.isEmpty(),
            mergedDuplicates = duplicates.size,
        )
    }

    /** Одно и то же железо: совпадает имя без регистра и лишних пробелов. */
    fun sameHardware(a: String, b: String): Boolean {
        val x = a.trim().lowercase().replace(Regex("\\s+"), " ")
        val y = b.trim().lowercase().replace(Regex("\\s+"), " ")
        return x.isNotEmpty() && x == y
    }
}
