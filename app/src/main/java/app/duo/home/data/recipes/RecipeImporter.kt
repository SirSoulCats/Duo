package app.duo.home.data.recipes

import app.duo.home.data.model.IngredientParser
import app.duo.home.data.model.Recipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Импорт рецепта по ссылке: schema.org/Recipe из JSON-LD (так размечены почти все кулинарные сайты),
 * запасной вариант — микроданные `itemprop` и Open Graph.
 */
@Singleton
class RecipeImporter @Inject constructor() {

    suspend fun import(url: String): Result<Recipe> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = url.trim().let { if (it.startsWith("http")) it else "https://$it" }
            val doc = Jsoup.connect(normalized)
                .userAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Mobile Safari/537.36 DuoHome/0.5")
                .timeout(15_000)
                .followRedirects(true)
                .get()
            RecipeHtmlParser.parse(doc, normalized) ?: throw ImportException("На этой странице не нашлось рецепта. Попробуйте другую ссылку или добавьте вручную.")
        }.recoverCatching { e ->
            throw if (e is ImportException) e else ImportException(
                when {
                    e is java.net.UnknownHostException || e is java.net.SocketTimeoutException -> "Не удалось открыть ссылку: нет сети или сайт не отвечает."
                    e is org.jsoup.HttpStatusException -> "Сайт ответил ошибкой ${e.statusCode}. Иногда помогает открыть ссылку без параметров после «?»."
                    else -> "Не получилось прочитать страницу: ${e.message ?: "неизвестная ошибка"}"
                },
                e,
            )
        }
    }
}

class ImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Чистый парсер (без сети) — покрыт unit-тестами. */
object RecipeHtmlParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(html: String, url: String): Recipe? = parse(Jsoup.parse(html, url), url)

    fun parse(doc: Document, url: String): Recipe? {
        doc.select("script[type=application/ld+json]").forEach { script ->
            val text = script.data().trim()
            if (text.isEmpty()) return@forEach
            val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return@forEach
            findRecipe(root)?.let { obj -> fromJsonLd(obj, url)?.let { return it } }
        }
        return fromMicrodata(doc, url)
    }

    // ------------------------------------------------------------ JSON-LD

    private fun findRecipe(el: JsonElement): JsonObject? {
        when (el) {
            is JsonObject -> {
                if (isRecipeType(el["@type"])) return el
                (el["@graph"] as? JsonArray)?.forEach { child -> findRecipe(child)?.let { return it } }
                el["mainEntity"]?.let { child -> findRecipe(child)?.let { return it } }
            }
            is JsonArray -> el.forEach { child -> findRecipe(child)?.let { return it } }
            else -> Unit
        }
        return null
    }

    private fun isRecipeType(t: JsonElement?): Boolean = when (t) {
        is JsonPrimitive -> t.content.equals("Recipe", ignoreCase = true)
        is JsonArray -> t.any { it is JsonPrimitive && it.content.equals("Recipe", ignoreCase = true) }
        else -> false
    }

    private fun fromJsonLd(o: JsonObject, url: String): Recipe? {
        val title = o.str("name")?.let(::clean) ?: return null
        val ingredients = (o["recipeIngredient"] ?: o["ingredients"]).strings().map { IngredientParser.parse(clean(it)) }.filter { it.name.isNotBlank() }
        val steps = instructions(o["recipeInstructions"]).map(::clean).filter { it.isNotBlank() }
        if (ingredients.isEmpty() && steps.isEmpty()) return null
        val total = duration(o.str("totalTime"))
            ?: ((duration(o.str("prepTime")) ?: 0) + (duration(o.str("cookTime")) ?: 0)).takeIf { it > 0 }
            ?: 0
        return Recipe(
            title = title,
            description = o.str("description")?.let(::clean).orEmpty().take(400),
            photoUrl = imageUrl(o["image"]).orEmpty(),
            ingredients = ingredients,
            steps = steps,
            sourceUrl = url,
            portions = portions(o["recipeYield"]) ?: 2,
            totalMinutes = total,
            tags = guessTags(o),
        )
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        ?: (this[key] as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.content }

    private fun JsonElement?.strings(): List<String> = when (this) {
        is JsonArray -> mapNotNull { (it as? JsonPrimitive)?.content ?: (it as? JsonObject)?.str("text") ?: (it as? JsonObject)?.str("name") }
        is JsonPrimitive -> content.split("\n").map { it.trim() }.filter { it.isNotBlank() }
        else -> emptyList()
    }

    private fun instructions(el: JsonElement?): List<String> = when (el) {
        null -> emptyList()
        is JsonPrimitive -> splitSteps(el.content)
        is JsonArray -> el.flatMap { instructions(it) }
        is JsonObject -> {
            val type = (el["@type"] as? JsonPrimitive)?.content.orEmpty()
            when {
                type.equals("HowToSection", true) -> instructions(el["itemListElement"])
                type.equals("HowToStep", true) || el.containsKey("text") -> listOfNotNull(el.str("text") ?: el.str("name"))
                el.containsKey("itemListElement") -> instructions(el["itemListElement"])
                else -> listOfNotNull(el.str("name"))
            }
        }
    }

    private fun splitSteps(text: String): List<String> {
        val t = Jsoup.parse(text).text()
        val byLines = t.split(Regex("""\n+|(?<=[.!?])\s+(?=\d+[.)]\s)""")).map { it.trim() }.filter { it.isNotBlank() }
        return if (byLines.size > 1) byLines else t.split(Regex("""(?<=[.!?])\s+(?=[А-ЯA-Z])""")).map { it.trim() }.filter { it.length > 2 }
    }

    private fun imageUrl(el: JsonElement?): String? = when (el) {
        is JsonPrimitive -> el.content
        is JsonArray -> el.firstOrNull()?.let(::imageUrl)
        is JsonObject -> el.str("url") ?: el.str("contentUrl")
        else -> null
    }?.takeIf { it.startsWith("http") }

    private fun portions(el: JsonElement?): Int? {
        val s = when (el) {
            is JsonPrimitive -> el.content
            is JsonArray -> el.firstOrNull()?.let { (it as? JsonPrimitive)?.content }
            else -> null
        } ?: return null
        return Regex("""\d+""").find(s)?.value?.toIntOrNull()?.takeIf { it in 1..50 }
    }

    /** ISO 8601 длительность: PT1H30M, PT45M, P0DT0H20M → минуты. */
    fun duration(iso: String?): Int? {
        if (iso.isNullOrBlank()) return null
        val m = Regex("""P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""", RegexOption.IGNORE_CASE).matchEntire(iso.trim()) ?: return null
        val d = m.groupValues[1].toIntOrNull() ?: 0
        val h = m.groupValues[2].toIntOrNull() ?: 0
        val min = m.groupValues[3].toIntOrNull() ?: 0
        return (d * 24 * 60 + h * 60 + min).takeIf { it > 0 }
    }

    private fun guessTags(o: JsonObject): List<String> {
        val tags = linkedSetOf<String>()
        val cat = (o["recipeCategory"].strings() + o["keywords"].strings().flatMap { it.split(",") }).map { it.trim().lowercase() }
        cat.forEach { c ->
            when {
                c.contains("завтрак") || c.contains("breakfast") -> tags += "Завтрак"
                c.contains("суп") || c.contains("soup") -> tags += "Суп"
                c.contains("салат") || c.contains("salad") -> tags += "Салат"
                c.contains("десерт") || c.contains("dessert") -> tags += "Десерт"
                c.contains("выпечк") || c.contains("baking") -> tags += "Выпечка"
                c.contains("паста") || c.contains("pasta") -> tags += "Паста"
                c.contains("закуск") || c.contains("appetizer") -> tags += "Закуска"
                c.contains("напит") || c.contains("drink") -> tags += "Напиток"
                c.contains("вегетар") || c.contains("vegetarian") -> tags += "Вегетарианское"
                c.contains("гарнир") || c.contains("side") -> tags += "Гарнир"
            }
        }
        return tags.toList()
    }

    // ------------------------------------------------------------ microdata / fallback

    private fun fromMicrodata(doc: Document, url: String): Recipe? {
        val scope = doc.selectFirst("[itemtype*=schema.org/Recipe]") ?: return null
        val title = scope.selectFirst("[itemprop=name]")?.text()?.let(::clean)
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.let(::clean) ?: return null
        val ingredients = scope.select("[itemprop=recipeIngredient], [itemprop=ingredients]").map { IngredientParser.parse(clean(it.text())) }.filter { it.name.isNotBlank() }
        val steps = scope.select("[itemprop=recipeInstructions]").flatMap { el ->
            val items = el.select("li, p")
            if (items.isNotEmpty()) items.map { it.text() } else listOf(el.text())
        }.map(::clean).filter { it.isNotBlank() }
        if (ingredients.isEmpty() && steps.isEmpty()) return null
        return Recipe(
            title = title,
            photoUrl = (scope.selectFirst("[itemprop=image]")?.let { it.attr("abs:src").ifBlank { it.attr("abs:content") } }
                ?: doc.selectFirst("meta[property=og:image]")?.attr("abs:content")).orEmpty(),
            ingredients = ingredients,
            steps = steps,
            sourceUrl = url,
            portions = scope.selectFirst("[itemprop=recipeYield]")?.text()?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() } ?: 2,
            totalMinutes = duration(scope.selectFirst("[itemprop=totalTime]")?.attr("content")) ?: 0,
        )
    }

    private fun clean(s: String): String = Jsoup.parse(s).text().replace('\u00a0', ' ').replace(Regex("""\s+"""), " ").trim()
}
