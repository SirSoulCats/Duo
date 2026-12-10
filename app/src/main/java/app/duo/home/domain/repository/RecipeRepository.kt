package app.duo.home.domain.repository

import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.Recipe
import kotlinx.coroutines.flow.Flow

interface RecipeRepository {
    fun observeRecipes(familyId: String): Flow<List<Recipe>>
    suspend fun add(familyId: String, recipe: Recipe): Result<Recipe>
    suspend fun update(familyId: String, recipe: Recipe): Result<Unit>
    suspend fun delete(familyId: String, recipeId: String): Result<Unit>
    /** «Приготовили»: timesCooked+1, lastCookedAt. */
    suspend fun markCooked(familyId: String, recipeId: String): Result<Unit>

    /** План меню в диапазоне дат (включительно, ISO yyyy-MM-dd). */
    fun observeMenu(familyId: String, fromIso: String, toIso: String): Flow<List<MenuPlanEntry>>
    suspend fun setMenu(familyId: String, entry: MenuPlanEntry): Result<Unit>
    suspend fun clearMenu(familyId: String, entryId: String): Result<Unit>
}
