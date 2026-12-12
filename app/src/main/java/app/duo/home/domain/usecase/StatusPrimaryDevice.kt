package app.duo.home.domain.usecase

import app.duo.home.data.model.Member

/**
 * Заряд батареи и ETA «Еду домой» уходят партнёру **только с основного смартфона**
 * (`DeviceInfo.isPrimaryForStatus == true`): пока основной телефон дома на зарядке,
 * домашнее устройство (планшет/второй телефон) не должно перетирать статус партнёра.
 *
 * Чистая функция — юнит-тесты на JVM.
 */
object StatusPrimaryDevice {

    /** true, если текущее устройство [deviceId] — основное для статусов у этого пользователя. */
    fun isPrimary(me: Member?, deviceId: String): Boolean {
        if (me == null || deviceId.isBlank()) return false
        val device = me.devices.firstOrNull { it.deviceId == deviceId } ?: return false
        return device.isPrimaryForStatus
    }
}
