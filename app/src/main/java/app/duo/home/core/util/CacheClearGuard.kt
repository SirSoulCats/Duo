package app.duo.home.core.util

import android.content.Context
import android.util.Log
import android.widget.Toast
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Очистка офлайн-кэша Firestore при следующем старте.
 *
 * Нужна обычному выходу из аккаунта: `clearPersistence()` невозможен при активных
 * слушателях, а они ещё живут в момент `signOut()`; кэш чистится при следующем старте,
 * до запуска Firestore SDK (обработка ключа [KEY_CLEAR_CACHE] в [runIfNeeded]).
 *
 * Старый «автосброс каждой новой сборки» и «Сбросить всё» из экрана разработчика
 * удалены при подготовке к релизу (22.12.2026) — см. docs/SECURITY.md.
 */
object CacheClearGuard {
    private const val TAG = "CacheClearGuard"
    // Имя файла prefs НЕ менять: флаг, выставленный старой версией перед перезапуском,
    // должен прочитаться новой после обновления (совместимость через рестарт процесса).
    private const val PREFS = "duo_dev_reset"
    private const val KEY_CLEAR_CACHE = "clear_cache"

    /** @return true, если кэш был очищен (вызывается самым первым в `Application.onCreate()`). */
    fun runIfNeeded(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_CLEAR_CACHE, false)) return false
        prefs.edit().putBoolean(KEY_CLEAR_CACHE, false).commit()
        runCatching { FirebaseFirestore.getInstance().clearPersistence() }
            .onSuccess { Log.i(TAG, "Офлайн-кэш Firestore очищен — данные подтянутся с сервера заново") }
            .onFailure { Log.w(TAG, "clearPersistence", it) }
        runCatching { Toast.makeText(context, "Локальный кэш очищен — синхронизируемся с сервером…", Toast.LENGTH_LONG).show() }
        return true
    }

    /**
     * Ставим флаг и перезапускаем процесс — чистка выполнится при старте, когда Firestore
     * ещё не запущен (иначе `clearPersistence()` не сработает). Вход, настройки и ключи
     * шифрования не трогаем.
     */
    fun scheduleCacheClearAndRestart(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_CLEAR_CACHE, true).commit()
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (launch != null) context.startActivity(launch)
        Runtime.getRuntime().exit(0)
    }
}
