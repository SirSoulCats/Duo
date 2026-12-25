package app.duo.home.domain.repository

import app.duo.home.data.model.KitchenSettings
import kotlinx.coroutines.flow.Flow

/**
 * Ф3: настройки кухни (`kitchenSettings/main`) — отделы запасов семьи:
 * правки встроенных отделов и свои отделы (свои коллекции `stock_<id>`).
 */
interface KitchenRepository {
    fun observeSettings(familyId: String): Flow<KitchenSettings>
    suspend fun saveSettings(familyId: String, settings: KitchenSettings): Result<Unit>

    /** Есть ли хоть одна позиция в коллекции отдела (для запрета удаления непустого своего отдела). */
    suspend fun pantryCollectionNotEmpty(familyId: String, collection: String): Result<Boolean>
}
