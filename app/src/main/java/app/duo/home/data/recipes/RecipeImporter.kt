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

    /** Анти-спам импорта (Q9): общий на процесс троттлинг, см. [ImportThrottle]. */
    private val throttle = ImportThrottle()

    suspend fun import(url: String): Result<Recipe> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = ImportGuard.normalize(url)
            if (!throttle.tryAcquire()) {
                throw ImportException("Слишком часто — сделайте паузу: не чаще одного импорта в 5 секунд.")
            }
            ImportGuard.rejectReason(normalized)?.let { throw ImportException(it) }
            val doc = Jsoup.connect(normalized)
                .userAgent("Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.5")
                .referrer("https://www.google.com/")
                .timeout(20_000)
                .maxBodySize(3 * 1024 * 1024)
                .ignoreHttpErrors(false)
                .followRedirects(true)
                .get()
            RecipeHtmlParser.parse(doc, normalized) ?: throw ImportException("На этой странице не нашлось рецепта: нет списка ингредиентов и шагов. Попробуйте ссылку на сам рецепт (не на раздел) или добавьте вручную.")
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
        fromMicrodata(doc, url)?.let { return it }
        if (url.contains("russianfood.com")) fromRussianFood(doc, url)?.let { return it }
        return fromHeuristics(doc, url)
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

    // ------------------------------------------------------------ russianfood.com

    /**
     * russianfood.com не размечает рецепты schema.org: заголовок в `h1`, продукты в `table.ingr`
     * («Куриная грудка - 500 г»), шаги — абзацы в `div.step_n`, порции — «Продукты (на 4 порции)».
     */
    fun fromRussianFood(doc: Document, url: String): Recipe? {
        val title = doc.selectFirst("h1")?.text()?.let(::clean)?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.let(::clean)?.substringBefore(" на RussianFood")?.removePrefix("Рецепт: ")
            ?: return null
        val ingrTable = doc.selectFirst("table.ingr") ?: doc.select("table").firstOrNull { t -> t.text().contains("Продукты") }
        val ingredients = ingrTable?.select("tr")?.mapNotNull { tr ->
            if (tr.hasClass("ingr_title") || tr.selectFirst("th") != null) return@mapNotNull null
            val text = clean(tr.text())
            if (text.isBlank() || text.startsWith("Продукты") || text.length > 120) null else IngredientParser.parse(text)
        }.orEmpty().filter { it.name.isNotBlank() }
        val stepsDirect = doc.select("div.step_n p").map { clean(it.text()) }.ifEmpty { doc.select(".step_n").map { clean(it.text()) } }
            .filter { it.isNotBlank() && !it.startsWith("Фото") }.distinct()
        val steps = stepsDirect.ifEmpty { paragraphsAfter(doc, Regex("Пошаговый фото рецепт|Приготовление|Как приготовить", RegexOption.IGNORE_CASE)) }
        if (ingredients.isEmpty() && steps.isEmpty()) return null
        val pageText = doc.text()
        val portions = Regex("""на\s+(\d+)\s*(?:порци|персон|человек)""", RegexOption.IGNORE_CASE).find(ingrTable?.text() ?: pageText)?.groupValues?.get(1)?.toIntOrNull()
        val minutes = doc.select("[class*=time], [class*=cook], [itemprop=totalTime]").asSequence().map { it.text() }.mapNotNull(::minutesFromText).firstOrNull()
            ?: Regex("""(?:^|\s)(\d{1,3})\s*мин(?:\.|ут)?(?:\s|$)""").find(pageText.take(3000))?.groupValues?.get(1)?.toIntOrNull()
        val photo = doc.selectFirst("meta[property=og:image]")?.attr("abs:content")?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst("img#ingredient_img, .im_recipe img, a[href*=big_] img")?.let { it.attr("abs:src") }
        return Recipe(
            title = title,
            description = doc.selectFirst("meta[name=description], meta[property=og:description]")?.attr("content")?.let(::clean).orEmpty().take(400),
            photoUrl = photo.orEmpty(),
            ingredients = ingredients,
            steps = steps,
            sourceUrl = url,
            portions = portions?.takeIf { it in 1..50 } ?: 4,
            totalMinutes = minutes ?: 0,
            tags = tagsFromTitle(title),
        )
    }

    // ------------------------------------------------------------ эвристика для сайтов без разметки

    /** Любой сайт: `h1` + блок «Ингредиенты/Продукты/Состав» (список или таблица) + «Приготовление/Как готовить» (абзацы или список). */
    fun fromHeuristics(doc: Document, url: String): Recipe? {
        val title = doc.selectFirst("h1")?.text()?.let(::clean)?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.let(::clean)
            ?: return null
        val ingHeading = Regex("Ингредиенты|Продукты|Состав|Вам понадобится|Ingredients", RegexOption.IGNORE_CASE)
        val stepHeading = Regex("Приготовление|Как приготовить|Как готовить|Способ приготовления|Пошаговый|Инструкция|Instructions|Directions|Method", RegexOption.IGNORE_CASE)
        val ingredients = linesAfter(doc, ingHeading).map { IngredientParser.parse(it) }.filter { it.name.isNotBlank() && it.name.length < 80 }.take(40)
        val steps = paragraphsAfter(doc, stepHeading).take(40)
        if (ingredients.size < 2 || steps.isEmpty()) return null
        val pageText = doc.text()
        val portions = Regex("""(\d+)\s*(?:порци|персон|servings)""", RegexOption.IGNORE_CASE).find(pageText)?.groupValues?.get(1)?.toIntOrNull()
        return Recipe(
            title = title,
            description = doc.selectFirst("meta[name=description], meta[property=og:description]")?.attr("content")?.let(::clean).orEmpty().take(400),
            photoUrl = doc.selectFirst("meta[property=og:image]")?.attr("abs:content").orEmpty(),
            ingredients = ingredients,
            steps = steps,
            sourceUrl = url,
            portions = portions?.takeIf { it in 1..50 } ?: 2,
            totalMinutes = minutesFromText(pageText.take(4000)) ?: 0,
            tags = tagsFromTitle(title),
        )
    }

    /** Элемент-заголовок (h2–h4, b, strong, td, div с коротким текстом), подходящий под шаблон. */
    private fun heading(doc: Document, re: Regex): org.jsoup.nodes.Element? =
        doc.select("h2, h3, h4, h5, b, strong, legend, caption, th, td, div, p, span").firstOrNull { el ->
            val t = el.ownText().ifBlank { el.text() }.trim()
            t.length <= 40 && re.containsMatchIn(t)
        }

    /** Строки списка/таблицы после заголовка: ближайший `ul/ol/table` среди следующих соседей или внутри родителя. */
    private fun linesAfter(doc: Document, re: Regex): List<String> {
        val h = heading(doc, re) ?: return emptyList()
        var el: org.jsoup.nodes.Element? = h
        repeat(4) {
            val cur = el ?: return@repeat
            val container = cur.nextElementSiblings().firstOrNull { it.tagName() in setOf("ul", "ol", "table") || it.select("li, tr").isNotEmpty() }
                ?: cur.parent()?.takeIf { p -> p.select("li, tr").size >= 2 }
            if (container != null) {
                val items = container.select("li").ifEmpty { container.select("tr") }
                val lines = items.map { clean(it.text()) }.filter { it.isNotBlank() && it.length < 120 && !re.containsMatchIn(it) }
                if (lines.size >= 2) return lines
            }
            el = cur.parent()
        }
        return emptyList()
    }

    /** Абзацы/пункты после заголовка до следующего заголовка. */
    private fun paragraphsAfter(doc: Document, re: Regex): List<String> {
        val h = heading(doc, re) ?: return emptyList()
        var el: org.jsoup.nodes.Element? = h
        repeat(4) {
            val cur = el ?: return@repeat
            val out = mutableListOf<String>()
            for (sib in cur.nextElementSiblings()) {
                if (sib.tagName() in setOf("h1", "h2", "h3") && out.isNotEmpty()) break
                val items = sib.select("li").ifEmpty { sib.select("p") }
                val texts = (if (items.isNotEmpty()) items.map { it.text() } else listOf(sib.text())).map(::clean).filter { it.length > 15 }
                out += texts
                if (out.size > 40) break
            }
            val steps = out.distinct().filter { !it.startsWith("Фото") && !it.contains("поделиться", true) && !it.contains("Запомнить и", true) }
            if (steps.size >= 2) return steps
            el = cur.parent()
        }
        return emptyList()
    }

    private fun minutesFromText(text: String): Int? {
        val t = text.lowercase()
        val h = Regex("""(\d+(?:[.,]\d+)?)\s*(?:ч|час)""").find(t)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: 0.0
        val m = Regex("""(\d{1,3})\s*мин""").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val total = (h * 60).toInt() + m
        return total.takeIf { it in 1..(24 * 60) }
    }

    /** Теги по названию: «Борщ» → Суп, Обед; «Сырники» → Завтрак… */
    fun tagsFromTitle(title: String): List<String> {
        val t = title.lowercase()
        val tags = linkedSetOf<String>()
        fun has(vararg k: String) = k.any { t.contains(it) }
        if (has("суп", "борщ", "щи", "солянк", "уха", "рассольник", "харчо", "окрошк", "бульон")) { tags += "Суп"; tags += "Обед" }
        if (has("салат", "винегрет", "оливье")) tags += "Салат"
        if (has("курин", "куриц", "цыпл", "индей", "крыл")) tags += "Курица"
        if (has("говяд", "свин", "баран", "фарш", "котлет", "шашлык", "тефтел", "гуляш", "отбивн", "бужени")) tags += "Мясо"
        if (has("рыб", "лосос", "сёмг", "семг", "форел", "треск", "минтай", "скумбри", "горбуш", "кревет", "сельд")) tags += "Рыба"
        if (has("паста", "спагетти", "макарон", "лазань", "карбонар")) tags += "Паста"
        if (has("пирог", "пирож", "булоч", "хлеб", "кекс", "печень", "шарлотк", "хачапури", "самса", "беляш")) tags += "Выпечка"
        if (has("торт", "десерт", "мусс", "чизкейк", "тирамису", "мороже")) tags += "Десерт"
        if (has("каша", "овсян", "сырник", "блин", "оладь", "омлет", "яичниц", "запеканк", "гренк")) tags += "Завтрак"
        if (has("компот", "морс", "коктейл", "смузи", "лимонад", "кисел", "чай", "какао")) tags += "Напиток"
        if (has("пюре", "гарнир", "рис ", "гречк", "булгур", "картош", "картоф")) tags += "Гарнир"
        return tags.toList()
    }

    private fun clean(s: String): String = Jsoup.parse(s).text().replace('\u00a0', ' ').replace(Regex("""\s+"""), " ").trim()
}
