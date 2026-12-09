package app.duo.home.data.auth

import app.duo.home.domain.model.DuoUser
import kotlinx.coroutines.flow.Flow

/** Аккаунт и семья: вход по email/паролю, привязка к `familyId`. */
interface AuthRepository {
    val authState: Flow<DuoUser?>
    val currentUser: DuoUser?

    /** Вход или создание аккаунта: Firebase сам заводит пользователя при первом входе. */
    suspend fun signInOrRegister(email: String, password: String, displayName: String? = null): Result<DuoUser>

    /**
     * Присоединение к семье по коду-приглашению. Если кода нет — создаём новую семью
     * с этим пользователем (первый запуск у одного из двоих).
     */
    suspend fun joinFamily(inviteCode: String?): Result<String>

    suspend fun signOut()

    /** Код-приглашение текущей семьи — его второй человек вводит на своём телефоне. */
    suspend fun inviteCode(): String?
}
