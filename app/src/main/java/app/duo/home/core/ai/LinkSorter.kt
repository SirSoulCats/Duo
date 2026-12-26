package app.duo.home.core.ai

import app.duo.home.data.model.SavedLink
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.core.util.TextLimits
import app.duo.home.domain.repository.DashboardRepository
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/**
 * Сортировщик ссылок: Gemini смотрит URL и заголовок и выбирает
 * категорию из закрытого списка. Без ключа — молча ничего не меняется
 * (ссылка остаётся на хост-эвристике из [app.duo.home.core.util.SmartClipboard.guessLinkCategory]).
 * Structured output через function calling ([decl]/[parseArgs], исследование 23.12 §2.1).
 */
object LinkSorter {

    /** Закрытый список — совпадает с категориями SavedLink. */
    val CATEGORIES = setOf("рецепт", "покупка", "свидание", "мем", "другое")

    fun prompt(url: String, title: String): String = buildString {
        appendLine("Сортируй ссылку пары в приложение Duo. Категории: рецепт, покупка, свидание, мем, другое.")
        // B4: заголовок страницы/URL могут быть аномально длинными — единый cap.
        appendLine("URL: ${url.take(TextLimits.INPUT_MAX)}")
        appendLine("Заголовок: ${title.take(TextLimits.INPUT_MAX)}")
        append("Вызови функцию categorize_link ровно с одной категорией из списка, без пояснений.")
    }

    /** Схема function calling: enum категорий — модель физически не может выйти за список. */
    fun decl(): GeminiClient.FunctionDecl = GeminiClient.FunctionDecl(
        name = "categorize_link",
        description = "Выбрать категорию ссылки пары из закрытого списка",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject().put(
                    "category",
                    JSONObject()
                        .put("type", "string")
                        .put("enum", JSONArray(CATEGORIES.toList()))
                        .put("description", "Категория ссылки"),
                ),
            )
            .put("required", JSONArray().put("category")),
    )

    /** Разбор аргументов functionCall; категория вне списка → null (оставляем как было). */
    fun parseArgs(args: JSONObject?): String? =
        args?.optString("category")?.trim()?.lowercase()?.takeIf { it in CATEGORIES }

    /** Одно слово из списка → категория; мусор → null (оставляем как было). Legacy-путь. */
    fun parseCategory(text: String?): String? {
        val t = text?.trim()?.trim('"', '\'', '.', ',', ';', '!', '?', ' ', '\n')?.lowercase() ?: return null
        if (t in CATEGORIES) return t
        // модель иногда отвечает «категория: покупка» — берём короткий ответ с вхождением
        if (t.length <= 30) CATEGORIES.firstOrNull { t.endsWith(it) || t.startsWith("$it ") || t.contains(": $it") }?.let { return it }
        return null
    }

    /**
     * Фоновое уточнение категории после сохранения ссылки. true — категория обновлена.
     * Требует ключ Gemini; ошибки сети/квоты глотаем (ссылка остаётся с прежней категорией).
     */
    suspend fun refine(dashboard: DashboardRepository, localState: LocalStatePreferences, familyId: String, link: SavedLink): Boolean {
        if (link.id.isBlank() || familyId.isBlank()) return false
        val key = localState.geminiApiKey.first().trim()
        if (key.isEmpty()) return false
        val args = GeminiClient.callFunction(prompt(link.url, link.title), decl(), key) ?: return false
        val category = parseArgs(args) ?: return false
        if (category == link.category) return false
        return dashboard.updateLink(familyId, link.copy(category = category)).isSuccess
    }
}
