package app.duo.home.data.model

/**
 * Встроенный каталог проверенных домашних рецептов (русская и кухни СНГ): 12 разделов, 130+ блюд.
 * Данные лежат в сгенерированном [RecipeCatalogData], картинки — в `assets/recipes/<id>.webp`.
 */
object RecipeCatalog {
    data class Section(val title: String, val emoji: String, val recipes: List<CatalogRecipe>)

    data class CatalogRecipe(val id: String, val section: String, val recipe: Recipe) {
        val hasPhoto: Boolean get() = recipe.photoUrl.isNotBlank()
    }

    /** Префикс источника — по нему узнаём «свои» рецепты из каталога. */
    const val SOURCE_PREFIX = "duo://catalog/"
    private const val ASSET_PREFIX = "file:///android_asset/recipes/"

    val sections: List<Section> by lazy {
        RecipeCatalogData.sections.map { s ->
            Section(s.title, s.emoji, s.entries.map { e -> CatalogRecipe(e.id, s.title, toRecipe(e, s)) })
        }
    }

    val all: List<CatalogRecipe> by lazy { sections.flatMap { it.recipes } }

    fun byId(id: String): CatalogRecipe? = all.firstOrNull { it.id == id }

    /** Id каталога для сохранённого рецепта (по sourceUrl). */
    fun idOf(recipe: Recipe): String? = recipe.sourceUrl.takeIf { it.startsWith(SOURCE_PREFIX) }?.removePrefix(SOURCE_PREFIX)

    /** Какие рецепты каталога уже есть в семейной книге (по id источника или по названию). */
    fun alreadyAdded(library: List<Recipe>): Set<String> {
        val ids = library.mapNotNull(::idOf).toSet()
        val titles = library.map { it.title.trim().lowercase() }.toSet()
        return all.filter { it.id in ids || it.recipe.title.lowercase() in titles }.map { it.id }.toSet()
    }

    private fun toRecipe(e: RecipeCatalogData.Entry, s: RecipeCatalogData.Section): Recipe {
        val tags = e.tags.split(',').map { it.trim() }.filter { it.isNotBlank() }.distinct()
        return Recipe(
            title = e.title,
            description = "${s.emoji} ${s.title} · из каталога Duo",
            photoUrl = if (e.id in RecipeCatalogData.withPhoto) "$ASSET_PREFIX${e.id}.webp" else "",
            ingredients = e.ingredients.split('|').map { IngredientParser.parse(it.trim()) }.filter { it.name.isNotBlank() },
            steps = e.steps.split('|').map { it.trim() }.filter { it.isNotBlank() },
            sourceUrl = "$SOURCE_PREFIX${e.id}",
            portions = e.portions,
            totalMinutes = e.minutes,
            tags = tags,
        )
    }
}
