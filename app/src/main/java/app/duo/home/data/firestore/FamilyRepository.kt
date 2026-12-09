package app.duo.home.data.firestore

import app.duo.home.domain.model.DuoStatus
import app.duo.home.domain.model.DuoUser
import kotlinx.coroutines.flow.Flow

/**
 * Семья в Firestore. Realtime-слушатели держат UI в актуальном состоянии между
 * двумя людьми и всеми их телефонами; офлайн-кэш Firestore делает это бесплатным.
 */
interface FamilyRepository {
    /** Участники семьи (обычно 2). */
    fun members(familyId: String): Flow<List<DuoUser>>

    /** Текущий статус партнёра: «Еду домой», «На созвоне», заряд батареи. */
    fun status(familyId: String, userId: String): Flow<DuoStatus?>

    /** Публикуем свой статус (пишет только основное устройство). */
    suspend fun publishStatus(familyId: String, userId: String, status: DuoStatus): Result<Unit>

    /** Кто сейчас «на связи»: обновляем lastActiveAt/activeStatusDeviceId участника. */
    suspend fun touchMember(familyId: String, userId: String, activeStatusDeviceId: String)

    suspend fun updateProfile(familyId: String, userId: String, displayName: String, emoji: String, avatarColor: Long)

    suspend fun removeDevice(familyId: String, userId: String, deviceId: String)
}
