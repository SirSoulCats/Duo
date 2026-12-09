package app.duo.home.data.firestore

import android.content.Context
import app.duo.home.util.FirebaseStatus
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.messaging.FirebaseMessaging
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Единая точка доступа к Firebase, которая умеет «отсутствовать».
 *
 * `google-services.json` не коммитится (в нём API-ключ проекта). Пока файла нет,
 * приложение должно оставаться полностью работоспособным офлайн: темы, задачи,
 * покупки, настройки — всё в DataStore/Room. Облачные функции просто не включаются.
 *
 * Offline-first: включаем persistent cache Firestore (работает без сети, синхронизируется
 * при появлении интернета, ничего не теряется при закрытии приложения).
 */
@Singleton
class FirebaseClient @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** Настроен ли Firebase в этой сборке. */
    val isConfigured: Boolean = FirebaseStatus.isConfigured(context)

    val auth: FirebaseAuth? by lazy {
        runCatching { FirebaseAuth.getInstance() }.getOrNull()
    }

    val firestore: FirebaseFirestore? by lazy {
        runCatching {
            FirebaseFirestore.getInstance().apply {
                firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(
                        PersistentCacheSettings.newBuilder()
                            .setSizeBytes(100L * 1024 * 1024) // 100 МБ офлайн-кэша
                            .build()
                    )
                    .build()
            }
        }.getOrNull()
    }

    val messaging: FirebaseMessaging? by lazy {
        runCatching { FirebaseMessaging.getInstance() }.getOrNull()
    }

    /** Текущий FCM-токен, если облако подключено. */
    suspend fun fcmToken(): String? {
        val messaging = messaging ?: return null
        return runCatching { messaging.token.await() }.getOrNull()
    }
}
