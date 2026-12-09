package app.duo.home.domain.repository

import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.PurchaseHistoryItem
import app.duo.home.data.model.ShoppingItem
import kotlinx.coroutines.flow.Flow

/** Список покупок, история покупок (подсказки) и холодильник (Фаза 3). */
interface ShoppingRepository {
    fun observeItems(familyId: String): Flow<List<ShoppingItem>>
    suspend fun add(familyId: String, item: ShoppingItem): Result<ShoppingItem>
    suspend fun update(familyId: String, item: ShoppingItem): Result<Unit>
    suspend fun delete(familyId: String, itemId: String): Result<Unit>
    suspend fun setChecked(familyId: String, item: ShoppingItem, checked: Boolean, byUid: String): Result<Unit>

    /**
     * «Купили»: удалить отмеченные позиции, записать их в историю покупок и
     * (по желанию) положить скоропортящиеся в холодильник со сроком по умолчанию.
     */
    suspend fun clearChecked(familyId: String, items: List<ShoppingItem>, byUid: String, toPantry: Boolean): Result<Int>

    fun observeHistory(familyId: String): Flow<List<PurchaseHistoryItem>>

    fun observePantry(familyId: String): Flow<List<PantryItem>>
    suspend fun addPantry(familyId: String, item: PantryItem): Result<PantryItem>
    suspend fun updatePantry(familyId: String, item: PantryItem): Result<Unit>
    suspend fun deletePantry(familyId: String, itemId: String): Result<Unit>
}
