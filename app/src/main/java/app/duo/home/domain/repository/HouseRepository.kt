package app.duo.home.domain.repository

import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.MaintenanceItem
import app.duo.home.data.model.WikiArticle
import kotlinx.coroutines.flow.Flow

/** Раздел «Дом»: семейная вики, ТО дома (регулярные дела с интервалом) и радар дат. */
interface HouseRepository {
    fun observeWiki(familyId: String): Flow<List<WikiArticle>>
    suspend fun saveWiki(familyId: String, article: WikiArticle, byUid: String): Result<WikiArticle>
    suspend fun deleteWiki(familyId: String, id: String): Result<Unit>

    fun observeMaintenance(familyId: String): Flow<List<MaintenanceItem>>
    suspend fun saveMaintenance(familyId: String, item: MaintenanceItem, byUid: String): Result<MaintenanceItem>
    /** «Сделано»: lastDoneAt = сейчас, nextDueAt = сейчас + интервал. */
    suspend fun markMaintenanceDone(familyId: String, item: MaintenanceItem): Result<Unit>
    suspend fun deleteMaintenance(familyId: String, id: String): Result<Unit>

    fun observeDates(familyId: String): Flow<List<ImportantDate>>
    suspend fun saveDate(familyId: String, date: ImportantDate, byUid: String): Result<ImportantDate>
    suspend fun deleteDate(familyId: String, id: String): Result<Unit>

    /** Разовое чтение с сервера для фоновой проверки напоминаний. */
    suspend fun fetchDates(familyId: String): Result<List<ImportantDate>>
    suspend fun fetchMaintenance(familyId: String): Result<List<MaintenanceItem>>
}
