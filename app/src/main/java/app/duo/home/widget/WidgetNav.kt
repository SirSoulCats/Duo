package app.duo.home.widget

/**
 * Диплинки «Универсального виджета 2.0» → маршруты приложения.
 *
 * Каждая кнопка перехода виджета несёт уникальный `intent.data` вида `duo://widget_nav/{route}`:
 * без этого Android склеивает PendingIntent-ы с одинаковым action/component и тап по разным
 * разделам открывает один и тот же (обычно «Задачи») — классический баг оболочек
 * MagicOS / XOS / One UI / HyperOS.
 *
 * Разбор строки живёт отдельно от Android-классов, чтобы юнит-тесты гоняли его на JVM без робота.
 */
object WidgetNav {

    const val SCHEME = "duo"
    const val HOST = "widget_nav"
    const val PREFIX = "$SCHEME://$HOST/"

    /** Все маршруты, которые понимает приложение (включая диплинки уведомлений). */
    val ROUTES: Set<String> = setOf(
        "today",
        "tasks",
        "house",
        "house/shopping",
        "house/recipes",
        "house/parcels",
        "finance",
        "more",
        "kitchen",
    )

    /** Уникальный URI для `Intent.data` кнопки виджета. */
    fun uri(route: String): String = PREFIX + route

    /**
     * Принимает и полный URI (`duo://widget_nav/house/shopping`), и «голый» маршрут из
     * уведомлений (`today`). Возвращает маршрут из [ROUTES] или null для чужих ссылок.
     */
    fun parse(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val route = if (trimmed.startsWith(PREFIX, ignoreCase = true)) {
            trimmed.substring(PREFIX.length).substringBefore('?').substringBefore('#')
        } else {
            trimmed
        }
        return route.takeIf { it in ROUTES }
    }

    /** Раздел «Дома» для маршрута (null — раздел не нужен, открывается сама сетка «Дома»). */
    fun houseSection(route: String): String? = when (route) {
        "house/shopping", "kitchen" -> "shopping"
        "house/recipes" -> "recipes"
        "house/parcels" -> "parcels"
        else -> null
    }
}
