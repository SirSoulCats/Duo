package app.duo.home.domain.repository

import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val currentUid: String?
    val currentEmail: String?

    /** uid текущего пользователя или null, если не вошли. */
    fun authState(): Flow<String?>

    suspend fun signIn(email: String, password: String): Result<Unit>
    suspend fun register(email: String, password: String): Result<Unit>
    suspend fun sendPasswordReset(email: String): Result<Unit>
    /**
     * Выход с очисткой: запись устройства и FCM-токен, локальные данные аккаунта,
     * офлайн-кэш Firestore (решения владельца Q5/Q6 от 12.12.2026).
     * Может перезапускать процесс приложения для очистки кэша до старта Firestore SDK.
     */
    suspend fun signOut()
}
