package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.PurchaseHistoryItem
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.StockKind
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
    private fun stock(familyId: String, collection: String): CollectionReference = family(familyId).collection(collection)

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

    override suspend fun addAll(familyId: String, items: List<ShoppingItem>): Result<Int> = runCatching {
        if (items.isEmpty()) return@runCatching 0
        val now = Dates.now()
        items.chunked(BATCH_LIMIT).forEach { chunk ->
            val batch = db.batch()
            chunk.forEachIndexed { i, item ->
                val ref = items(familyId).document()
                batch.set(ref, item.copy(id = ref.id, category = item.category.ifBlank { ShoppingCatalog.guessDepartment(item.name) }, createdAt = now + i))
            }
            batch.commit().await()
        }
        items.size
    }

    override suspend fun update(familyId: String, item: ShoppingItem): Result<Unit> = runCatching {
        items(familyId).document(item.id).set(item).await()
    }

    override suspend fun delete(familyId: String, itemId: String): Result<Unit> = runCatching {
        items(familyId).document(itemId).delete().await()
    }

    override suspend fun deleteMany(familyId: String, itemIds: Collection<String>): Result<Int> = runCatching {
        val ids = itemIds.distinct()
        ids.chunked(BATCH_LIMIT).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(items(familyId).document(it)) }
            batch.commit().await()
        }
        ids.size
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

    override suspend fun clearChecked(familyId: String, items: List<ShoppingItem>, byUid: String, toStock: Boolean): Result<Int> = runCatching {
        val bought = items.filter { it.checked }
        if (bought.isEmpty()) return@runCatching 0
        val now = Dates.now()
        val today = LocalDate.now()
        // Каждая позиция — до трёх операций (удалить, история, запасы): режем на пачки, чтобы не упереться в лимит WriteBatch.
        bought.chunked(BATCH_LIMIT / 3).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { item ->
                batch.delete(items(familyId).document(item.id))
                val category = item.category.ifBlank { ShoppingCatalog.guessDepartment(item.name) }
                batch.set(
                    history(familyId).document(historyKey(item.name)),
                    mapOf(
                        "name" to item.name.trim(),
                        "category" to category,
                        "lastBoughtAt" to now,
                        "buyCount" to FieldValue.increment(1),
                    ),
                    SetOptions.merge(),
                )
                if (toStock) {
                    val kind = ShoppingCatalog.stockFor(category)
                    // Ф11: срок из позиции (голос/каталог), иначе — стандарт отдела.
                    val days = if (kind == StockKind.FOOD) item.expiryDays ?: ShoppingCatalog.defaultExpiryDays(category) else null
                    val ref = stock(familyId, kind.collection).document()
                    batch.set(
                        ref,
                        PantryItem(
                            id = ref.id,
                            name = item.name.trim(),
                            quantity = item.quantity,
                            unit = item.unit,
                            category = category,
                            expiresAt = days?.let { today.plusDays(it.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() },
                            note = item.note,
                            addedByUid = byUid,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                }
            }
            batch.commit().await()
        }
        bought.size
    }

    override fun observeHistory(familyId: String): Flow<List<PurchaseHistoryItem>> = history(familyId).observeList()

    // ---------- Запасы: Продукты / Бытовая химия / Аптечка ----------

    override fun observePantry(familyId: String, collection: String): Flow<List<PantryItem>> = stock(familyId, collection).observeList()

    override suspend fun addPantry(familyId: String, item: PantryItem, collection: String): Result<PantryItem> = runCatching {
        val ref = stock(familyId, collection).document()
        val now = Dates.now()
        val saved = item.copy(id = ref.id, category = item.category.ifBlank { ShoppingCatalog.guessDepartment(item.name) }, createdAt = now, updatedAt = now)
        ref.set(saved).await()
        saved
    }

    override suspend fun updatePantry(familyId: String, item: PantryItem, collection: String): Result<Unit> = runCatching {
        stock(familyId, collection).document(item.id).set(item.copy(updatedAt = Dates.now())).await()
    }

    override suspend fun deletePantry(familyId: String, itemId: String, collection: String): Result<Unit> = runCatching {
        stock(familyId, collection).document(itemId).delete().await()
    }

    override suspend fun deletePantryMany(familyId: String, itemIds: Collection<String>, collection: String): Result<Int> = runCatching {
        val ids = itemIds.distinct()
        ids.chunked(BATCH_LIMIT).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(stock(familyId, collection).document(it)) }
            batch.commit().await()
        }
        ids.size
    }

    /** Ф3: перенос между отделами одним батчем — документ в целевой коллекции (тот же id), исходный удалён. */
    override suspend fun movePantry(familyId: String, item: PantryItem, fromCollection: String, toCollection: String): Result<Unit> = runCatching {
        if (item.id.isBlank()) return@runCatching
        val batch = db.batch()
        batch.set(stock(familyId, toCollection).document(item.id), item.copy(updatedAt = Dates.now()))
        batch.delete(stock(familyId, fromCollection).document(item.id))
        batch.commit().await()
    }

    override suspend fun stockToShopping(familyId: String, item: PantryItem, collection: String, byUid: String, removeFromStock: Boolean): Result<Unit> = runCatching {
        val batch = db.batch()
        val ref = items(familyId).document()
        batch.set(
            ref,
            ShoppingItem(
                id = ref.id,
                name = item.name,
                quantity = 1.0,
                unit = item.unit,
                category = item.category.ifBlank { ShoppingCatalog.guessDepartment(item.name) },
                addedByUid = byUid,
                createdAt = Dates.now(),
            ),
        )
        if (removeFromStock && item.id.isNotBlank()) batch.delete(stock(familyId, collection).document(item.id))
        batch.commit().await()
    }

    companion object {
        /** Лимит операций в одном WriteBatch у Firestore — 500; держим запас. */
        const val BATCH_LIMIT = 450

        /** Документ истории — по нормализованному названию, чтобы «Молоко» и «молоко » считались одним продуктом. */
        fun historyKey(name: String): String =
            name.trim().lowercase().replace('ё', 'е').replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_').ifBlank { "item" }.take(100)
    }
}
