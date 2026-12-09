package app.duo.home.data.auth

import android.content.Context
import android.provider.Settings
import app.duo.home.core.common.DeviceDetector
import app.duo.home.data.firebase.FirebaseProvider
import app.duo.home.data.model.DeviceInfo
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

data class AuthUser(
    val uid: String,
    val email: String?
)

data class AuthState(
    val user: AuthUser? = null,
    val loading: Boolean = true
)

@Singleton
class AuthRepository @Inject constructor(
    private val firebase: FirebaseProvider,
    @ApplicationContext private val context: Context
) {

    private val auth: FirebaseAuth?
        get() = firebase.auth

    val authState: Flow<AuthState> = callbackFlow {
        val firebaseAuth = auth
        if (firebaseAuth == null) {
            trySend(AuthState(user = null, loading = false))
            close()
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { instance ->
            val current = instance.currentUser
            trySend(
                AuthState(
                    user = current?.let { AuthUser(it.uid, it.email) },
                    loading = false
                )
            )
        }
        firebaseAuth.addAuthStateListener(listener)
        awaitClose { firebaseAuth.removeAuthStateListener(listener) }
    }

    suspend fun signIn(email: String, password: String) {
        val firebaseAuth = requireAuth()
        firebaseAuth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    /**
     * Регистрация: создаём аккаунт и сразу записываем участника + это устройство
     * в families/{familyId}/members/{userId}.
     */
    suspend fun signUp(email: String, password: String, name: String, familyId: String, isPrimary: Boolean) {
        val firebaseAuth = requireAuth()
        val result = firebaseAuth.createUserWithEmailAndPassword(email.trim(), password).await()
        val user = result.user ?: error("Не удалось создать аккаунт")
        registerDevice(familyId.trim(), user.uid, name.trim(), isPrimary)
    }

    /** Вход вторым человеком (или с другого телефона) в уже существующую семью. */
    suspend fun joinFamily(familyId: String, name: String, isPrimary: Boolean) {
        val firebaseAuth = requireAuth()
        val user = firebaseAuth.currentUser ?: error("Вы не авторизованы")
        registerDevice(familyId.trim(), user.uid, name.trim(), isPrimary)
    }

    private suspend fun registerDevice(
        familyId: String,
        userId: String,
        name: String,
        isPrimary: Boolean
    ) {
        val firestore = firebase.firestore ?: error(firebase.notConfiguredMessage)
        val deviceId = deviceId()
        val fcmToken = runCatching {
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token.await()
        }.getOrNull().orEmpty()
        val device = DeviceInfo(
            deviceId = deviceId,
            deviceName = DeviceDetector.deviceLabel(),
            fcmToken = fcmToken,
            isPrimaryForStatus = isPrimary,
            lastActiveAt = Timestamp.now()
        )
        val memberRef = firestore.collection("families")
            .document(familyId)
            .collection("members")
            .document(userId)

        firestore.runTransaction { txn ->
            val snapshot = txn.get(memberRef)
            val existing = (snapshot.get("devices") as? List<*>)
                ?.mapNotNull { it as? Map<*, *> }
                ?.filter { it["deviceId"] != deviceId }
                ?.map { d ->
                    DeviceInfo(
                        deviceId = d["deviceId"] as? String ?: "",
                        deviceName = d["deviceName"] as? String ?: "",
                        fcmToken = d["fcmToken"] as? String ?: "",
                        isPrimaryForStatus = d["isPrimaryForStatus"] as? Boolean ?: false,
                        lastActiveAt = d["lastActiveAt"] as? Timestamp
                    )
                } ?: emptyList()

            txn.set(
                memberRef,
                mapOf(
                    "userId" to userId,
                    "name" to name,
                    "familyId" to familyId,
                    "devices" to (existing + device),
                    "activeStatusDeviceId" to if (isPrimary) deviceId else null
                ),
                SetOptions.merge()
            )
        }.await()

        val familyRef = firestore.collection("families").document(familyId)
        if (!familyRef.get().await().exists()) {
            familyRef.set(
                mapOf(
                    "createdAt" to FieldValue.serverTimestamp(),
                    "createdBy" to userId
                ),
                SetOptions.merge()
            ).await()
        }
    }

    /**
     * Возвращает familyId для уже существующего аккаунта (например, на новом телефоне).
     * Ищем документ участника по collectionGroup("members") с нашим userId.
     */
    suspend fun resolveFamilyId(): String? {
        val firestore = firebase.firestore ?: return null
        val userId = currentUserId() ?: return null
        return runCatching {
            firestore.collectionGroup("members")
                .whereEqualTo("userId", userId)
                .limit(1)
                .get()
                .await()
                .documents
                .firstOrNull()
                ?.getString("familyId")
        }.getOrNull()
    }

    /**
     * Отмечает устройство активным (lastActiveAt) и обновляет его FCM-токен.
     * Не меняет имя участника и не плодит дубликаты.
     */
    suspend fun touchDevice(familyId: String, userId: String, deviceId: String, fcmToken: String?) {
        val firestore = firebase.firestore ?: return
        val ref = firestore.collection("families")
            .document(familyId)
            .collection("members")
            .document(userId)
        val snapshot = ref.get().await()
        if (!snapshot.exists()) return
        val devices = (snapshot.get("devices") as? List<*>)
            ?.mapNotNull { it as? Map<*, *> }
            ?.map { d ->
                val existingId = d["deviceId"] as? String ?: ""
                DeviceInfo(
                    deviceId = existingId,
                    deviceName = d["deviceName"] as? String ?: DeviceDetector.deviceLabel(),
                    fcmToken = if (existingId == deviceId && !fcmToken.isNullOrBlank()) {
                        fcmToken
                    } else {
                        d["fcmToken"] as? String ?: ""
                    },
                    isPrimaryForStatus = d["isPrimaryForStatus"] as? Boolean ?: false,
                    lastActiveAt = if (existingId == deviceId) Timestamp.now()
                    else d["lastActiveAt"] as? Timestamp
                )
            }
            ?.toMutableList() ?: mutableListOf()

        if (devices.none { it.deviceId == deviceId }) {
            devices.add(
                DeviceInfo(
                    deviceId = deviceId,
                    deviceName = DeviceDetector.deviceLabel(),
                    fcmToken = fcmToken ?: "",
                    isPrimaryForStatus = false,
                    lastActiveAt = Timestamp.now()
                )
            )
        }
        ref.set(mapOf("devices" to devices), SetOptions.merge()).await()
    }

    fun deviceId(): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?: "android-unknown"

    fun currentUserId(): String? = auth?.currentUser?.uid

    fun signOut() {
        auth?.signOut()
    }

    private fun requireAuth(): FirebaseAuth =
        auth ?: error(firebase.notConfiguredMessage)

    /** Пустой поток-заглушка для случаев без Firebase (используется в тестах). */
    fun emptyState(): Flow<AuthState> = flowOf(AuthState())
}
