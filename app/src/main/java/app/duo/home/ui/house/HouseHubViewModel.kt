package app.duo.home.ui.house

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.Dates
import app.duo.home.data.model.FamilyDocument
import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.MaintenanceItem
import app.duo.home.data.model.MealType
import app.duo.home.data.model.Member
import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.Parcel
import app.duo.home.data.model.Promocode
import app.duo.home.data.model.Recipe
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.StockKind
import app.duo.home.data.model.WikiArticle
import app.duo.home.domain.repository.DashboardRepository
import app.duo.home.domain.repository.DocumentsRepository
import app.duo.home.domain.repository.HouseRepository
import app.duo.home.domain.repository.RecipeRepository
import app.duo.home.domain.repository.ShoppingRepository
import app.duo.home.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Плитки хаба «Дом» (0.8.1): 12 разделов, каждый — отдельный экран с шапкой «← Дом» и чипами переходов. */
enum class HouseSection(val id: String, val emoji: String, val title: String, val tile: Boolean = true) {
    SHOPPING("shopping", "🛒", "Закупки"),
    // П.1 (22.12): Продукты+Химия+Аптечка — одна плитка «Запасы» с подразделами; бенто 12 → 10.
    STOCK("stock", "🧴", "Запасы"),
    // Якоря/deep-links: старые id продолжают открывать прежние разделы (плитками/чипами не показываются).
    FOOD("food", "🍎", "Продукты", tile = false),
    RECIPES("recipes", "📖", "Книга рецептов"),
    MENU("menu", "📅", "Меню на неделю"),
    CHEMISTRY("chemistry", "🧼", "Быт", tile = false),
    MEDICINE("medicine", "💊", "Аптечка", tile = false),
    DOCUMENTS("documents", "📄", "Документы"),
    WIKI("wiki", "🏡", "Семейная Вики"),
    MAINTENANCE("maintenance", "🔧", "ТО дома"),
    PETS("pets", "🐾", "Питомцы"),
    DATES("dates", "🎉", "Радар дат"),
    PARCELS("parcels", "📦", "Посылки и Промо");

    companion object {
        fun of(id: String?): HouseSection? = entries.firstOrNull { it.id == id }
    }
}

/** Живые бейджи плиток. */
/** Секция «Питомцы» (B3): статьи и запасы питомца. */
data class HousePetsState(
    val petsArticles: List<WikiArticle> = emptyList(),
    val petSupplies: List<PantryItem> = emptyList(),
)

