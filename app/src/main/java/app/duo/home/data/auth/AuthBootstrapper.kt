package app.duo.home.data.auth

import app.duo.home.core.common.DeviceDetector
import app.duo.home.core.datastore.PreferencesRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Связывает Firebase-аккаунт с локальными настройками семьи:
 * на новом телефоне (и после переустановки) сам находит familyId по аккаунту
 * и регистрирует это устройство в families/{familyId}/members/{userId}.
 */
@Singleton
class AuthBootstrapper @Inject constructor(
    private val authRepository: AuthRepository,
    private val preferencesRepository: PreferencesRepository
) {

    suspend fun syncOnSignIn() {
        val userId = authRepository.currentUserId() ?: return
        val prefs = preferencesRepository.preferences.first()
        val deviceId = prefs.deviceId ?: authRepository.deviceId()
        val deviceName = prefs.deviceName ?: DeviceDetector.deviceLabel()

        val familyId = prefs.familyId ?: authRepository.resolveFamilyId() ?: return
        preferencesRepository.setFamilyAndDevice(
            familyId = familyId,
            deviceId = deviceId,
            deviceName = deviceName
        )

        // Отмечаем это устройство активным (lastActiveAt), чтобы второе устройство
        // не перебивало статус первого. Имя участника уже задано при регистрации.
        runCatching {
            authRepository.touchDevice(
                familyId = familyId,
                userId = userId,
                deviceId = deviceId,
                fcmToken = prefs.fcmToken
            )
        }
    }
}
