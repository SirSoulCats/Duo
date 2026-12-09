package app.duo.home.domain.model

/**
 * Устройство участника семьи. Хранится в `families/{familyId}/members/{userId}.devices`.
 *
 * Правило мульти-девайс: уровень заряда и ETA отправляются ТОЛЬКО с устройства,
 * у которого [isPrimaryForStatus] = true (или которое было активно последним).
 * Иначе телефон, забытый дома на зарядке, перебивал бы реальный статус.
 */
data class DeviceInfo(
    val deviceId: String,
    val name: String,
    val model: String = "",
    val manufacturer: String = "",
    val fcmToken: String? = null,
    val isPrimaryForStatus: Boolean = false,
    val lastActiveAt: Long = 0L,
    val appVersion: String = "",
) {
    val isNothing: Boolean
        get() = manufacturer.equals("Nothing", ignoreCase = true)

    /** «Мой основной телефон» — подпись в настройках. */
    val subtitle: String
        get() = buildString {
            append(model.ifBlank { name })
            if (isNothing) append(" · Nothing OS")
        }
}
