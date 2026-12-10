package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.Recipe
import app.duo.home.domain.repository.RecipeRepository
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RecipeRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
) : RecipeRepository {

    private fun family(familyId: String) = db.collection(FirestorePaths.FAMILIES).document(familyId)
    private fun recipes(familyId: String): CollectionReference = family(familyId).collection(FirestorePaths.RECIPES)
    private fun menu(familyId: String): CollectionReference = family(familyId).collection(FirestorePaths.MENU_PLAN)

    private inline fun <reified T : Any> Query.observeList(): Flow<List<T>> = callbackFlow {
        val reg = addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(emptyList())
                return@addSnapshotListener
            }
            trySend(snapshot?.documents?.mapNotNull { it.toObjectOrNull<T>() }.orEmpty())
        }
        awaitClose { reg.remove() }
    }

    override fun observeRecipes(familyId: String): Flow<List<Recipe>> = recipes(familyId).observeList()

    override suspend fun add(familyId: String, recipe: Recipe): Result<Recipe> = runCatching {
        val ref = recipes(familyId).document()
        val now = Dates.now()
        val saved = recipe.copy(id = ref.id, createdAt = now, updatedAt = now)
        ref.set(saved).await()
        saved
    }

    override suspend fun addAll(familyId: String, recipes: List<Recipe>): Result<List<Recipe>> = runCatching {
        val now = Dates.now()
        val saved = ArrayList<Recipe>(recipes.size)
        recipes.chunked(ShoppingRepositoryImpl.BATCH_LIMIT).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { r ->
                val ref = recipes(familyId).document()
                val item = r.copy(id = ref.id, createdAt = now, updatedAt = now)
                batch.set(ref, item)
                saved += item
            }
            batch.commit().await()
        }
        saved
    }

    override suspend fun update(familyId: String, recipe: Recipe): Result<Unit> = runCatching {
        recipes(familyId).document(recipe.id).set(recipe.copy(updatedAt = Dates.now())).await()
    }

    override suspend fun delete(familyId: String, recipeId: String): Result<Unit> = runCatching {
        recipes(familyId).document(recipeId).delete().await()
    }

    override suspend fun markCooked(familyId: String, recipeId: String): Result<Unit> = runCatching {
        recipes(familyId).document(recipeId)
            .update(mapOf("timesCooked" to FieldValue.increment(1), "lastCookedAt" to Dates.now()))
            .await()
    }

    override fun observeMenu(familyId: String, fromIso: String, toIso: String): Flow<List<MenuPlanEntry>> =
        menu(familyId).whereGreaterThanOrEqualTo("date", fromIso).whereLessThanOrEqualTo("date", toIso).observeList()

    override suspend fun setMenu(familyId: String, entry: MenuPlanEntry): Result<Unit> = runCatching {
        val id = entry.id.ifBlank { MenuPlanEntry.idFor(entry.date, app.duo.home.data.model.MealType.of(entry.mealType)) }
        menu(familyId).document(id).set(entry.copy(id = id, updatedAt = Dates.now())).await()
    }

    override suspend fun setMenuAll(familyId: String, entries: List<MenuPlanEntry>): Result<Int> = runCatching {
        val now = Dates.now()
        entries.chunked(ShoppingRepositoryImpl.BATCH_LIMIT).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { entry ->
                val id = entry.id.ifBlank { MenuPlanEntry.idFor(entry.date, app.duo.home.data.model.MealType.of(entry.mealType)) }
                batch.set(menu(familyId).document(id), entry.copy(id = id, updatedAt = now))
            }
            batch.commit().await()
        }
        entries.size
    }

    override suspend fun clearMenu(familyId: String, entryId: String): Result<Unit> = runCatching {
        menu(familyId).document(entryId).delete().await()
    }

    override suspend fun clearMenuMany(familyId: String, entryIds: Collection<String>): Result<Int> = runCatching {
        val ids = entryIds.distinct()
        ids.chunked(ShoppingRepositoryImpl.BATCH_LIMIT).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(menu(familyId).document(it)) }
            batch.commit().await()
        }
        ids.size
    }
}