data class HouseHubState(
    val loading: Boolean = true,
    val me: Member? = null,
    val shoppingOpen: Int = 0,
    val foodCount: Int = 0,
    val foodSoon: Int = 0,
    val recipesCount: Int = 0,
    /** Сегодняшнее блюдо (ужин → обед → завтрак) или null. */
    val todayDish: String? = null,
    val chemistryCount: Int = 0,
    val medsCount: Int = 0,
    val medsSoon: Int = 0,
    val docsCount: Int = 0,
    val docsExpiring: Int = 0,
    val wikiCount: Int = 0,
    val maintenanceCount: Int = 0,
    val maintenanceOverdue: Int = 0,
    val petsArticles: List<WikiArticle> = emptyList(),
    val petSupplies: List<PantryItem> = emptyList(),
    /** Ближайшая дата: название и через сколько дней. */
    val nearestDate: Pair<String, Long>? = null,
    val parcels: List<Parcel> = emptyList(),
    val promocodes: List<Promocode> = emptyList(),
    val links: List<app.duo.home.data.model.SavedLink> = emptyList(),
    val message: String? = null,
    /** Undo-снекбар (P1-5): «Удалено · Отменить». */
    val undoMessage: String? = null,
    val undoAction: (() -> Unit)? = null,
) {
    val parcelsActive: Int get() = parcels.count { it.status != "забрано" && it.status != "получено" }
    val promoActive: Int get() = promocodes.count { !it.used }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HouseHubViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val userRepository: UserRepository,
    private val shopping: ShoppingRepository,
    private val recipes: RecipeRepository,
    private val house: HouseRepository,
    private val documents: DocumentsRepository,
    private val dashboard: DashboardRepository,
    private val haptics: DuoHaptics,
    private val parcelCollector: app.duo.home.core.parcel.ParcelCollector,
    private val localState: app.duo.home.data.preferences.LocalStatePreferences,
) : ViewModel() {

    private val me = userRepository.observeMe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    private fun <T> perFamily(empty: T, block: (String) -> Flow<T>) =
        me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(empty) else block(m!!.familyId) }

    private val items = perFamily(emptyList<ShoppingItem>()) { shopping.observeItems(it) }
    private val food = perFamily(emptyList<PantryItem>()) { shopping.observePantry(it, StockKind.FOOD.collection) }
    private val chemistry = perFamily(emptyList<PantryItem>()) { shopping.observePantry(it, StockKind.CHEMISTRY.collection) }
    private val meds = perFamily(emptyList<PantryItem>()) { shopping.observePantry(it, StockKind.MEDICINE.collection) }
    // B1: хабу нужны меню/счётчики — фото рецептов не тащим (экран рецептов читает полный поток сам).
    private val recipeList = perFamily(emptyList<Recipe>()) { dashboard.observeRecipesLight(it) }
    private val todayMenu = perFamily(emptyList<MenuPlanEntry>()) { val t = Dates.toIso(LocalDate.now()); recipes.observeMenu(it, t, t) }
    private val wiki = perFamily(emptyList<WikiArticle>()) { house.observeWiki(it) }
    private val maintenance = perFamily(emptyList<MaintenanceItem>()) { house.observeMaintenance(it) }
    private val dates = perFamily(emptyList<ImportantDate>()) { house.observeDates(it) }
    private val docs = perFamily(emptyList<FamilyDocument>()) { documents.observeDocumentsLight(it) }
    // B1: с превью QR, но без скриншотов; лист посылки догружает полную запись (fetchParcelFull).
    private val parcels = perFamily(emptyList<Parcel>()) { dashboard.observeParcelsLight(it) }
    private val promocodes = perFamily(emptyList<Promocode>()) { dashboard.observePromocodes(it) }
    private val links = perFamily(emptyList<app.duo.home.data.model.SavedLink>()) { dashboard.observeSavedLinks(it) }
    private val ui = MutableStateFlow(HouseHubState())

    // B3 часть 2: стейт разрезан по секциям. База (state) — только me + сообщения/undo;
    // счётчики плиток главного грида, питомцы и посылки/промо/ссылки — отдельные потоки,
    // upstream-слушатели которых активны только пока их собирает экран своей секции.
    /** База: загрузка, текущий пользователь, сообщения и undo (нужны всем секциям). */
    val state: StateFlow<HouseHubState> = combine(me, ui) { m, u ->
        u.copy(loading = m == null, me = m)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HouseHubState())

    private val kitchen = combine(items, food, chemistry, meds) { i, f, c, m -> KitchenCounts(i, f, c, m) }
    private val cooking = combine(recipeList, todayMenu) { r, menu -> r to menu }
    private val houseFlows = combine(wiki, maintenance, dates, docs) { w, mt, d, dc -> HouseCounts(w, mt, d, dc) }
    private val extras = combine(parcels, promocodes, links) { p, pr, l -> Triple(p, pr, l) }

    /** Счётчики/бейджи плиток главного экрана «Дом» (HouseHubGrid). */
    val tilesState: StateFlow<HouseHubState> = combine(me, kitchen, cooking, houseFlows, extras) { m, k, cookingPair, h, e ->
        val (recipeAll, menu) = cookingPair
        val (p, pr, ls) = e
        val today = LocalDate.now()
        HouseHubState(
            loading = m == null,
            shoppingOpen = k.items.count { !it.checked },
            foodCount = k.food.size,
            foodSoon = k.food.count { soon(it, today, 3) },
            recipesCount = recipeAll.size,
            todayDish = todayDish(menu, recipeAll),
            chemistryCount = k.chemistry.size,
            medsCount = k.meds.size,
            medsSoon = k.meds.count { soon(it, today, 30) },
            docsCount = h.docs.size,
            docsExpiring = h.docs.count { d -> d.expiresOn?.let { !it.isAfter(today.plusDays(60)) } == true },
            wikiCount = h.wiki.size,
            maintenanceCount = h.maintenance.size,
            maintenanceOverdue = HouseViewModel.maintenanceRows(h.maintenance, today).count { it.overdue || it.dueSoon },
            petsArticles = h.wiki.filter { it.category == WikiCategories.PETS }.sortedByDescending { it.updatedAt },
            petSupplies = k.chemistry.filter { it.category == PETS_DEPARTMENT || PET_WORDS.any { w -> it.name.lowercase().contains(w) } }.sortedBy { it.name.lowercase() },
            nearestDate = HouseViewModel.dateRows(h.dates, today).firstOrNull { it.daysLeft != null && it.daysLeft >= 0 }?.let { it.date.title to it.daysLeft!! },
            parcels = p.sortedByDescending { it.createdAt },
            promocodes = pr.sortedWith(compareBy<Promocode> { it.used }.thenBy { it.expiresAt ?: Long.MAX_VALUE }),
            links = ls.sortedByDescending { it.createdAt },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HouseHubState())

    /** Секция «Питомцы»: статьи вики + запасы химии. */
    val petsState: StateFlow<HousePetsState> = combine(wiki, chemistry) { w, chem ->
        HousePetsState(
            petsArticles = w.filter { it.category == WikiCategories.PETS }.sortedByDescending { it.updatedAt },
            petSupplies = chem.filter { it.category == PETS_DEPARTMENT || PET_WORDS.any { s -> it.name.lowercase().contains(s) } }.sortedBy { it.name.lowercase() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HousePetsState())

    /** Секция «Посылки»: посылки (lean, B1), промокоды, ссылки — каждый поток свой. */
    val parcelsState: StateFlow<List<Parcel>> = parcels
        .map { list -> list.sortedByDescending { it.createdAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val promocodesState: StateFlow<List<Promocode>> = promocodes
        .map { list -> list.sortedWith(compareBy<Promocode> { it.used }.thenBy { it.expiresAt ?: Long.MAX_VALUE }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val linksState: StateFlow<List<app.duo.home.data.model.SavedLink>> = links
        .map { list -> list.sortedByDescending { it.createdAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun consumeMessage() = ui.update { it.copy(message = null) }

    fun consumeUndo() = ui.update { it.copy(undoMessage = null, undoAction = null) }

    // ---- Питомцы ----

    /** Быстрое «корм / наполнитель / лакомства» → в Закупки. */
    fun addPetSupply(name: String) {
        val m = me.value ?: return
        viewModelScope.launch {
            shopping.add(m.familyId, ShoppingItem(name = name, category = ShoppingCatalog.guessDepartment(name).ifBlank { PETS_DEPARTMENT }, addedByUid = m.uid)).fold(
                onSuccess = { haptics.tap(); ui.update { it.copy(message = "«$name» — в Закупках") } },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** Запас питомца закончился → в Закупки и убрать из «Бытовой химии». */
    fun petSupplyOut(item: PantryItem) {
        val m = me.value ?: return
        viewModelScope.launch {
            shopping.stockToShopping(m.familyId, item, StockKind.CHEMISTRY.collection, m.uid, removeFromStock = true).fold(
                onSuccess = { haptics.tap(); ui.update { it.copy(message = "«${item.name}» — в Закупках") } },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    // ---- Промокоды ----

    fun setPromoUsed(promo: Promocode, used: Boolean) {
        val m = me.value ?: return
        viewModelScope.launch { dashboard.setPromocodeUsed(m.familyId, promo.id, used).onSuccess { haptics.tap() } }
    }

    /** 📦 Посылка из захвата экрана (QR или цифры со скрина) — плитка «QR посылки» ((ParcelQrBus)). */
    fun addParcelFromQr(scan: app.duo.home.quick.ParcelQrScan) {
        val m = me.value ?: return
        if (m.familyId.isBlank()) return
        val value = scan.value?.trim().orEmpty()
        val ocrText = scan.ocrText
        if (value.isBlank() && ocrText.isNullOrBlank()) return
        viewModelScope.launch {
            val today = java.time.LocalDate.now()
            // QR может быть текстом с адресом/сроком — добираем поля парсером; без QR — цифры со скрина.
            val parsed = if (value.isNotBlank()) runCatching { app.duo.home.core.parcel.ParcelParser.parse(value) }.getOrNull() else null
            val digits = if (value.isBlank()) ocrText?.let { app.duo.home.core.parcel.ParcelScreenDigits.extract(it, today) } else null
            val barcode = value.ifBlank { parsed?.track.orEmpty() }
            val code = digits?.code?.takeIf { it.isNotBlank() } ?: parsed?.pickupCode.orEmpty()
            val deadline = digits?.deadline ?: parsed?.storageDeadline
            val address = parsed?.address.orEmpty()
            if (barcode.isBlank() && code.isBlank() && deadline == null) {
                ui.update { it.copy(message = "На экране не нашёл ни QR, ни кода посылки") }
                return@launch
            }
            val now = Dates.now()

            // СМС пришла раньше QR → дописываем QR и снимок в свежую запись без трека.
            val targetLean = app.duo.home.core.parcel.ParcelParser.findReverseTarget(parcels.first(), now)
            // B1: список lean — перед записью полная копия, иначе сотрём скриншоты.
            val target = targetLean?.let { dashboard.fetchParcel(m.familyId, it.id) ?: it }
            if (target != null) {
                val updated = target.copy(
                    barcodeValue = barcode.ifBlank { target.barcodeValue },
                    qrImageBase64Webp = scan.imageBase64Webp ?: target.qrImageBase64Webp,
                    pickupCodeDigits = code.ifBlank { target.pickupCodeDigits },
                    pickupAddress = address.ifBlank { target.pickupAddress },
                    storageDeadline = deadline ?: target.storageDeadline,
                )
                if (updated != target) {
                    dashboard.saveParcel(m.familyId, updated).fold(
                        onSuccess = { haptics.success(); ui.update { it.copy(message = "Посылка обновлена по QR 📦") } },
                        onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
                    )
                }
                return@launch
            }

            val parcel = Parcel(
                shop = parsed?.shop.orEmpty(),
                barcodeValue = barcode,
                qrImageBase64Webp = scan.imageBase64Webp.orEmpty(),
                pickupCodeDigits = code,
                pickupAddress = address,
                storageDeadline = deadline,
                status = "ожидается",
                createdAt = now,
            )
            dashboard.addParcel(m.familyId, parcel).fold(
                onSuccess = {
                    haptics.success()
                    ui.update { it.copy(message = "Посылка добавлена по QR 📦") }
                    viewModelScope.launch {
                        val sent = parcelCollector.pingPartner(
                            m.familyId, m,
                            title = "📦 Посылка ждёт забора",
                            detail = parcel.pickupAddress.ifBlank { parcel.shop }.ifBlank { "Забери посылку" },
                        )
                        if (sent) ui.update { it.copy(message = "Посылка добавлена, партнёр уведомлён 📦") }
                    }
                },
                onFailure = { e ->
                    ui.update { it.copy(message = "Не удалось добавить посылку: ${e.message}") }
                },
            )
        }
    }

    /** 📦 Статус посылки: цикл «ожидается → забрано → получено → ожидается» (Ф11: «получено» = дошло домой). */
    /**
     * Полная посылка по id из Firestore (B1): список — lean без скриншотов, а лист и все
     * мутации обязаны работать с полной копией, иначе сохранение сотрёт картинки.
     */
    suspend fun fetchParcelFull(parcelId: String): Parcel? {
        val m = me.value ?: return null
        if (m.familyId.isBlank() || parcelId.isBlank()) return null
        return dashboard.fetchParcel(m.familyId, parcelId)
    }

    fun setParcelStatus(parcel: Parcel, status: String) {
        val m = me.value ?: return
        if (m.familyId.isBlank() || parcel.id.isBlank()) return
        viewModelScope.launch {
            // B1: сохраняем полную копию (lean из списка нельзя писать обратно — снесёт скриншоты).
            val full = dashboard.fetchParcel(m.familyId, parcel.id) ?: parcel
            dashboard.saveParcel(m.familyId, full.copy(status = status)).fold(
                onSuccess = {
                    haptics.success()
                    ui.update {
                        it.copy(
                            message = when (status) {
                                "забрано" -> "Посылка забрана 📦"
                                "получено" -> "Посылка получена домой 📦"
                                else -> "Посылка снова в пути"
                            },
                        )
                    }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** 📦 Лист посылки (Ф11): сохранение правок полей и скриншотов. */
    fun updateParcel(parcel: Parcel) {
        val m = me.value ?: return
        if (m.familyId.isBlank() || parcel.id.isBlank()) return
        viewModelScope.launch {
            // B1: правки полей применяются к полной копии; пустой список скриншотов lean не пишем.
            val full = dashboard.fetchParcel(m.familyId, parcel.id) ?: parcel
            val merged = parcel.copy(
                screenshotsBase64Webp = if (parcel.screenshotsBase64Webp.isEmpty()) full.screenshotsBase64Webp
                else parcel.screenshotsBase64Webp,
            )
            dashboard.saveParcel(m.familyId, merged).fold(
                onSuccess = { haptics.tap(); ui.update { it.copy(message = "Посылка обновлена 📦") } },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** 📷 Ф11: скриншот посылки → WebP ≤1024 в Firestore, максимум 3 (шифрование не нужно). */
    fun addParcelScreenshot(parcel: Parcel, uri: android.net.Uri) {
        val m = me.value ?: return
        if (m.familyId.isBlank() || parcel.id.isBlank()) return
        if (parcel.screenshotsBase64Webp.size >= 3) {
            ui.update { it.copy(message = "Не больше 3 скриншотов на посылку") }
            return
        }
        viewModelScope.launch {
            // B1: считаем и дописываем в полную копию (lean-список пуст — не источник правды).
            val full = dashboard.fetchParcel(m.familyId, parcel.id) ?: parcel
            if (full.screenshotsBase64Webp.size >= 3) {
                ui.update { it.copy(message = "Не больше 3 скриншотов на посылку") }
                return@launch
            }
            val bmp = app.duo.home.core.util.ImageCompressor.loadBitmap(context, uri, maxSide = 1024)
            if (bmp == null) {
                ui.update { it.copy(message = "Не вышло прочитать картинку") }
                return@launch
            }
            val b64 = app.duo.home.core.util.ImageCompressor.toWebpBase64(bmp, maxSide = 1024, quality = 80)
            dashboard.saveParcel(m.familyId, full.copy(screenshotsBase64Webp = full.screenshotsBase64Webp + b64)).fold(
                onSuccess = { haptics.success(); ui.update { it.copy(message = "Скриншот добавлен 📷") } },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** 📷 Ф11: удалить скриншот посылки по индексу. */
    fun removeParcelScreenshot(parcel: Parcel, index: Int) {
        val m = me.value ?: return
        if (m.familyId.isBlank() || parcel.id.isBlank() || index !in parcel.screenshotsBase64Webp.indices) return
        viewModelScope.launch {
            // B1: индекс относится к полной копии из листа; режем по ней же.
            val full = dashboard.fetchParcel(m.familyId, parcel.id) ?: parcel
            if (index !in full.screenshotsBase64Webp.indices) return@launch
            val next = full.screenshotsBase64Webp.filterIndexed { i, _ -> i != index }
            dashboard.saveParcel(m.familyId, full.copy(screenshotsBase64Webp = next)).fold(
                onSuccess = { haptics.tap(); ui.update { it.copy(message = "Скриншот удалён") } },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** 📦 Ручное добавление посылки (без QR): трек или код получения — минимум одно. */
    fun addParcelManual(shop: String, track: String, code: String, address: String) {
        val m = me.value ?: return
        if (m.familyId.isBlank()) return
        val cleanTrack = track.trim().uppercase()
        val cleanCode = code.trim()
        if (cleanTrack.isBlank() && cleanCode.isBlank() && address.isBlank()) {
            ui.update { it.copy(message = "Укажите трек-номер, код или адрес") }
            return
        }
        viewModelScope.launch {
            if (cleanTrack.isNotBlank() && parcels.first().any { it.barcodeValue.equals(cleanTrack, ignoreCase = true) }) {
                ui.update { it.copy(message = "Такая посылка уже есть") }
                return@launch
            }
            dashboard.addParcel(
                m.familyId,
                Parcel(
                    shop = shop.trim(),
                    barcodeValue = cleanTrack,
                    pickupCodeDigits = cleanCode,
                    pickupAddress = address.trim(),
                    status = "ожидается",
                    createdAt = Dates.now(),
                ),
            ).fold(
                onSuccess = { haptics.success(); ui.update { it.copy(message = "Посылка добавлена 📦") } },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** 🔗 Ф11 (§3.3): ручное добавление ссылки + авто-категория та же, что при «Поделиться → Duo». */
    fun addLink(url: String, title: String) {
        val m = me.value ?: return
        if (m.familyId.isBlank()) return
        val cleaned = url.trim()
        if (cleaned.isBlank()) {
            ui.update { it.copy(message = "Вставьте ссылку") }
            return
        }
        val normalized = if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) cleaned else "https://$cleaned"
        if (!normalized.contains('.')) {
            ui.update { it.copy(message = "Похоже, это не ссылка") }
            return
        }
        viewModelScope.launch {
            dashboard.saveLink(
                m.familyId,
                app.duo.home.data.model.SavedLink(url = normalized, title = title.trim(), createdAt = Dates.now()),
            ).fold(
                onSuccess = { saved ->
                    haptics.success()
                    ui.update { it.copy(message = "Ссылка добавлена 🔗") }
                    // Та же фоновая сортировка, что при «Поделиться → Duo» (без ручной кнопки).
                    app.duo.home.core.ai.LinkSorter.refine(dashboard, localState, m.familyId, saved)
                },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** 🔗 Удаление ссылки из ленты. */
    fun deleteLink(id: String) {
        val m = me.value ?: return
        if (m.familyId.isBlank() || id.isBlank()) return
        viewModelScope.launch {
            dashboard.deleteLink(m.familyId, id).fold(
                onSuccess = {
                    // Undo (P1-5): оптимистично удаляем, снекбар даёт откат.
                    val deleted = linksState.value.firstOrNull { l -> l.id == id }
                    ui.update {
                        it.copy(
                            undoMessage = "Ссылка удалена",
                            undoAction = deleted?.let { l -> { restoreLink(l) } },
                        )
                    }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** Откат удаления ссылки (undo-снекбар). */
    private fun restoreLink(link: app.duo.home.data.model.SavedLink) {
        val m = me.value ?: return
        viewModelScope.launch { dashboard.saveLink(m.familyId, link) }
    }

    /** 🗑 Удаление посылки (лист и свайп в списке) с откатом по снекбару, как у ссылок. */
    fun deleteParcel(parcel: Parcel) {
        val m = me.value ?: return
        if (m.familyId.isBlank() || parcel.id.isBlank()) return
        viewModelScope.launch {
            // B1: для undo захватываем полную копию — lean-восстановление потеряло бы скриншоты.
            val full = dashboard.fetchParcel(m.familyId, parcel.id) ?: parcel
            dashboard.deleteParcel(m.familyId, parcel.id).fold(
                onSuccess = {
                    ui.update {
                        it.copy(
                            undoMessage = "Посылка удалена",
                            undoAction = { restoreParcel(full) },
                        )
                    }
                },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** Откат удаления посылки (undo-снекбар): документ со всеми полями возвращается в Firestore. */
    private fun restoreParcel(parcel: Parcel) {
        val m = me.value ?: return
        viewModelScope.launch { dashboard.saveParcel(m.familyId, parcel) }
    }

    // «Умно отсортировать» (ручной сортировщик ссылок) убран по замечанию 23.12:
    // автоматический refine при «Поделиться → Duo» остался.

    fun savePromo(shop: String, code: String, discount: String, expires: LocalDate?) {
        val m = me.value ?: return
        val clean = code.trim().uppercase()
        if (clean.isBlank()) return
        val promo = Promocode(
            id = Promocode.hashId(shop.trim(), clean),
            shop = shop.trim().ifBlank { "Магазин" },
            code = clean,
            discount = discount.trim(),
            expiresAt = expires?.let { app.duo.home.ui.kitchen.KitchenViewModel.dayMillis(it) },
            createdAt = Dates.now(),
        )
        viewModelScope.launch {
            dashboard.savePromocode(m.familyId, promo).fold(
                onSuccess = { haptics.success(); ui.update { it.copy(message = "Промокод сохранён") } },
                onFailure = { e -> ui.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    private class KitchenCounts(val items: List<ShoppingItem>, val food: List<PantryItem>, val chemistry: List<PantryItem>, val meds: List<PantryItem>)
    private class HouseCounts(val wiki: List<WikiArticle>, val maintenance: List<MaintenanceItem>, val dates: List<ImportantDate>, val docs: List<FamilyDocument>)

    companion object {
        const val PETS_DEPARTMENT = "Для питомцев"
        private val PET_WORDS = listOf("корм", "наполнител", "лакомств", "для кота", "для кошк", "для собак", "когтеточ")
        val PET_QUICK: List<String> = listOf("Корм для кота", "Корм для собаки", "Наполнитель для лотка", "Лакомства для питомца", "Пакеты для выгула", "Витамины для питомца")

        fun soon(p: PantryItem, today: LocalDate, days: Long): Boolean = p.expiresOn?.let { !it.isAfter(today.plusDays(days)) } == true

        /** Что сегодня готовим: ужин → обед → завтрак (разогрев остатков тоже считается). */
        fun todayDish(menu: List<MenuPlanEntry>, recipes: List<Recipe>): String? =
            listOf(MealType.DINNER, MealType.LUNCH, MealType.BREAKFAST).firstNotNullOfOrNull { meal ->
                menu.firstOrNull { it.mealType == meal.id }?.let { e -> "${meal.emoji} " + e.title.ifBlank { recipes.firstOrNull { it.id == e.recipeId }?.title ?: "блюдо" } }
            }
    }
}
