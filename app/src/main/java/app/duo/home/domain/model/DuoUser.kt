package app.duo.home.domain.model

/**
 * Участник семьи. Двое — но схема готова к любому числу (например, ребёнок в будущем).
 * Хранится в `families/{familyId}/members/{userId}`.
 */
data class DuoUser(
    val uid: String,
    val email: String,
    val displayName: String,
    val familyId: String? = null,
    val avatarColor: Long = 0xFFE2734F,
    val emoji: String = "🏠",
    val devices: List<DeviceInfo> = emptyList(),
    val createdAt: Long = 0L,
) {
    val initials: String
        get() = displayName.trim().split(" ").filter { it.isNotBlank() }
            .take(2).joinToString("") { it.first().uppercase() }
            .ifBlank { email.take(1).uppercase() }

    val shortName: String
        get() = displayName.substringBefore(' ').ifBlank { email.substringBefore('@') }
}
