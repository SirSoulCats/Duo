package app.duo.home.core.util

import android.content.Context
import android.util.Log
import android.widget.Toast
import app.duo.home.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File

/**
 * Принудительный сброс локального состояния при установке НОВОЙ сборки.
 *
 * Пока идёт активная разработка (до завершения Фазы 3) каждая новая сборка должна вести себя как
 * свежая установка: выход из аккаунта, очистка DataStore/SharedPreferences, локального кэша Firestore,
 * файлов и cache-каталога. Так баги онбординга/логина не маскируются «залипшим» состоянием.
 *
 * Сборка идентифицируется парой `versionCode + GIT_SHA`. Данные на сервере (Firestore/Auth) не трогаем —
 * после сброса можно снова войти тем же e-mail и паролем.
 *
 * ВАЖНО: вызывать самым первым в `Application.onCreate()`, до `super.onCreate()` — пока Hilt не создал
 * репозитории и Firestore ещё не «стартовал» (иначе `clearPersistence()` бросит исключение).
 */
object DevResetGuard {
    /**
     * Выключено с Фазы 3 (v0.4.0): новые сборки больше не сбрасывают состояние — обновление ставится поверх,
     * как у обычного приложения. Ручной сброс по-прежнему доступен в «Разработчику».
     */
    const val ENABLED: Boolean = false

    private const val TAG = "DevResetGuard"
    private const val PREFS = "duo_dev_reset"
    private const val KEY_BUILD = "build"
    private const val KEY_FORCE = "force_reset"
    private const val KEY_CLEAR_CACHE = "clear_cache"

    /** Префиксы SharedPreferences, которые принадлежат Firebase/Google и чистятся их SDK самостоятельно. */
    private val keepPrefsPrefixes = listOf("com.google", "FirebaseApp", "FirebaseHeartBeat", "WebView", "androidx.work", PREFS, app.duo.home.core.security.CredentialVault.PREFS)

    val buildId: String get() = "${BuildConfig.VERSION_CODE}-${BuildConfig.GIT_SHA}"

    /** @return true, если сброс был выполнен. */
    fun runIfNeeded(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getString(KEY_BUILD, null)
        val forced = prefs.getBoolean(KEY_FORCE, false)
        val current = buildId
        // «Сбросить локальный кэш и пересинхронизировать» (0.8.2.1): только офлайн-кэш Firestore, аккаунт и настройки остаются.
        if (prefs.getBoolean(KEY_CLEAR_CACHE, false)) {
            prefs.edit().putBoolean(KEY_CLEAR_CACHE, false).commit()
            runCatching { FirebaseFirestore.getInstance().clearPersistence() }
                .onSuccess { Log.i(TAG, "Офлайн-кэш Firestore очищен — данные подтянутся с сервера заново") }
                .onFailure { Log.w(TAG, "clearPersistence", it) }
            runCatching { Toast.makeText(context, "Локальный кэш очищен — синхронизируемся с сервером…", Toast.LENGTH_LONG).show() }
        }
        // Автосброс выключен — срабатывает только ручной («Сбросить всё» в «Разработчику»).
        if (!ENABLED && !forced) return false
        if (previous == current && !forced) return false

        var didReset = false
        if (previous != null || forced) {
            Log.w(TAG, "Новая сборка $current (была $previous, forced=$forced) — сбрасываем локальное состояние")
            didReset = true
            runCatching { FirebaseAuth.getInstance().signOut() }.onFailure { Log.w(TAG, "signOut", it) }
            runCatching { FirebaseFirestore.getInstance().clearPersistence() }.onFailure { Log.w(TAG, "clearPersistence", it) }
            clearDataStore(context)
            clearSharedPrefs(context)
            clearDirs(context)
            runCatching {
                val text = if (forced) "Состояние приложения сброшено" else "Новая сборка ${BuildConfig.GIT_SHA}: состояние приложения сброшено"
                Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            }
        }
        prefs.edit().putString(KEY_BUILD, current).putBoolean(KEY_FORCE, false).commit()
        return didReset
    }

    /**
     * Ручной сброс из «Режима разработчика»: ставим флаг и перезапускаем процесс —
     * чистка выполнится при старте, когда Firestore ещё не запущен (иначе кэш не очистить).
     */
    fun scheduleResetAndRestart(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_FORCE, true).commit()
        // Логин и пароль остаются подставленными на экране входа, но входить сами не будем — сброс нужен для чистого старта.
        app.duo.home.core.security.CredentialVault.markManualSignOut(context)
        runCatching { FirebaseAuth.getInstance().signOut() }
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (launch != null) context.startActivity(launch)
        Runtime.getRuntime().exit(0)
    }

    /**
     * Ручная пересинхронизация из «Разработчику»: ставим флаг и перезапускаем процесс — `clearPersistence()`
     * возможен только до старта Firestore. Вход, настройки и ключи шифрования не трогаем.
     */
    fun scheduleCacheClearAndRestart(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_CLEAR_CACHE, true).commit()
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (launch != null) context.startActivity(launch)
        Runtime.getRuntime().exit(0)
    }

    private fun clearDataStore(context: Context) {
        File(context.filesDir, "datastore").deleteRecursivelyQuietly()
    }

    private fun clearSharedPrefs(context: Context) {
        val dir = File(context.applicationInfo.dataDir, "shared_prefs")
        dir.listFiles()?.forEach { file ->
            val name = file.name.removeSuffix(".xml")
            if (keepPrefsPrefixes.any { name.startsWith(it) }) return@forEach
            runCatching { context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit() }
        }
    }

    private fun clearDirs(context: Context) {
        context.cacheDir.deleteRecursivelyQuietly(keepRoot = true)
        context.filesDir.listFiles()?.forEach { f ->
            // Каталог datastore уже удалён; остальные файлы приложения (например last_crash.txt) тоже чистим.
            if (f.name != "datastore") f.deleteRecursivelyQuietly()
        }
    }

    private fun File.deleteRecursivelyQuietly(keepRoot: Boolean = false) {
        if (!exists()) return
        runCatching {
            if (keepRoot) listFiles()?.forEach { it.deleteRecursively() } else deleteRecursively()
        }.onFailure { Log.w(TAG, "delete $path", it) }
    }
}
