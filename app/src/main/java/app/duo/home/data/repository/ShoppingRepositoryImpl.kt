package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.PurchaseHistoryItem
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingItem
import app.duo.home.domain.repository.ShoppingRepository
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ShoppingRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
) : ShoppingRepository {

    private fun family(familyId: String) = db.collection(FirestorePaths.FAMILIES).document(familyId)
    private fun items(familyId: String): CollectionReference = family(familyId).collection(FirestorePaths.SHOPPING_ITEMS)
    private fun history(familyId: String): CollectionReference = family(familyId).collection(FirestorePaths.PURCHASE_HISTORY)
    private fun pantry(familyId: String): CollectionReference = family(familyId).collection(FirestorePaths.PANTRY)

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

    // ---------- Список ----------

    override fun observeItems(familyId: String): Flow<List<ShoppingItem>> = items(familyId).observeList()

    override suspend fun add(familyId: String, item: ShoppingItem): Result<ShoppingItem> = runCatching {
        val ref = items(familyId).document()
        val saved = item.copy(
            id = ref.id,
            category = item.category.ifBlank { ShoppingCatalog.guessDepartment(item.name) },
            createdAt = Dates.now(),
        )
        ref.set(saved).await()
        saved
    }

    override suspend fun update(familyId: String, item: ShoppingItem): Result<Unit> = runCatching {
        items(familyId).document(item.id).set(item).await()
    }

    override suspend fun delete(familyId: String, itemId: String): Result<Unit> = runCatching {
        items(familyId).document(itemId).delete().await()
    }

    override suspend fun setChecked(familyId: String, item: ShoppingItem, checked: Boolean, byUid: String): Result<Unit> = runCatching {
        items(familyId).document(item.id).set(
            mapOf(
                "checked" to checked,
                "checkedByUid" to if (checked) byUid else "",
                "checkedAt" to if (checked) Dates.now() else null,
            ),
            SetOptions.merge(),
        ).await()
    }

    override suspend fun clearChecked(familyId: String, items: List<ShoppingItem>, byUid: String, toPantry: Boolean): Result<Int> = runCatching {
        val bought = items.filter { it.checked }
        if (bought.isEmpty()) return@runCatching 0
        val now = Dates.now()
        val today = LocalDate.now()
        val batch = db.batch()
        bought.forEach { item ->
            batch.delete(items(familyId).document(item.id))
            val key = historyKey(item.name)
            batch.set(
                history(familyId).document(key),
                mapOf(
                    "name" to item.name.trim(),
                    "category" to item.category.ifBlank { ShoppingCatalog.guessDepartment(item.name) },
                    "lastBoughtAt" to now,
                    "buyCount" to FieldValue.increment(1),
                ),
                SetOptions.merge(),
            )
            if (toPantry) {
                val category = item.category.ifBlank { ShoppingCatalog.guessDepartment(item.name) }
                ShoppingCatalog.defaultExpiryDays(category)?.let { days ->
                    val ref = pantry(familyId).document()
                    batch.set(
                        ref,
                        PantryItem(
                            id = ref.id,
                            name = item.name.trim(),
                            quantity = item.quantity,
                            unit = item.unit,
                            category = category,
                            expiresAt = today.plusDays(days.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                            addedByUid = byUid,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                }
            }
        }
        batch.commit().await()
        bought.size
    }

    override fun observeHistory(familyId: String): Flow<List<PurchaseHistoryItem>> = history(familyId).observeList()

    // ---------- Холодильник ----------

    override fun observePantry(familyId: String): Flow<List<PantryItem>> = pantry(familyId).observeList()

    override suspend fun addPantry(familyId: String, item: PantryItem): Result<PantryItem> = runCatching {
        val ref = pantry(familyId).document()
        val now = Dates.now()
        val saved = item.copy(id = ref.id, category = item.category.ifBlank { ShoppingCatalog.guessDepartment(item.name) }, createdAt = now, updatedAt = now)
        ref.set(saved).await()
        saved
    }

    override suspend fun updatePantry(familyId: String, item: PantryItem): Result<Unit> = runCatching {
        pantry(familyId).document(item.id).set(item.copy(updatedAt = Dates.now())).await()
    }

    override suspend fun deletePantry(familyId: String, itemId: String): Result<Unit> = runCatching {
        pantry(familyId).document(itemId).delete().await()
    }

    companion object {
        /** Документ истории — по нормализованному названию, чтобы «Молоко» и «молоко » считались одним продуктом. */
        fun historyKey(name: String): String =
            name.trim().lowercase().replace('ё', 'е').replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_').ifBlank { "item" }.take(100)
    }
}
