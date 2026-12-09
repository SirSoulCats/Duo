package app.duo.home.data.repository

import app.duo.home.domain.repository.AuthRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.FirebaseNetworkException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
) : AuthRepository {

    override val currentUid: String? get() = auth.currentUser?.uid
    override val currentEmail: String? get() = auth.currentUser?.email

    override fun authState(): Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()

    override suspend fun signIn(email: String, password: String): Result<Unit> = runCatching {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
        Unit
    }.mapError()

    override suspend fun register(email: String, password: String): Result<Unit> = runCatching {
        auth.createUserWithEmailAndPassword(email.trim(), password).await()
        Unit
    }.mapError()

    override suspend fun sendPasswordReset(email: String): Result<Unit> = runCatching {
        auth.sendPasswordResetEmail(email.trim()).await()
        Unit
    }.mapError()

    override fun signOut() = auth.signOut()

    /** Переводим ошибки Firebase в тёплые понятные сообщения. */
    private fun <T> Result<T>.mapError(): Result<T> = recoverCatching { e ->
        throw AuthException(
            when (e) {
                is FirebaseAuthInvalidUserException -> "Такого аккаунта нет. Может, зарегистрируемся?"
                is FirebaseAuthInvalidCredentialsException -> "Почта или пароль не подходят. Проверьте, пожалуйста."
                is FirebaseAuthUserCollisionException -> "Эта почта уже занята — попробуйте войти."
                is FirebaseAuthWeakPasswordException -> "Пароль слишком простой: нужно хотя бы 6 символов."
                is FirebaseNetworkException -> "Нет связи с интернетом. Попробуем, когда появится сеть."
                else -> e.message ?: "Не получилось. Попробуйте ещё раз."
            },
            e,
        )
    }
}

class AuthException(message: String, cause: Throwable? = null) : Exception(message, cause)
