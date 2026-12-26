package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.Expense
import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.Parcel
import app.duo.home.data.model.CoupleDoodle
import app.duo.home.data.model.PartnerStatus
import app.duo.home.data.model.Promocode
import app.duo.home.data.model.Recipe
import app.duo.home.data.model.SavedLink
import app.duo.home.data.model.Task
import app.duo.home.domain.repository.DashboardRepository
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DashboardRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
) : DashboardRepository {

    private fun col(familyId: String, name: String): CollectionReference =
        db.collection(FirestorePaths.FAMILIES).document(familyId).collection(name)

    /** Live-поток коллекции; ошибка (например, нет прав) превращается в пустой список, а не в падение. */
    private inline fun <reified T : Any> Query.observe(): Flow<List<T>> = callbackFlow {
        val reg = addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(emptyList())
                return@addSnapshotListener
            }
            trySend(snapshot?.documents?.mapNotNull { it.toObjectOrNull<T>() }.orEmpty())
        }
        awaitClose { reg.remove() }
    }

    override fun observeStatuses(familyId: String): Flow<List<PartnerStatus>> =
        col(familyId, FirestorePaths.STATUSES).observe<PartnerStatus>().map { list ->
            // В этой же коллекции живёт «живая записка» (coupleDoodle) — это не статус.
            list.filter { it.uid != CoupleDoodle.DOC_ID }
        }

    private fun doodleDoc(familyId: String) = col(familyId, FirestorePaths.STATUSES).document(CoupleDoodle.DOC_ID)

    override fun observeDoodle(familyId: String): Flow<CoupleDoodle?> = callbackFlow {
        val reg = doodleDoc(familyId).addSnapshotListener { snapshot, error ->
            if (error != null) { trySend(null); return@addSnapshotListener }
            trySend(snapshot?.takeIf { it.exists() }?.toObjectOrNull<CoupleDoodle>()?.takeIf { it.imageBase64Webp.isNotBlank() })
        }
        awaitClose { reg.remove() }
    }

    override suspend fun fetchDoodle(familyId: String): Result<CoupleDoodle?> = runCatching {
        doodleDoc(familyId).get(Source.SERVER).await().takeIf { it.exists() }?.toObjectOrNull<CoupleDoodle>()?.takeIf { it.imageBase64Webp.isNotBlank() }
    }

    override suspend fun sendDoodle(familyId: String, doodle: CoupleDoodle): Result<Unit> = runCatching {
        doodleDoc(familyId).set(doodle.copy(createdAt = if (doodle.createdAt > 0) doodle.createdAt else Dates.now())).await()
        Unit
    }

    override fun observeOpenTasks(familyId: String): Flow<List<Task>> =
        col(familyId, FirestorePaths.TASKS).whereEqualTo("done", false).observe()

    override fun observeMenuPlan(familyId: String, dateIso: String): Flow<List<MenuPlanEntry>> =
        col(familyId, FirestorePaths.MENU_PLAN).whereEqualTo("date", dateIso).observe()

    override fun observeRecipes(familyId: String): Flow<List<Recipe>> = col(familyId, FirestorePaths.RECIPES).observe()

    // B1: select()-проекций у Firestore Android SDK НЕТ — срезаем photoBase64Webp при маппинге
    // снимка: экономим память/UI, трафик не уменьшаем (его режут шаги B2/B3). Фото — полным потоком.
    override fun observeRecipesLight(familyId: String): Flow<List<Recipe>> =
        col(familyId, FirestorePaths.RECIPES).observe<Recipe>()
            .map { list -> list.map { it.copy(photoBase64Webp = "") } }

    // Аудит §4-F2 (проекция payload): мобильные SDK Firestore не имеют Query.select (только серверные) —
    // qrImageBase64Webp грузится с документом. Вынос тяжёлого поля в отдельный документ — баклог после 1.0.0.
    override fun observeParcels(familyId: String): Flow<List<Parcel>> = col(familyId, FirestorePaths.PARCELS).observe()

    // B1 (Q1): без screenshotsBase64Webp (срезаем при маппинге — select() в SDK нет),
    // qrImage оставляем ради превью в списке; скриншоты догружает fetchParcel в листе.
    // Сохранять lean-объекты НЕЛЬЗЯ — сотрут скриншоты в Firestore.
    override fun observeParcelsLight(familyId: String): Flow<List<Parcel>> =
        col(familyId, FirestorePaths.PARCELS).observe<Parcel>()
            .map { list -> list.map { it.copy(screenshotsBase64Webp = emptyList()) } }

    // B2: точечные запросы вместо чтения коллекции целиком на каждый пуш коллектора.
    override suspend fun findParcelsByTrack(familyId: String, track: String): List<Parcel> = runCatching {
        col(familyId, FirestorePaths.PARCELS).whereEqualTo("barcodeValue", track).get().await()
            .documents.mapNotNull { it.toObjectOrNull<Parcel>() }
    }.getOrDefault(emptyList())

    override suspend fun findParcelsByPickupCode(familyId: String, code: String): List<Parcel> = runCatching {
        col(familyId, FirestorePaths.PARCELS).whereEqualTo("pickupCodeDigits", code).get().await()
            .documents.mapNotNull { it.toObjectOrNull<Parcel>() }
    }.getOrDefault(emptyList())

    override suspend fun fetchRecentParcels(familyId: String, sinceMillis: Long): List<Parcel> = runCatching {
        col(familyId, FirestorePaths.PARCELS)
            .whereGreaterThanOrEqualTo("createdAt", sinceMillis).get().await()
            .documents.mapNotNull { it.toObjectOrNull<Parcel>() }
    }.getOrDefault(emptyList())

    override suspend fun findPromocodeByCode(familyId: String, code: String): Promocode? = runCatching {
        col(familyId, FirestorePaths.PROMOCODES)
            .whereEqualTo("code", code.uppercase()).limit(1).get().await()
            .documents.firstOrNull()?.toObjectOrNull<Promocode>()
    }.getOrNull()

    override suspend fun fetchParcel(familyId: String, parcelId: String): Parcel? = runCatching {
        col(familyId, FirestorePaths.PARCELS).document(parcelId).get().await().toObjectOrNull<Parcel>()
    }.getOrNull()

    override fun observePromocodes(familyId: String): Flow<List<Promocode>> = col(familyId, FirestorePaths.PROMOCODES).observe()

    override fun observeImportantDates(familyId: String): Flow<List<ImportantDate>> =
        col(familyId, FirestorePaths.IMPORTANT_DATES).observe()

    override fun observeExpensesSince(familyId: String, sinceMillis: Long): Flow<List<Expense>> =
        col(familyId, FirestorePaths.EXPENSES).whereGreaterThanOrEqualTo("date", sinceMillis).observe()

    override suspend fun fetchStatuses(familyId: String): Result<List<PartnerStatus>> = runCatching {
        col(familyId, FirestorePaths.STATUSES).get(Source.SERVER).await().documents.mapNotNull { it.toObjectOrNull<PartnerStatus>() }.filter { it.uid != CoupleDoodle.DOC_ID }
    }

    override suspend fun setMyStatus(
        familyId: String,
        uid: String,
        emoji: String,
        text: String,
        sourceDeviceName: String,
        etaMinutes: Int?,
        batteryLevel: Int?,
        charging: Boolean?,
    ): Result<Unit> = runCatching {
        val now = Dates.now()
        val data = mutableMapOf<String, Any?>(
            "statusText" to text.trim(),
            "emoji" to emoji,
            "sourceDeviceName" to sourceDeviceName,
            "updatedAt" to now,
            // Любой новый статус снимает прежний ETA; «Еду домой» задаёт новый.
            "etaMinutes" to etaMinutes,
            "etaArriveAt" to etaMinutes?.let { now + it * 60_000L },
        )
        if (batteryLevel != null) {
            data["batteryLevel"] = batteryLevel
            data["charging"] = charging
            data["batteryUpdatedAt"] = now
        }
        col(familyId, FirestorePaths.STATUSES).document(uid).set(data, SetOptions.merge()).await()
    }

    override suspend fun updateMyBattery(familyId: String, uid: String, level: Int, charging: Boolean, lowBatteryAt: Long?): Result<Unit> = runCatching {
        val data = mutableMapOf<String, Any>(
            "batteryLevel" to level,
            "charging" to charging,
            "batteryUpdatedAt" to Dates.now(),
        )
        lowBatteryAt?.let { data["lowBatteryAt"] = it }
        col(familyId, FirestorePaths.STATUSES).document(uid).set(data, SetOptions.merge()).await()
    }

    override suspend fun addTask(familyId: String, task: Task): Result<Unit> = runCatching {
        val ref = col(familyId, FirestorePaths.TASKS).document()
        ref.set(task.copy(id = ref.id, createdAt = Dates.now())).await()
    }

    override suspend fun setTaskDone(familyId: String, taskId: String, done: Boolean, byUid: String): Result<Unit> = runCatching {
        col(familyId, FirestorePaths.TASKS).document(taskId).set(
            mapOf("done" to done, "doneByUid" to if (done) byUid else "", "doneAt" to if (done) Dates.now() else null),
            SetOptions.merge(),
        ).await()
    }

    override suspend fun savePromocode(familyId: String, promocode: Promocode): Result<Unit> = runCatching {
        val id = promocode.id.ifBlank { Promocode.hashId(promocode.shop, promocode.code) }
        col(familyId, FirestorePaths.PROMOCODES).document(id).set(promocode.copy(id = id, createdAt = Dates.now()), SetOptions.merge()).await()
    }

    override suspend fun setPromocodeUsed(familyId: String, id: String, used: Boolean): Result<Unit> = runCatching {
        col(familyId, FirestorePaths.PROMOCODES).document(id).set(mapOf("used" to used), SetOptions.merge()).await()
    }

    override suspend fun addParcel(familyId: String, parcel: Parcel): Result<Unit> = runCatching {
        val ref = col(familyId, FirestorePaths.PARCELS).document()
        ref.set(parcel.copy(id = ref.id, createdAt = if (parcel.createdAt > 0) parcel.createdAt else Dates.now())).await()
        Unit
    }

    override suspend fun saveParcel(familyId: String, parcel: Parcel): Result<Unit> = runCatching {
        require(parcel.id.isNotBlank()) { "saveParcel: пустой id" }
        col(familyId, FirestorePaths.PARCELS).document(parcel.id).set(parcel).await()
        Unit
    }

    override suspend fun deleteParcel(familyId: String, parcelId: String): Result<Unit> = runCatching {
        col(familyId, FirestorePaths.PARCELS).document(parcelId).delete().await()
        Unit
    }

    override suspend fun fetchParcels(familyId: String): Result<List<Parcel>> = runCatching {
        col(familyId, FirestorePaths.PARCELS).get(Source.SERVER).await().documents.mapNotNull { it.toObjectOrNull<Parcel>() }
    }

    override suspend fun saveLink(familyId: String, link: SavedLink): Result<SavedLink> = runCatching {
        val ref = col(familyId, FirestorePaths.LINKS).document()
        val saved = link.copy(id = ref.id, createdAt = Dates.now())
        ref.set(saved).await()
        saved
    }

    override suspend fun updateLink(familyId: String, link: SavedLink): Result<Unit> = runCatching {
        require(link.id.isNotBlank()) { "updateLink: пустой id" }
        col(familyId, FirestorePaths.LINKS).document(link.id).set(link).await()
        Unit
    }

    override suspend fun deleteLink(familyId: String, id: String): Result<Unit> = runCatching {
        col(familyId, FirestorePaths.LINKS).document(id).delete().await()
        Unit
    }

    override fun observeSavedLinks(familyId: String): Flow<List<SavedLink>> = col(familyId, FirestorePaths.LINKS).observe()

    override suspend fun addImportantDate(familyId: String, date: ImportantDate): Result<Unit> = runCatching {
        val ref = col(familyId, FirestorePaths.IMPORTANT_DATES).document()
        ref.set(date.copy(id = ref.id)).await()
    }

    override suspend fun refreshFromServer(familyId: String) {
        listOf(
            FirestorePaths.STATUSES, FirestorePaths.TASKS, FirestorePaths.PROMOCODES,
            FirestorePaths.PARCELS, FirestorePaths.IMPORTANT_DATES, FirestorePaths.EXPENSES, FirestorePaths.MENU_PLAN,
        ).forEach { name ->
            runCatching { col(familyId, name).get(Source.SERVER).await() }
        }
    }
}
