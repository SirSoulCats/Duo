package app.duo.home.domain.model

/** Пользователь Firebase Auth в представлении приложения. */
data class DuoUser(
    val uid: String,
    val email: String?,
    val displayName: String?
)

/** Телефон участника семьи. */
data class DeviceInfo(
    val deviceId: String,
    val deviceName: String,
    val fcmToken: String? = null,
    val isPrimaryForStatus: Boolean = false,
    val lastActiveAt: Long = 0L,
    val manufacturer: String = "",
    val model: String = "",
    val sdkInt: Int = 0,
    val isNothingDevice: Boolean = false
)

/** Участник семьи (families/{familyId}/members/{uid}). */
data class FamilyMember(
    val uid: String,
    val displayName: String,
    val avatarColorArgb: Long = 0xFFC68A5B,
    val activeStatusDeviceId: String? = null,
    val devices: List<DeviceInfo> = emptyList(),
    val joinedAt: Long = 0L
)

/** Документ семьи (families/{familyId}). */
data class DuoFamily(
    val id: String,
    val name: String,
    val inviteCode: String,
    val createdAt: Long = 0L,
    val createdByUid: String = ""
)

/** Полный снимок семьи для UI. */
data class FamilySnapshot(
    val family: DuoFamily,
    val members: List<FamilyMember>
) {
    fun memberOf(uid: String): FamilyMember? = members.firstOrNull { it.uid == uid }

    /** Второй участник союза — тот, кто не я. */
    fun partnerOf(uid: String): FamilyMember? = members.firstOrNull { it.uid != uid }
}
