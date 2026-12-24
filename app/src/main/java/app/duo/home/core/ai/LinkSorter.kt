package app.duo.home.core.ai

import app.duo.home.core.util.SmartClipboard
import app.duo.home.data.model.SavedLink
import app.duo.home.domain.repository.DashboardRepository
import java.net.URI

/** Локальная категоризация ссылок по хосту и URL; сеть и внешние модели не используются. */
object LinkSorter {

    /** Закрытый список — совпадает с категориями SavedLink. */
    val CATEGORIES = setOf("рецепт", "покупка", "свидание", "мем", "другое")

    /** Одно слово или короткое текстовое значение из списка → категория; мусор → null. */
    fun parseCategory(text: String?): String? {
        val t = text?.trim()?.trim('"', '\'', '.', ',', ';', '!', '?', ' ', '\n')?.lowercase() ?: return null
        if (t in CATEGORIES) return t
        if (t.length <= 30) CATEGORIES.firstOrNull { t.endsWith(it) || t.startsWith("$it ") || t.contains(": $it") }?.let { return it }
        return null
    }

    /**
     * Заполняет категорию ссылки локальной эвристикой. Уже выбранную пользователем
     * категорию не перезаписываем; при отсутствии хоста или пустом идентификаторе ничего не меняем.
     */
    suspend fun refine(dashboard: DashboardRepository, familyId: String, link: SavedLink): Boolean {
        if (link.id.isBlank() || familyId.isBlank()) return false
        if (link.category.isNotBlank() && link.category != "другое") return false
        val host = runCatching { URI(link.url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
        if (host.isBlank()) return false
        val category = SmartClipboard.guessLinkCategory(host, link.url)
        if (category == link.category) return false
        return dashboard.updateLink(familyId, link.copy(category = category)).isSuccess
    }
}
