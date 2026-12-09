package app.duo.home.domain.model

/**
 * Модели участников семьи и устройств (мульти-девайс поддержка).
 * Firestore: families/{familyId}/members/{userId}
 */

data class DeviceInfo(
    val deviceId: String = "",
    val name: String = "",
    val fcmToken: String? = null,
    val isPrimaryForStatus: Boolean = false,
    val lastActiveAt: Long? = null,
)

data class MemberInfo(
    val uid: String = "",
    val name: String = "",
    val colorArgb: Long = 0xFFB4552D,
    val activeStatusDeviceId: String = "",
    val devices: List<DeviceInfo> = emptyList(),
    val joinedAt: Long? = null,
) {
    val primaryDevice: DeviceInfo?
        get() = devices.find { it.deviceId == activeStatusDeviceId } ?: devices.firstOrNull()
}
