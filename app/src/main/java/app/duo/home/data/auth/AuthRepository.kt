package app.duo.home.data.auth

import app.duo.home.data.await
import app.duo.home.data.family.FamilyRepository
import app.duo.home.data.settings.SettingsRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Результат входа/регистрации для UI. */
sealed interface AuthResult {
    data object Success : AuthResult
    data class Failure(val message: String) : AuthResult
}

/**
 * Firebase Auth (email/password): вход, создание семьи, присоединение по коду.
 * После каждого входа регистрируем текущее устройство в профиле участника.
 */
@Singleton
class AuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val familyRepository: FamilyRepository,
    private val settingsRepository: SettingsRepository,
) {

    val currentUser: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun signIn(email: String, password: String): AuthResult = try {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
        familyRepository.restoreFamilyIdIfMissing()
        onSignedIn()
        AuthResult.Success
    } catch (e: Exception) {
        AuthResult.Failure(e.localizedMessage ?: "Не удалось войти — проверь почту и пароль")
    }

    /** Регистрация: сразу создаёт семейное пространство и возвращает семейный код. */
    suspend fun signUp(name: String, email: String, password: String): AuthResult = try {
        auth.createUserWithEmailAndPassword(email.trim(), password).await()
        familyRepository.createFamily(name.trim())
        familyRepository.registerDevice()
        AuthResult.Success
    } catch (e: Exception) {
        AuthResult.Failure(e.localizedMessage ?: "Не получилось создать семью — попробуй ещё раз")
    }

    /** Присоединение к семье партнёра по семейному коду. */
    suspend fun joinFamily(familyId: String, name: String): AuthResult = try {
        val user = auth.currentUser
            ?: return AuthResult.Failure("Сначала войди или создай аккаунт")
        familyRepository.joinFamily(familyId.trim(), name.trim())
        familyRepository.registerDevice()
        AuthResult.Success
    } catch (e: Exception) {
        AuthResult.Failure(e.localizedMessage ?: "Не удалось присоединиться — проверь код")
    }

    suspend fun signOut() {
        auth.signOut()
        settingsRepository.setFamilyId(null)
    }

    /** Повторный вход на уже авторизованном устройстве: обновляем устройство в семье. */
    suspend fun onSignedIn() {
        if (settingsRepository.getFamilyId() != null) {
            runCatching { familyRepository.registerDevice() }
        }
    }
}
