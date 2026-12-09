package app.duo.home.domain.repository

import app.duo.home.domain.model.DeviceInfo
import app.duo.home.domain.model.FamilySnapshot
import kotlinx.coroutines.flow.Flow

/** Ошибки работы с семьёй, которые нужно показать человеку. */
sealed class FamilyError(message: String) : Exception(message) {
    data object InviteCodeNotFound : FamilyError("Приглашение не найдено")
    data object FamilyIsFull : FamilyError("В семье уже двое")
    data object Network : FamilyError("Нет связи с облаком")
    data object Unknown : FamilyError("Что-то пошло не так")
}

interface FamilyRepository {
    /** null — пользователь ещё не состоит в семье. */
    fun observeFamily(uid: String): Flow<FamilySnapshot?>

    suspend fun createFamily(uid: String, displayName: String, avatarColorArgb: Long): Result<String>
    suspend fun joinFamily(uid: String, inviteCode: String, displayName: String, avatarColorArgb: Long): Result<String>
    suspend fun registerDevice(uid: String, familyId: String, device: DeviceInfo): Result<Unit>
    suspend fun setPrimaryDevice(uid: String, familyId: String, deviceId: String): Result<Unit>
    suspend fun touchDevice(uid: String, familyId: String, deviceId: String)
}
