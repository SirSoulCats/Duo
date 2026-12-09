package app.duo.home.domain.repository

import app.duo.home.domain.model.DuoUser
import kotlinx.coroutines.flow.Flow

/** Понятная человеку ошибка входа — текст уже на русском. */
class DuoAuthException(override val message: String) : Exception(message)

/** Вход/регистрация через Firebase Auth (email + пароль). */
interface AuthRepository {
    val authState: Flow<DuoUser?>
    val currentUid: String?

    suspend fun signIn(email: String, password: String): Result<Unit>
    suspend fun signUp(email: String, password: String, displayName: String): Result<Unit>
    suspend fun signOut()
}
