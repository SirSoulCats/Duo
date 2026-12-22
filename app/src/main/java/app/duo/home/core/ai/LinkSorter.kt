package app.duo.home.core.ai

import app.duo.home.data.model.SavedLink
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.DashboardRepository
import kotlinx.coroutines.flow.first

/**
 * Сортировщик ссылок (Фаза 10): Gemini смотрит URL и заголовок и выбирает
 * категорию из закрытого списка. Без ключа — молча ничего не меняется
 * (ссылка остаётся на хост-эвристике из [app.duo.home.core.util.SmartClipboard.guessLinkCategory]).
 */
object LinkSorter {

    /** Закрытый список — совпадает с категориями SavedLink. */
    val CATEGORIES = setOf("рецепт", "покупка", "свидание", "мем", "другое")

    fun prompt(url: String, title: String): String = buildString {
        appendLine("Сортируй ссылку пары в приложение Duo. Категории: рецепт, покупка, свидание, мем, другое.")
        appendLine("URL: $url")
        appendLine("Заголовок: $title")
        append("Ответь ровно одним словом-категорией из списка, без пояснений.")
    }

    /** Одно слово из списка → категория; мусор → null (оставляем как было). */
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
        val out = GeminiClient.generate(prompt(link.url, link.title), key) ?: return false
        val category = parseCategory(out) ?: return false
        if (category == link.category) return false
        return dashboard.updateLink(familyId, link.copy(category = category)).isSuccess
    }
}
