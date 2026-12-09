package app.duo.home.core.util

import android.content.Context
import android.os.Build
import app.duo.home.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Простейший локальный отчёт о сбое (без сторонних сервисов, 0 ₽):
 * необработанное исключение записывается в файл, а при следующем запуске показывается
 * диалог с текстом ошибки и кнопкой «Скопировать» — так сбой можно переслать разработчику.
 */
object CrashReporter {
    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { write(app, thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun write(context: Context, thread: Thread, throwable: Throwable) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val text = buildString {
            appendLine("Duo ${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA}) · $time")
            appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Поток: ${thread.name}")
            appendLine()
            append(sw.toString())
        }
        File(context.filesDir, FILE_NAME).writeText(text)
    }

    /** Текст последнего сбоя, если он был. */
    fun pending(context: Context): String? =
        File(context.filesDir, FILE_NAME).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
    }
}
