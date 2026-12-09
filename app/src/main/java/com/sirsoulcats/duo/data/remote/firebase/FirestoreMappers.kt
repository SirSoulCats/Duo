package com.sirsoulcats.duo.data.remote.firebase

import com.google.firebase.firestore.DocumentSnapshot
import com.sirsoulcats.duo.domain.model.Family
import com.sirsoulcats.duo.domain.model.FamilyMember

/** Маппинг документа семьи. Возвращает null, если обязательные поля отсутствуют. */
internal fun DocumentSnapshot.toFamily(fallbackId: String): Family? {
    if (!exists()) return null
    val rawUids = get("memberUids") as? List<*> ?: return null
    return Family(
        id = id.ifBlank { fallbackId },
        name = getString("name").orEmpty().ifBlank { "Duo" },
        memberUids = rawUids.filterIsInstance<String>(),
        maxMembers = (getLong("maxMembers") ?: Family.MAX_MEMBERS.toLong()).toInt(),
    )
}

/** Маппинг участника семьи. Для пустых полей используются безопасные значения. */
internal fun DocumentSnapshot.toMember(fallbackUid: String): FamilyMember = FamilyMember(
    uid = getString("uid").orEmpty().ifBlank { fallbackUid },
    displayName = getString("displayName").orEmpty().ifBlank { "Участник" },
    avatarColor = getString("avatarColor").orEmpty().ifBlank { "#FFFFFF" },
    fcmToken = getString("fcmToken").orEmpty(),
    updatedAt = getTimestamp("updatedAt")?.toDate()?.time,
)
