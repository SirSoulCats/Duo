package app.duo.home.domain.repository

import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.Recipe
import kotlinx.coroutines.flow.Flow

interface RecipeRepository {
    fun observeRecipes(familyId: String): Flow<List<Recipe>>
    suspend fun add(familyId: String, recipe: Recipe): Result<Recipe>

    /** Массовое добавление (каталог) одним WriteBatch; возвращает сохранённые рецепты с id. */
    suspend fun addAll(familyId: String, recipes: List<Recipe>): Result<List<Recipe>>
    suspend fun update(familyId: String, recipe: Recipe): Result<Unit>
    suspend fun delete(familyId: String, recipeId: String): Result<Unit>
    /** «Приготовили»: timesCooked+1, lastCookedAt. */
    suspend fun markCooked(familyId: String, recipeId: String): Result<Unit>

    /** План меню в диапазоне дат (включительно, ISO yyyy-MM-dd). */
    fun observeMenu(familyId: String, fromIso: String, toIso: String): Flow<List<MenuPlanEntry>>
    suspend fun setMenu(familyId: String, entry: MenuPlanEntry): Result<Unit>

    /** Автоменю: все ячейки одним WriteBatch. */
    suspend fun setMenuAll(familyId: String, entries: List<MenuPlanEntry>): Result<Int>
    suspend fun clearMenu(familyId: String, entryId: String): Result<Unit>

    /** «Очистить меню»: день или неделя одним WriteBatch. */
    suspend fun clearMenuMany(familyId: String, entryIds: Collection<String>): Result<Int>
}
