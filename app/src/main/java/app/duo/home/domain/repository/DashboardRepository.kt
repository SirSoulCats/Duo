package app.duo.home.domain.repository

import app.duo.home.data.model.Expense
import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.Parcel
import app.duo.home.data.model.PartnerStatus
import app.duo.home.data.model.Promocode
import app.duo.home.data.model.Recipe
import app.duo.home.data.model.SavedLink
import app.duo.home.data.model.Task
import kotlinx.coroutines.flow.Flow

/**
 * Данные для дашборда «Сегодня». Каждая коллекция — live-поток из Firestore (offline-first).
 * Полноценные разделы (задачи, покупки, финансы…) появятся в следующих фазах и будут использовать
 * собственные репозитории; здесь — только то, что нужно карточкам и быстрым действиям.
 */
interface DashboardRepository {
    fun observeStatuses(familyId: String): Flow<List<PartnerStatus>>
    /** Все незакрытые задачи (их немного — фильтруем на клиенте, чтобы не плодить индексы). */
    fun observeOpenTasks(familyId: String): Flow<List<Task>>
    fun observeMenuPlan(familyId: String, dateIso: String): Flow<List<MenuPlanEntry>>
    fun observeRecipes(familyId: String): Flow<List<Recipe>>
    fun observeParcels(familyId: String): Flow<List<Parcel>>
    fun observePromocodes(familyId: String): Flow<List<Promocode>>
    fun observeImportantDates(familyId: String): Flow<List<ImportantDate>>
    fun observeExpensesSince(familyId: String, sinceMillis: Long): Flow<List<Expense>>

    suspend fun setMyStatus(familyId: String, uid: String, emoji: String, text: String, sourceDeviceName: String): Result<Unit>
    suspend fun addTask(familyId: String, task: Task): Result<Unit>
    suspend fun setTaskDone(familyId: String, taskId: String, done: Boolean, byUid: String): Result<Unit>
    suspend fun savePromocode(familyId: String, promocode: Promocode): Result<Unit>
    suspend fun setPromocodeUsed(familyId: String, id: String, used: Boolean): Result<Unit>
    suspend fun saveLink(familyId: String, link: SavedLink): Result<Unit>
    suspend fun addImportantDate(familyId: String, date: ImportantDate): Result<Unit>

    /** Pull-to-refresh: принудительно сходить на сервер за свежими данными. */
    suspend fun refreshFromServer(familyId: String)
}
