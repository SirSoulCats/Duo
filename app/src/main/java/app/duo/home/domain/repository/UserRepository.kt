package app.duo.home.domain.repository

import app.duo.home.data.model.DeviceInfo
import app.duo.home.data.model.Member
import kotlinx.coroutines.flow.Flow

data class DeviceRegistration(
    val member: Member,
    /** true, если это устройство раньше не встречалось в профиле (вход с нового смартфона). */
    val isNewDevice: Boolean,
    val device: DeviceInfo,
)

interface UserRepository {
    /** Профиль текущего пользователя (`users/{uid}`), live. */
    fun observeMe(): Flow<Member?>
    suspend fun getMe(): Member?

    /** Создаёт/обновляет профиль. Зеркалит в `families/{fid}/members/{uid}`, если семья уже есть. */
    suspend fun saveProfile(member: Member): Result<Member>

    /** Регистрирует текущее устройство в профиле (добавляет, обновляет lastActiveAt и FCM-токен). */
    suspend fun registerCurrentDevice(): Result<DeviceRegistration>

    suspend fun setPrimaryDevice(deviceId: String): Result<Unit>
    suspend fun removeDevice(deviceId: String): Result<Unit>
    suspend fun updateFcmToken(token: String): Result<Unit>

    /** Прозвище партнёра с моей стороны: пишется в документ партнёра внутри семьи. */
    suspend fun setPartnerNickname(familyId: String, partnerUid: String, nickname: String): Result<Unit>

    suspend fun currentDeviceId(): String
}
