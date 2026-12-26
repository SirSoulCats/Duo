package app.duo.home.domain.repository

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
import kotlinx.coroutines.flow.Flow

/**
 * Данные для дашборда «Сегодня». Каждая коллекция — live-поток из Firestore (offline-first).
 * Полноценные разделы (задачи, покупки, финансы…) появятся в следующих фазах и будут использовать
 * собственные репозитории; здесь — только то, что нужно карточкам и быстрым действиям.
 */
interface DashboardRepository {
    fun observeStatuses(familyId: String): Flow<List<PartnerStatus>>
    /** «Живая записка» пары (рисунок + подпись); `null`, пока никто ничего не рисовал. */
    fun observeDoodle(familyId: String): Flow<CoupleDoodle?>
    suspend fun fetchDoodle(familyId: String): Result<CoupleDoodle?>
    suspend fun sendDoodle(familyId: String, doodle: CoupleDoodle): Result<Unit>
    /** Все незакрытые задачи (их немного — фильтруем на клиенте, чтобы не плодить индексы). */
    fun observeOpenTasks(familyId: String): Flow<List<Task>>
    fun observeMenuPlan(familyId: String, dateIso: String): Flow<List<MenuPlanEntry>>
    fun observeRecipes(familyId: String): Flow<List<Recipe>>
    /**
     * Лёгкая лента рецептов (без `photoBase64Webp`): счётчики, меню и заголовки.
     * ⚠️ Нельзя сохранять обратно (фото сотрётся); экран рецептов читает полный [observeRecipes].
     */
    fun observeRecipesLight(familyId: String): Flow<List<Recipe>>
    fun observeParcels(familyId: String): Flow<List<Parcel>>
    /**
     * Лёгкая версия ленты посылок (Пакет B/B1; select()-проекций в Android SDK Firestore нет —
     * поле срезается при маппинге снимка): без `screenshotsBase64Webp` (самое тяжёлое),
     * но с `qrImageBase64Webp` — превью QR в списке оставляем (решение владельца Q1).
     * ⚠️ Объекты НЕЛЬЗЯ отдавать в [saveParcel]: скриншоты молча сотрутся. Для мутаций —
     * сначала [fetchParcel], потом сохранение полной копии.
     */
    fun observeParcelsLight(familyId: String): Flow<List<Parcel>>
    fun observePromocodes(familyId: String): Flow<List<Promocode>>
    fun observeImportantDates(familyId: String): Flow<List<ImportantDate>>
    fun observeExpensesSince(familyId: String, sinceMillis: Long): Flow<List<Expense>>

    /** Разовая выборка статусов с сервера (фоновая проверка «Еду домой» / «батарея села»). */
    suspend fun fetchStatuses(familyId: String): Result<List<PartnerStatus>>

    /** Мой статус; [etaMinutes] — только для «Еду домой», заряд прикладывается, если известен. */
    suspend fun setMyStatus(
        familyId: String,
        uid: String,
        emoji: String,
        text: String,
        sourceDeviceName: String,
        etaMinutes: Int? = null,
        batteryLevel: Int? = null,
        charging: Boolean? = null,
    ): Result<Unit>

    /** Обновить только заряд (и отметку «села», если [lowBatteryAt] задан), не трогая текст статуса. */
    suspend fun updateMyBattery(familyId: String, uid: String, level: Int, charging: Boolean, lowBatteryAt: Long?): Result<Unit>
    suspend fun addTask(familyId: String, task: Task): Result<Unit>
    suspend fun setTaskDone(familyId: String, taskId: String, done: Boolean, byUid: String): Result<Unit>
    suspend fun savePromocode(familyId: String, promocode: Promocode): Result<Unit>
    suspend fun setPromocodeUsed(familyId: String, id: String, used: Boolean): Result<Unit>
    /** Новая посылка (в т.ч. из QR-квадрата, снятого плиткой «QR посылки»). */
    suspend fun addParcel(familyId: String, parcel: Parcel): Result<Unit>
    /** Обновление посылки по id (статус, заполнение полей из авто-парсера). */
    suspend fun saveParcel(familyId: String, parcel: Parcel): Result<Unit>
    /** Удаление посылки по id (лист посылки / свайп, с undo-снекбаром в UI). */
    suspend fun deleteParcel(familyId: String, parcelId: String): Result<Unit>
    /** Однократное чтение списка посылок (воркер напоминаний о сроке хранения). */
    suspend fun fetchParcels(familyId: String): Result<List<Parcel>>
    /** Полная посылка по id одним чтением (лист, мутации поверх lean-ленты). null — нет/ошибка. */
    suspend fun fetchParcel(familyId: String, parcelId: String): Parcel?
    /**
     * Точечные выборки коллектора посылок (B2): вместо чтения всей коллекции на каждый пуш —
     * документы по треку / коду получения / свежие за окно слияния. Полные записи (со скриншотами),
     * безопасны для refresh-сохранения. Ошибка чтения = пустой список (как у observe на ошибке).
     */
    suspend fun findParcelsByTrack(familyId: String, track: String): List<Parcel>
    suspend fun findParcelsByPickupCode(familyId: String, code: String): List<Parcel>
    suspend fun fetchRecentParcels(familyId: String, sinceMillis: Long): List<Parcel>
    /** Промокод по коду (код хранится в верхнем регистре — нормализует парсер). null — нет/ошибка. */
    suspend fun findPromocodeByCode(familyId: String, code: String): Promocode?
    suspend fun saveLink(familyId: String, link: SavedLink): Result<SavedLink>
    /** Обновление ссылки по id (ИИ-пересортировка категории). */
    suspend fun updateLink(familyId: String, link: SavedLink): Result<Unit>
    suspend fun deleteLink(familyId: String, id: String): Result<Unit>
    fun observeSavedLinks(familyId: String): Flow<List<SavedLink>>
    suspend fun addImportantDate(familyId: String, date: ImportantDate): Result<Unit>

    /** Pull-to-refresh: принудительно сходить на сервер за свежими данными. */
    suspend fun refreshFromServer(familyId: String)
}
