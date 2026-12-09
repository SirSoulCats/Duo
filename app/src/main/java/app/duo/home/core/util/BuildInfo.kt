package app.duo.home.core.util

import app.duo.home.BuildConfig
import com.google.firebase.FirebaseApp

/** Сведения о сборке для экрана настроек и диагностики («какая версия стоит и к какому Firebase подключена»). */
object BuildInfo {
    const val PLACEHOLDER_PROJECT = "duo-placeholder"

    val versionLabel: String get() = "${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA})"

    /** ID проекта Firebase из google-services.json, с которым собрано приложение. */
    val firebaseProjectId: String?
        get() = runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull()

    /** Собрано без настоящего Firebase (CI-заглушка) — вход работать не будет. */
    val isFirebasePlaceholder: Boolean
        get() = firebaseProjectId.isNullOrBlank() || firebaseProjectId == PLACEHOLDER_PROJECT

    val summary: String
        get() = "Сборка $versionLabel · Firebase: ${firebaseProjectId ?: "—"}"
}
