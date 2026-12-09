package app.duo.home.util

import android.content.Context
import com.google.firebase.FirebaseApp

/**
 * Firebase подключается файлом `google-services.json`, который лежит в GitHub Secrets
 * и подставляется на CI (в репозитории его нет — в нём ключи проекта).
 *
 * Локально и на форках файла может не быть. Приложение обязано оставаться красивым и
 * работоспособным: все локальные разделы (темы, задачи, покупки) живут в DataStore/Room,
 * а облачные операции просто мягко пропускаются, пока Firebase не настроен.
 */
object FirebaseStatus {

    /** true, если Firebase реально инициализирован (google-services.json найден). */
    fun isConfigured(context: Context): Boolean =
        FirebaseApp.getApps(context).isNotEmpty()

    /** Сообщение для UI: почему синхронизация недоступна. */
    const val NOT_CONFIGURED_HINT =
        "Облако пока не подключено: добавьте google-services.json в проект Firebase. " +
            "Всё остальное работает офлайн."
}
