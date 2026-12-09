package com.sirsoulcats.duo.domain.model

/** Документ families/{familyId}. Ровно два участника — жёсткое правило проекта. */
data class Family(
    val id: String,
    val name: String,
    val memberUids: List<String>,
    val maxMembers: Int = MAX_MEMBERS,
) {
    /** Семья считается корректной только при двух уникальных участниках. */
    val isComplete: Boolean
        get() = memberUids.size == maxMembers &&
            memberUids.distinct().size == maxMembers &&
            memberUids.all { it.isNotBlank() }

    fun isMember(uid: String): Boolean = isComplete && uid in memberUids

    companion object {
        const val MAX_MEMBERS = 2
    }
}

/** Документ families/{familyId}/members/{userId}. */
data class FamilyMember(
    val uid: String,
    val displayName: String,
    val avatarColor: String,
    val fcmToken: String,
    val updatedAt: Long?,
)
