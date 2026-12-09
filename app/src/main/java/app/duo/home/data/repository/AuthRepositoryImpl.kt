package app.duo.home.data.repository

import app.duo.home.di.IoDispatcher
import app.duo.home.domain.model.DuoUser
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.DuoAuthException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    @IoDispatcher private val io: CoroutineDispatcher
) : AuthRepository {

    override val authState: Flow<DuoUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.toDuoUser())
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()

    override val currentUid: String?
        get() = auth.currentUser?.uid

    override suspend fun signIn(email: String, password: String): Result<Unit> = withContext(io) {
        try {
            auth.signInWithEmailAndPassword(email.trim(), password).await()
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t.toDuoAuthException())
        }
    }

    override suspend fun signUp(
        email: String,
        password: String,
        displayName: String
    ): Result<Unit> = withContext(io) {
        try {
            val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
            val user = result.user
            if (user != null && displayName.isNotBlank()) {
                val profile = UserProfileChangeRequest.Builder()
                    .setDisplayName(displayName.trim())
                    .build()
                user.updateProfile(profile).await()
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t.toDuoAuthException())
        }
    }

    override suspend fun signOut() = withContext(io) {
        auth.signOut()
    }
}

private fun FirebaseUser.toDuoUser(): DuoUser = DuoUser(
    uid = uid,
    email = email,
    displayName = displayName
)

/** Понятные человеку тексты вместо кодов Firebase. */
internal fun Throwable.toDuoAuthException(): DuoAuthException {
    val message = when (this) {
        is FirebaseAuthException -> when (errorCode) {
            "ERROR_INVALID_EMAIL" -> "Почта выглядит странно — проверьте адрес"
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" -> "Пароль не подошёл"
            "ERROR_USER_NOT_FOUND" -> "Такого аккаунта нет. Может, создать новый?"
            "ERROR_EMAIL_ALREADY_IN_USE" -> "Эта почта уже занята — попробуйте войти"
            "ERROR_WEAK_PASSWORD" -> "Пароль слишком простой, нужно минимум 6 символов"
            "ERROR_TOO_MANY_REQUESTS" -> "Слишком много попыток. Подождите минуту"
            "ERROR_NETWORK_REQUEST_FAILED" -> "Нет интернета — попробуйте, когда связь вернётся"
            else -> message ?: "Не получилось. Попробуйте ещё раз"
        }
        else -> message ?: "Не получилось. Попробуйте ещё раз"
    }
    return DuoAuthException(message)
}
