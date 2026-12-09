package app.duo.home.data.auth

import android.content.Context
import app.duo.home.data.firestore.FirebaseClient
import app.duo.home.domain.model.DuoUser
import app.duo.home.util.FirebaseStatus
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Вход в Duo без паролей-в-переписке: email + пароль Firebase Auth.
 *
 * Первый человек создаёт семью, получает код-приглашение (6 символов) и передаёт
 * второму. Код — это `familyId` в Firestore, но «человеческий», чтобы его можно было
 * продиктовать вслух. Никаких платных сервисов: всё в бесплатном лимите Firebase.
 */
@Singleton
class AuthRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val firebase: FirebaseClient,
) : AuthRepository {

    private val auth: FirebaseAuth
        get() = firebase.auth ?: error(FirebaseStatus.NOT_CONFIGURED_HINT)

    private val firestore: com.google.firebase.firestore.FirebaseFirestore
        get() = firebase.firestore ?: error(FirebaseStatus.NOT_CONFIGURED_HINT)

    override val authState: Flow<DuoUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { fa ->
            trySend(fa.currentUser?.toDomain())
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    override val currentUser: DuoUser?
        get() = auth.currentUser?.toDomain()

    override suspend fun signInOrRegister(
        email: String,
        password: String,
        displayName: String?,
    ): Result<DuoUser> {
        if (!FirebaseStatus.isConfigured(context)) {
            return Result.failure(IllegalStateException(FirebaseStatus.NOT_CONFIGURED_HINT))
        }
        return runCatching {
            val normalized = email.trim().lowercase()
            val user = try {
                auth.signInWithEmailAndPassword(normalized, password).await().user
                    ?: error("Не удалось войти")
            } catch (e: Exception) {
                // Новый аккаунт — создаём. Остальные ошибки (неверный пароль, сеть) пробрасываем.
                if (e.isMissingUser()) {
                    auth.createUserWithEmailAndPassword(normalized, password).await().user
                        ?: error("Не удалось создать аккаунт")
                } else {
                    throw e
                }
            }
            if (!displayName.isNullOrBlank() && user.displayName != displayName) {
                runCatching {
                    val request = UserProfileChangeRequest.Builder()
                        .setDisplayName(displayName)
                        .build()
                    user.updateProfile(request).await()
                }
            }
            user.toDomain()
        }
    }

    override suspend fun joinFamily(inviteCode: String?): Result<String> = runCatching {
        val user = auth.currentUser ?: error("Сначала войдите в аккаунт")
        if (!FirebaseStatus.isConfigured(context)) error(FirebaseStatus.NOT_CONFIGURED_HINT)

        val code = inviteCode?.trim()?.uppercase()?.takeIf { it.length == CODE_LENGTH }
        val familyId = if (code != null) {
            // Присоединяемся: документ семьи уже создан партнёром.
            val ref = firestore.collection("families").document(code)
            val snapshot = ref.get().await()
            if (!snapshot.exists()) error("Код не найден. Проверьте, что партнёр его скопировал целиком.")
            code
        } else {
            // Создаём новую семью с этим человеком.
            val existing = firestore.collection("families")
                .whereArrayContains("memberUids", user.uid)
                .limit(1).get().await()
                .documents.firstOrNull()?.id
            existing ?: run {
                val newId = generateCode()
                val now = FieldValue.serverTimestamp()
                firestore.collection("families").document(newId)
                    .set(
                        mapOf(
                            "familyId" to newId,
                            "memberUids" to listOf(user.uid),
                            "createdAt" to now,
                            "createdBy" to user.uid,
                        )
                    ).await()
                val member = memberDocument(user)
                firestore.collection("families").document(newId)
                    .collection("members").document(user.uid)
                    .set(member).await()
                newId
            }
        }

        // Профиль участника и ссылка на семью.
        firestore.collection("families").document(familyId)
            .collection("members").document(user.uid)
            .set(memberDocument(user), SetOptions.merge()).await()
        firestore.collection("families").document(familyId)
            .set(mapOf("memberUids" to FieldValue.arrayUnion(user.uid)), SetOptions.merge()).await()
        firestore.collection("users").document(user.uid)
            .set(mapOf("familyId" to familyId, "email" to user.email), SetOptions.merge()).await()
        familyId
    }

    override suspend fun signOut() {
        auth.signOut()
    }

    override suspend fun inviteCode(): String? {
        val uid = auth.currentUser?.uid ?: return null
        return runCatching {
            firestore.collection("users").document(uid).get().await()
                .getString("familyId")
        }.getOrNull()
    }

    // ------------------------------------------------------------------ helpers
    private fun memberDocument(user: FirebaseUser): Map<String, Any?> = mapOf(
        "uid" to user.uid,
        "email" to (user.email ?: ""),
        "displayName" to (user.displayName ?: user.email?.substringBefore('@') ?: "Я"),
        "avatarColor" to 0xFFE2734F,
        "emoji" to "🏠",
        "activeStatusDeviceId" to null,
        "devices" to emptyList<Map<String, Any?>>(),
        "joinedAt" to FieldValue.serverTimestamp(),
    )

    private fun generateCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // без похожих I/O/0/1
        val random = SecureRandom()
        return (1..CODE_LENGTH)
            .map { alphabet[random.nextInt(alphabet.length)] }
            .joinToString("")
    }

    private fun Exception.isMissingUser(): Boolean =
        (this as? com.google.firebase.auth.FirebaseAuthException)?.errorCode == "ERROR_USER_NOT_FOUND"

    private fun FirebaseUser.toDomain(): DuoUser = DuoUser(
        uid = uid,
        email = email ?: "",
        displayName = displayName?.takeIf { it.isNotBlank() }
            ?: email?.substringBefore('@') ?: "Я",
        familyId = null,
    )

    private companion object {
        const val CODE_LENGTH = 6
    }
}
