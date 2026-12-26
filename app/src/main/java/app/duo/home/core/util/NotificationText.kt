package app.duo.home.core.util

/**
 * Сборка сырого текста пуша для локальных парсеров (промокоды, посылки).
 * Вынесено из обоих коллекторов (Пакет C, C2), чтобы склейка была одной
 * чистой и тестируемой на JVM: заголовок и текст обрезаются, пустые
 * выбрасываются, части соединяются через « — ».
 */
object NotificationText {

    fun joinTitleBody(title: String?, body: String?): String =
        listOfNotNull(title?.trim(), body?.trim()).filter { it.isNotEmpty() }.joinToString(" — ")
}
