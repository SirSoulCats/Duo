package app.duo.home.domain.model

/**
 * Статус участника: «Еду домой», «На созвоне», «Нужны обнимашки».
 * Живёт в `families/{familyId}/statuses/{userId}` — один документ на человека,
 * перезаписывается при смене статуса, поэтому realtime-слушатель очень дешёвый.
 */
data class DuoStatus(
    val userId: String = "",
    val statusText: String = "",
    val emoji: String = "🏠",
    val presetKey: String = "home",
    /** Минуты до дома для «Еду домой». */
    val etaMinutes: Int? = null,
    /** Когда обновили статус (millis). */
    val updatedAt: Long = 0L,
    val batteryLevel: Int? = null,
    val isCharging: Boolean = false,
    /** С какого устройства отправлен статус — важно при нескольких телефонах. */
    val sourceDeviceName: String? = null,
    val sourceDeviceId: String? = null,
    val quietHours: Boolean = false,
) {
    val isRecent: Boolean
        get() = updatedAt > 0 && System.currentTimeMillis() - updatedAt < 4 * 60 * 60 * 1000L

    val hasLowBattery: Boolean
        get() = batteryLevel != null && batteryLevel <= 15 && !isCharging

    companion object {
        /** Быстрые статусы, которые видны в один тап. */
        val presets: List<DuoStatus> = listOf(
            DuoStatus(statusText = "Еду домой", emoji = "🚇", presetKey = "on_the_way"),
            DuoStatus(statusText = "На созвоне", emoji = "🎧", presetKey = "on_call"),
            DuoStatus(statusText = "Нужны обнимашки", emoji = "🤗", presetKey = "hugs"),
            DuoStatus(statusText = "В магазине", emoji = "🛒", presetKey = "shopping"),
            DuoStatus(statusText = "Сплю", emoji = "😴", presetKey = "sleeping"),
        )
    }
}
