package app.duo.home.data.firebase

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ленивый доступ к Firebase. Пока в проект не добавлен `google-services.json`,
 * приложение остаётся работоспособным (темы, иконки, фоны, навигация),
 * а экраны, которым нужен аккаунт, показывают понятную подсказку вместо краша.
 */
@Singleton
class FirebaseProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val isAvailable: Boolean by lazy {
        runCatching { FirebaseApp.initializeApp(context) != null }.getOrDefault(false)
    }

    val auth: FirebaseAuth? by lazy {
        if (!isAvailable) null else runCatching { FirebaseAuth.getInstance() }.getOrNull()
    }

    val firestore: FirebaseFirestore? by lazy {
        if (!isAvailable) {
            null
        } else {
            runCatching {
                FirebaseFirestore.getInstance().apply {
                    // Offline-first: кэш включён, всё работает без сети.
                    firestoreSettings = FirebaseFirestoreSettings.Builder()
                        .setPersistenceEnabled(true)
                        .build()
                }
            }.getOrNull()
        }
    }

    val notConfiguredMessage: String
        get() = "Firebase ещё не настроен. Добавьте google-services.json " +
            "в папку app/ (инструкция — docs/SETUP.md) и пересоберите приложение."
}
