package app.duo.home.data.repository

import app.duo.home.core.security.FamilyCrypto
import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.MaintenanceItem
import app.duo.home.data.model.WikiArticle
import app.duo.home.domain.repository.HouseRepository
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HouseRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
    private val crypto: FamilyCrypto,
) : HouseRepository {

    private fun col(familyId: String, name: String): CollectionReference =
        db.collection(FirestorePaths.FAMILIES).document(familyId).collection(name)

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

    // ---- Вики ----

    /** Секретные статьи (и любые старые записи с префиксом ENCv1) расшифровываются при чтении, вне main-потока. */
    override fun observeWiki(familyId: String): Flow<List<WikiArticle>> = col(familyId, FirestorePaths.WIKI).observeList<WikiArticle>()
        .map { list -> list.map { a -> if (a.secret || FamilyCrypto.isEncrypted(a.content)) a.copy(content = crypto.decrypt(familyId, a.content)) else a } }
        .flowOn(Dispatchers.Default)

    override suspend fun saveWiki(familyId: String, article: WikiArticle, byUid: String): Result<WikiArticle> = runCatching {
        val now = Dates.now()
        val doc = if (article.id.isBlank()) col(familyId, FirestorePaths.WIKI).document() else col(familyId, FirestorePaths.WIKI).document(article.id)
        val saved = article.copy(id = doc.id, updatedAt = now, updatedByUid = byUid, createdAt = if (article.createdAt == 0L) now else article.createdAt)
        // 🔒 Секретная статья: в облако уходит только шифртекст AES-256-GCM.
        doc.set(if (saved.secret) saved.copy(content = crypto.encrypt(familyId, saved.content)) else saved).await()
        saved
    }

    override suspend fun deleteWiki(familyId: String, id: String): Result<Unit> = runCatching {
        col(familyId, FirestorePaths.WIKI).document(id).delete().await()
    }

    // ---- ТО дома ----

    override fun observeMaintenance(familyId: String): Flow<List<MaintenanceItem>> = col(familyId, FirestorePaths.MAINTENANCE).observeList()

    override suspend fun saveMaintenance(familyId: String, item: MaintenanceItem, byUid: String): Result<MaintenanceItem> = runCatching {
        val c = col(familyId, FirestorePaths.MAINTENANCE)
        val doc = if (item.id.isBlank()) c.document() else c.document(item.id)
        val base = if (item.lastDoneAt > 0) item.lastDoneAt else Dates.now()
        val saved = item.copy(
            id = doc.id,
            intervalDays = item.intervalDays.coerceAtLeast(1),
            nextDueAt = if (item.nextDueAt > 0 && item.id.isNotBlank()) item.nextDueAt else base + item.intervalDays.coerceAtLeast(1) * DAY_MS,
            createdByUid = item.createdByUid.ifBlank { byUid },
        )
        doc.set(saved).await()
        saved
    }

    override suspend fun markMaintenanceDone(familyId: String, item: MaintenanceItem): Result<Unit> = runCatching {
        val now = Dates.now()
        col(familyId, FirestorePaths.MAINTENANCE).document(item.id)
            .set(mapOf("lastDoneAt" to now, "nextDueAt" to now + item.intervalDays.coerceAtLeast(1) * DAY_MS), SetOptions.merge())
            .await()
    }

    override suspend fun deleteMaintenance(familyId: String, id: String): Result<Unit> = runCatching {
        col(familyId, FirestorePaths.MAINTENANCE).document(id).delete().await()
    }

    // ---- Радар дат ----

    override fun observeDates(familyId: String): Flow<List<ImportantDate>> = col(familyId, FirestorePaths.IMPORTANT_DATES).observeList()

    override suspend fun saveDate(familyId: String, date: ImportantDate, byUid: String): Result<ImportantDate> = runCatching {
        val c = col(familyId, FirestorePaths.IMPORTANT_DATES)
        val doc = if (date.id.isBlank()) c.document() else c.document(date.id)
        val saved = date.copy(id = doc.id, createdByUid = date.createdByUid.ifBlank { byUid })
        doc.set(saved).await()
        saved
    }

    override suspend fun deleteDate(familyId: String, id: String): Result<Unit> = runCatching {
        col(familyId, FirestorePaths.IMPORTANT_DATES).document(id).delete().await()
    }


    override suspend fun fetchDates(familyId: String): Result<List<ImportantDate>> = runCatching {
        col(familyId, FirestorePaths.IMPORTANT_DATES).get(Source.SERVER).await().documents.mapNotNull { it.toObjectOrNull<ImportantDate>() }
    }

    override suspend fun fetchMaintenance(familyId: String): Result<List<MaintenanceItem>> = runCatching {
        col(familyId, FirestorePaths.MAINTENANCE).get(Source.SERVER).await().documents.mapNotNull { it.toObjectOrNull<MaintenanceItem>() }
    }

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
