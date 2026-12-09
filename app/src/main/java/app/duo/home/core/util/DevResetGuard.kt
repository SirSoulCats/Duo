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
    /** Выключить после Фазы 3 (см. ROADMAP). */
    const val ENABLED: Boolean = true

    private const val TAG = "DevResetGuard"
    private const val PREFS = "duo_dev_reset"
    private const val KEY_BUILD = "build"

    /** Префиксы SharedPreferences, которые принадлежат Firebase/Google и чистятся их SDK самостоятельно. */
    private val keepPrefsPrefixes = listOf("com.google", "FirebaseApp", "FirebaseHeartBeat", "WebView", "androidx.work", PREFS)

    val buildId: String get() = "${BuildConfig.VERSION_CODE}-${BuildConfig.GIT_SHA}"

    /** @return true, если сброс был выполнен. */
    fun runIfNeeded(context: Context): Boolean {
        if (!ENABLED) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getString(KEY_BUILD, null)
        val current = buildId
        if (previous == current) return false

        var didReset = false
        if (previous != null) {
            Log.w(TAG, "Новая сборка $current (была $previous) — сбрасываем локальное состояние")
            didReset = true
            runCatching { FirebaseAuth.getInstance().signOut() }.onFailure { Log.w(TAG, "signOut", it) }
            runCatching { FirebaseFirestore.getInstance().clearPersistence() }.onFailure { Log.w(TAG, "clearPersistence", it) }
            clearDataStore(context)
            clearSharedPrefs(context)
            clearDirs(context)
            runCatching {
                Toast.makeText(context, "Новая сборка ${BuildConfig.GIT_SHA}: состояние приложения сброшено", Toast.LENGTH_LONG).show()
            }
        }
        prefs.edit().putString(KEY_BUILD, current).commit()
        return didReset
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
