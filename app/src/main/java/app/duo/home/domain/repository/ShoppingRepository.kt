package app.duo.home.domain.repository

import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.PurchaseHistoryItem
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.StockKind
import kotlinx.coroutines.flow.Flow

/** Список закупок, история покупок (подсказки) и запасы дома: Продукты / Бытовая химия / Аптечка. */
interface ShoppingRepository {
    fun observeItems(familyId: String): Flow<List<ShoppingItem>>
    suspend fun add(familyId: String, item: ShoppingItem): Result<ShoppingItem>

    /** Массовое добавление одним WriteBatch (ингредиенты рецепта, меню недели, «кончилось» из запасов). */
    suspend fun addAll(familyId: String, items: List<ShoppingItem>): Result<Int>
    suspend fun update(familyId: String, item: ShoppingItem): Result<Unit>
    suspend fun delete(familyId: String, itemId: String): Result<Unit>

    /** Удалить несколько позиций одним WriteBatch (режим удаления, «Удалить всё»). */
    suspend fun deleteMany(familyId: String, itemIds: Collection<String>): Result<Int>
    suspend fun setChecked(familyId: String, item: ShoppingItem, checked: Boolean, byUid: String): Result<Unit>

    /**
     * «Купили»: одним WriteBatch удалить отмеченные позиции, записать их в историю покупок и
     * разложить по запасам дома: еда → Продукты (скоропортящееся — со сроком по умолчанию),
     * химия/гигиена/для дома/питомцы → Бытовая химия, аптека → Аптечка. [toStock] = false — только убрать из списка.
     */
    suspend fun clearChecked(familyId: String, items: List<ShoppingItem>, byUid: String, toStock: Boolean): Result<Int>

    fun observeHistory(familyId: String): Flow<List<PurchaseHistoryItem>>

    // --- Запасы: отдел = коллекция (Ф3: имя коллекции, а не enum — свои отделы тоже коллекции) ---
    fun observePantry(familyId: String, collection: String = StockKind.FOOD.collection): Flow<List<PantryItem>>
    suspend fun addPantry(familyId: String, item: PantryItem, collection: String = StockKind.FOOD.collection): Result<PantryItem>
    suspend fun updatePantry(familyId: String, item: PantryItem, collection: String = StockKind.FOOD.collection): Result<Unit>
    suspend fun deletePantry(familyId: String, itemId: String, collection: String = StockKind.FOOD.collection): Result<Unit>

    /** Удалить несколько позиций запасов одним WriteBatch (использованные при готовке продукты). */
    suspend fun deletePantryMany(familyId: String, itemIds: Collection<String>, collection: String = StockKind.FOOD.collection): Result<Int>

    /** Ф3: перенос позиции между отделами одной операцией (скопировать в целевую коллекцию + удалить исходную). */
    suspend fun movePantry(familyId: String, item: PantryItem, fromCollection: String, toCollection: String): Result<Unit>

    /** «Кончилось → в Закупки»: одной транзакцией убрать из запасов и добавить в список. */
    suspend fun stockToShopping(familyId: String, item: PantryItem, collection: String, byUid: String, removeFromStock: Boolean): Result<Unit>
}
