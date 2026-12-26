package app.duo.home.data.repository

import android.content.Context
import app.duo.home.core.security.CredentialVault
import app.duo.home.core.security.FamilyCrypto
import app.duo.home.core.util.Dates
import app.duo.home.core.util.CacheClearGuard
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toMemberOrNull
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.AuthRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import dagger.hilt.android.qualifiers.ApplicationContext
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
    private val vault: CredentialVault,
    private val familyCrypto: FamilyCrypto,
    @ApplicationContext private val context: Context,
    private val db: FirebaseFirestore,
    private val localState: LocalStatePreferences,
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

    /**
     * Ручной выход с очисткой (решения владельца Q5/Q6 от 12.12.2026):
     * 1) пока ещё вошли — снимаем запись этого устройства (вместе с FCM-токеном) с профиля;
     * 2) локально сбрасываем FCM-токен (`deleteToken`);
     * 3) чистим локальные данные аккаунта (ключи DataStore);
     * 4) сохранённую пару не трогаем, но автоматически входить обратно не будем,
     *    ключи шифрования семьи забываем;
     * 5) офлайн-кэш Firestore — через флаг + рестарт (CacheClearGuard): `clearPersistence()`
     *    невозможен при активных слушателях, а они ещё живут в момент выхода; кэш
     *    чистится при следующем старте, до запуска Firestore SDK.
     */
    override suspend fun signOut() {
        val uid = auth.currentUser?.uid
        if (uid != null) runCatching { unregisterDevice(uid) }
        runCatching { FirebaseMessaging.getInstance().deleteToken().await() }
        runCatching { localState.clearAccountScopedState() }
        vault.markManualSignOut()
        familyCrypto.reset()
        auth.signOut()
        CacheClearGuard.scheduleCacheClearAndRestart(context)
    }

    /** Убирает запись текущего устройства (вместе с FCM-токеном) из `users/{uid}.devices`. */
    private suspend fun unregisterDevice(uid: String) {
        val deviceId = localState.deviceId()
        val snapshot = db.collection(FirestorePaths.USERS).document(uid).get().await()
        val member = snapshot.toMemberOrNull() ?: return
        val kept = member.devices.filterNot { it.deviceId == deviceId }
        if (kept.size == member.devices.size) return
        db.collection(FirestorePaths.USERS).document(uid)
            .set(mapOf("devices" to kept, "updatedAt" to Dates.now()), SetOptions.merge())
            .await()
    }

    /** Переводим ошибки Firebase в тёплые понятные сообщения. */
    private fun <T> Result<T>.mapError(): Result<T> = recoverCatching { e ->
        throw AuthException(
            when (e) {
                is FirebaseAuthInvalidUserException -> "Такого аккаунта нет. Может, зарегистрируемся?"
                is FirebaseAuthInvalidCredentialsException -> "Почта или пароль не подходят. Проверьте, пожалуйста."
                is FirebaseAuthUserCollisionException -> "Эта почта уже занята — попробуйте войти."
                is FirebaseAuthWeakPasswordException -> "Пароль слишком простой: нужно хотя бы 6 символов."
                is FirebaseNetworkException -> "Нет связи с интернетом. Попробуем, когда появится сеть."
                else -> when {
                    e.message?.contains("API key not valid", ignoreCase = true) == true ->
                        "Эта сборка не подключена к Firebase (ключ недействителен). Скачайте свежий APK из Releases → test-latest" +
                            " и проверьте внизу экрана строку «Firebase: duohome-a6584». Если проблема останется — ключ ограничен в Google Cloud."
                    e.message?.contains("CONFIGURATION_NOT_FOUND", ignoreCase = true) == true ->
                        "В Firebase не включён вход по почте: Authentication → Sign-in method → Email/Password → Enable."
                    e.message?.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) == true ||
                        e.message?.contains("ADMIN_ONLY_OPERATION", ignoreCase = true) == true ->
                        "Регистрация закрыта в настройках Firebase (Authentication → Settings → User actions)."
                    else -> e.message ?: "Не получилось. Попробуйте ещё раз."
                }
            },
            e,
        )
    }
}

class AuthException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** Почта/пароль отвергнуты сервером (а не «нет сети») — сохранённую пару можно забывать. */
    val invalidCredentials: Boolean
        get() = cause is FirebaseAuthInvalidCredentialsException || cause is FirebaseAuthInvalidUserException
}
