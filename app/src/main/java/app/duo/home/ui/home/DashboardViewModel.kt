package app.duo.home.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.Dates
import app.duo.home.core.util.SmartClipboard
import app.duo.home.data.model.CoupleDoodle
import app.duo.home.data.model.Expense
import app.duo.home.data.model.Family
import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.Member
import app.duo.home.data.model.Poke
import app.duo.home.data.model.MenuPlanEntry
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.Parcel
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.PartnerStatus
import app.duo.home.data.model.Promocode
import app.duo.home.data.model.Recipe
import app.duo.home.data.model.SavedLink
import app.duo.home.data.model.Task
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.data.preferences.NotificationPreferences
import app.duo.home.data.preferences.OwnerAsk
import app.duo.home.domain.repository.DashboardRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.PokeRepository
import app.duo.home.domain.repository.ShoppingRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.domain.usecase.FinanceMath
import app.duo.home.domain.usecase.TaskCompleter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/** Ближайшее событие для карточки «Даты». */
data class UpcomingEvent(val emoji: String, val title: String, val date: LocalDate, val daysLeft: Long)

/** Предустановленные статусы заботы (быстрые чипы). */
data class StatusPreset(val emoji: String, val text: String)

val StatusPresets = listOf(
    StatusPreset("🏠", "Дома"),
    StatusPreset("💼", "Работаю"),
    StatusPreset("🚗", "Еду домой"),
    StatusPreset("🛒", "В магазине"),
    StatusPreset("🍳", "Готовлю"),
    StatusPreset("😴", "Отдыхаю"),
    StatusPreset("🏃", "На тренировке"),
    StatusPreset("❤️", "Скучаю"),
)

/** Секция задач «Главной» (B3): отдельный поток, подписка только при видимой карточке. */
data class DashboardTasksSlice(
    val todayTasks: List<Task> = emptyList(),
    val overdueCount: Int = 0,
    val openTasksTotal: Int = 0,
)

/** Секция «Дом рядом» (B3): покупки + скоро истекающие продукты. */
data class DashboardShoppingSlice(
    val open: List<ShoppingItem> = emptyList(),
    val pantrySoon: List<PantryItem> = emptyList(),
)

/** Секция финансов месяца (B3). */
data class DashboardFinanceSlice(
    /** Суммы месяца в копейках (пакет «Деньги в копейках»). */
    val monthTotal: Long = 0L,
    val paidByMe: Long = 0L,
    val paidByPartner: Long = 0L,
)

data class DashboardUiState(
    val loading: Boolean = true,
    val me: Member? = null,
    val partner: Member? = null,
    val family: Family? = null,
    val myNickname: String = "",
    val partnerStatus: PartnerStatus? = null,
    val myStatus: PartnerStatus? = null,
    /** Задачи на сегодня + просроченные (сначала просроченные). */
    val todayTasks: List<Task> = emptyList(),
    val overdueCount: Int = 0,
    val openTasksTotal: Int = 0,
    val dinnerTitle: String? = null,
    val activeParcels: List<Parcel> = emptyList(),
    val activePromocodes: List<Promocode> = emptyList(),
    val upcoming: List<UpcomingEvent> = emptyList(),
    /** Открытые позиции списка покупок (для карточки). */
    val shoppingOpen: List<ShoppingItem> = emptyList(),
    /** Продуктов в холодильнике со сроком ≤ 3 дней (или просроченных). */
    val pantrySoon: List<PantryItem> = emptyList(),
    val monthTotal: Double = 0.0,
    /** Сколько за месяц заплатил я и сколько партнёр (без долгов — просто кто платил). */
    val monthPaidByMe: Double = 0.0,
    val monthPaidByPartner: Double = 0.0,
    val clipboard: SmartClipboard.Insight? = null,
    val refreshing: Boolean = false,
    val message: String? = null,
    /** Диалог «Кто выполнил?» при закрытии задачи (настройка «Заботы»). */
    val completingTask: Task? = null,
    /** ✏️ «Живая записка»: последний рисунок пары (мой или партнёра). */
    val doodle: CoupleDoodle? = null,
    val sendingDoodle: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val dashboard: DashboardRepository,
    private val localState: LocalStatePreferences,
    private val haptics: DuoHaptics,
    private val completer: TaskCompleter,
    private val pokes: PokeRepository,
    private val shopping: ShoppingRepository,
    private val partnerPush: app.duo.home.notifications.PartnerPush,
    private val batterySync: app.duo.home.sync.BatterySync,
    private val statusUpdater: app.duo.home.domain.usecase.StatusUpdater,
    private val notificationPrefs: NotificationPreferences,
) : ViewModel() {

    private val me: StateFlow<Member?> = userRepository.observeMe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    private val familyId: Flow<String?> = me.flatMapLatest { flowOf(it?.familyId?.takeIf { id -> id.isNotBlank() }) }

    private fun <T> perFamily(empty: T, block: (String) -> Flow<T>): Flow<T> =
        familyId.flatMapLatest { id -> if (id == null) flowOf(empty) else block(id) }

    // База шапки (B3): семья/участники/статусы нужны сразу при открытии экрана.
    private val family = perFamily<Family?>(null) { familyRepository.observeFamily(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val members = perFamily(emptyList<Member>()) { familyRepository.observeMembers(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val statuses = perFamily(emptyList<PartnerStatus>()) { dashboard.observeStatuses(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // B3: секции — отдельные StateFlow с WhileSubscribed. Upstream-слушатель Firestore
    // активен только пока карточка секции в композиции (LazyColumn-элемент виден на экране);
    // открытие «Главной» больше не стартует все слушатели разом.
    private val openTasksRaw = perFamily(emptyList<Task>()) { dashboard.observeOpenTasks(it) }
    private val menuRaw = perFamily(emptyList<MenuPlanEntry>()) { dashboard.observeMenuPlan(it, Dates.toIso(LocalDate.now())) }
    // B1: сводке нужны только заголовки/статусы — тяжёлые поля (фото, скриншоты) не тащим.
    private val recipesRaw = perFamily(emptyList<Recipe>()) { dashboard.observeRecipesLight(it) }
    private val parcelsRaw = perFamily(emptyList<Parcel>()) { dashboard.observeParcelsLight(it) }
    private val promocodesRaw = perFamily(emptyList<Promocode>()) { dashboard.observePromocodes(it) }
    private val datesRaw = perFamily(emptyList<ImportantDate>()) { dashboard.observeImportantDates(it) }
    private val expensesRaw = perFamily(emptyList<Expense>()) { dashboard.observeExpensesSince(it, 0L) }
    private val shoppingRaw = perFamily(emptyList<ShoppingItem>()) { shopping.observeItems(it) }
    private val pantryRaw = perFamily(emptyList<PantryItem>()) { shopping.observePantry(it) }
    private val doodleRaw = perFamily<CoupleDoodle?>(null) { dashboard.observeDoodle(it) }

    val tasksSlice: StateFlow<DashboardTasksSlice> = combine(openTasksRaw, me) { openTasks, _ ->
        val today = LocalDate.now()
        val todayTasks = openTasks
            .filter { it.dueDate != null && Dates.epochMillisToLocalDate(it.dueDate) <= today }
            .sortedWith(compareBy<Task> { it.dueDate }.thenByDescending { it.priority })
        DashboardTasksSlice(
            todayTasks = todayTasks,
            overdueCount = todayTasks.count { Dates.epochMillisToLocalDate(it.dueDate!!) < today },
            openTasksTotal = openTasks.size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardTasksSlice())

    val dinnerTitle: StateFlow<String?> = combine(menuRaw, recipesRaw) { menuToday, recipeList ->
        menuToday.firstOrNull { it.mealType == "dinner" }?.let { entry ->
            entry.title.ifBlank { recipeList.firstOrNull { it.id == entry.recipeId }?.title }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val activeParcels: StateFlow<List<Parcel>> = parcelsRaw
        .map { list -> list.filter { it.status != "забрано" } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activePromocodes: StateFlow<List<Promocode>> = promocodesRaw
        .map { list ->
            val now = Dates.now()
            list.filter { !it.used && (it.expiresAt == null || it.expiresAt > now) }
                .sortedBy { it.expiresAt ?: Long.MAX_VALUE }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val upcoming: StateFlow<List<UpcomingEvent>> = combine(datesRaw, me, members, family) { dateList, m, list, f ->
        upcomingEvents(LocalDate.now(), m, list.firstOrNull { it.uid != m?.uid }, f, dateList)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val shoppingSlice: StateFlow<DashboardShoppingSlice> = combine(shoppingRaw, pantryRaw) { shopList, pantryList ->
        val today = LocalDate.now()
        DashboardShoppingSlice(
            open = shopList.filter { !it.checked }.sortedBy { it.createdAt },
            pantrySoon = pantryList
                .filter { p -> p.expiresOn?.let { !it.isAfter(today.plusDays(3)) } == true }
                .sortedBy { it.expiresAt },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardShoppingSlice())

    val financeSlice: StateFlow<DashboardFinanceSlice> = combine(expensesRaw, me, members) { expenseList, m, list ->
        val partner = list.firstOrNull { it.uid != m?.uid }
        val month = java.time.YearMonth.now()
        DashboardFinanceSlice(
            monthTotal = FinanceMath.inMonth(expenseList, month).sumOf { it.amountK },
            paidByMe = FinanceMath.inMonth(expenseList, month).filter { it.paidByUid == m?.uid }.sumOf { it.amountK },
            paidByPartner = FinanceMath.inMonth(expenseList, month).filter { partner != null && it.paidByUid == partner.uid }.sumOf { it.amountK },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardFinanceSlice())

    val doodleState: StateFlow<CoupleDoodle?> = doodleRaw
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val transient = MutableStateFlow(DashboardUiState())

    /** Только база шапки + транзиентные поля; секции — отдельными потоками выше (B3). */
    val state: StateFlow<DashboardUiState> = combine(me, family, members, statuses, transient) { m, f, list, st, t ->
        val partner = list.firstOrNull { it.uid != m?.uid }
        t.copy(
            loading = m == null,
            me = m,
            partner = partner,
            family = f,
            myNickname = list.firstOrNull { it.uid == m?.uid }?.customNicknameByPartner.orEmpty(),
            partnerStatus = st.firstOrNull { it.uid == partner?.uid },
            myStatus = st.firstOrNull { it.uid == m?.uid },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    // ---------------- ✏️ Живая записка ----------------

    /**
     * Отправить рисунок с холста: сжимаем до WebP 400×250 (~5–10 КБ) в фоне и кладём в
     * `statuses/coupleDoodle` — у партнёра он тут же появится на Главной и в виджете.
     */
    fun sendDoodle(bitmap: android.graphics.Bitmap, caption: String, nothingStyle: Boolean) {
        val m = me.value ?: return
        if (m.familyId.isBlank()) return
        transient.update { it.copy(sendingDoodle = true) }
        viewModelScope.launch {
            val encoded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                app.duo.home.core.util.ImageCompressor.toWebpBase64(bitmap, CoupleDoodle.WIDTH, DOODLE_QUALITY)
            }
            val now = Dates.now()
            val text = caption.trim().take(80)
            val doodle = CoupleDoodle(imageBase64Webp = encoded, caption = text, authorUid = m.uid, createdAt = now, nothingStyle = nothingStyle)
            dashboard.sendDoodle(m.familyId, doodle).fold(
                onSuccess = {
                    haptics.nothingPulse()
                    val partner = state.value.partner
                    if (partner != null) {
                        val myName = m.customNicknameByPartner.ifBlank { m.displayName }
                        // Ключ совпадает с тем, что посчитает получатель из Firestore — уведомление не задвоится.
                        runCatching {
                            partnerPush.send(
                                partner,
                                app.duo.home.sync.NotificationSync.doodleKey(m.uid, now),
                                app.duo.home.notifications.DuoNotificationChannels.POKE_LOVE,
                                app.duo.home.sync.NotificationSync.doodleTitle(myName),
                                text.ifBlank { "Откройте Duo — на Главной вас ждёт рисунок ❤️" },
                                "today",
                            )
                        }
                    }
                    transient.update { it.copy(sendingDoodle = false, message = "Рисунок уже на экране у партнёра ❤️") }
                },
                onFailure = { e -> transient.update { it.copy(sendingDoodle = false, message = "Не удалось отправить рисунок: ${e.message}") } },
            )
        }
    }

    // ---------------- Статус ----------------

    /**
     * Мой статус. Для «Еду домой» передаётся [etaMinutes] — партнёр получит уведомление с обратным отсчётом
     * (канал «Еду домой») и push, если он настроен. К любому статусу прикладывается текущий заряд.
     */
    fun setMyStatus(emoji: String, text: String, etaMinutes: Int? = null) {
        val m = me.value ?: return
        if (m.familyId.isBlank()) return
        val partner = state.value.partner
        viewModelScope.launch {
            statusUpdater.set(m, partner, emoji, text, etaMinutes)
                .onSuccess { haptics.tap() }
                .onFailure { e -> transient.update { it.copy(message = "Не удалось обновить статус: ${e.message}") } }
        }
    }

    /** При возврате в приложение — поделиться зарядом (если включено). */
    fun syncBattery() {
        val m = me.value ?: return
        viewModelScope.launch { runCatching { batterySync.sync(m, state.value.partner) } }
    }

    /** «Тыкнуть» партнёра: запись в Firestore + прямой push на его телефоны. */
    fun sendPoke(emoji: String, text: String, kind: String) {
        val m = me.value ?: return
        val partner = state.value.partner ?: return
        if (m.familyId.isBlank() || text.isBlank()) return
        val poke = Poke(
            fromUid = m.uid,
            toUid = partner.uid,
            emoji = emoji,
            text = text,
            kind = kind,
        )
        viewModelScope.launch {
            pokes.send(m.familyId, poke).fold(
                onSuccess = { saved ->
                    haptics.nothingPulse()
                    val myName = m.customNicknameByPartner.ifBlank { m.displayName }
                    partnerPush.send(
                        partner = partner,
                        key = app.duo.home.sync.NotificationSync.pokeKey(saved.id),
                        channelId = app.duo.home.notifications.DuoNotificationChannels.forPoke(kind),
                        title = app.duo.home.sync.NotificationSync.pokeTitle(myName, emoji),
                        body = text,
                        deepLink = "today",
                    )
                    val name = partner.customNicknameByPartner.ifBlank { partner.displayName }
                    transient.update { it.copy(message = "Тык отправлен: $emoji $text → $name") }
                },
                onFailure = { e -> transient.update { it.copy(message = "Не удалось тыкнуть: ${e.message}") } },
            )
        }
    }

    // ---------------- Задачи ----------------

    fun addQuickTask(title: String, assigneeUid: String, dueToday: Boolean) {
        val m = me.value ?: return
        if (title.isBlank() || m.familyId.isBlank()) return
        viewModelScope.launch {
            val task = Task(
                title = title.trim(),
                assigneeUid = assigneeUid,
                dueDate = if (dueToday) LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() else null,
                createdByUid = m.uid,
            )
            dashboard.addTask(m.familyId, task)
                .onSuccess { haptics.tap(); transient.update { it.copy(message = "Задача добавлена") } }
                .onFailure { e -> transient.update { it.copy(message = "Не удалось добавить: ${e.message}") } }
        }
    }

    fun toggleTask(task: Task) {
        val m = me.value ?: return
        // Спрашивать «кто выполнил» — и здесь, с домашнего экрана (замечание 22.12):
        // раньше закрытие с чекбокса назначало задачу без диалога.
        // Б3: настройка читается в момент действия (OwnerAsk), не кэшем .value.
        viewModelScope.launch {
            if (!task.done && OwnerAsk.enabled(notificationPrefs.settings)) {
                transient.update { it.copy(completingTask = task) }
            } else {
                runToggle(task, ownerUid = if (!task.done) m.uid else null)
            }
        }
    }

    /** Выбор в диалоге «Кто выполнил?» («Мне» / партнёр / «Вместе»). */
    fun confirmComplete(task: Task, ownerUid: String) {
        transient.update { it.copy(completingTask = null) }
        runToggle(task, ownerUid)
    }

    fun cancelComplete() = transient.update { it.copy(completingTask = null) }

    private fun runToggle(task: Task, ownerUid: String?) {
        val m = me.value ?: return
        val memberUids = listOfNotNull(m.uid, state.value.partner?.uid)
        viewModelScope.launch {
            completer.setDone(m.familyId, task, !task.done, m.uid, memberUids, ownerUid).onSuccess { out ->
                if (out.next != null) transient.update { it.copy(message = "Готово! Повтор создан" + if (task.rotate) " — теперь очередь партнёра" else "") }
                else if (out.loggedToCalendar) transient.update { it.copy(message = "✅ записано в календарь") }
            }
        }
    }

    // ---------------- Промокоды, ссылки, даты ----------------

    fun savePromocode(shop: String, code: String, discount: String, expires: LocalDate?) {
        val m = me.value ?: return
        viewModelScope.launch {
            val promo = Promocode(
                shop = shop.trim().ifBlank { "Магазин" },
                code = code.trim().uppercase(),
                discount = discount.trim(),
                expiresAt = expires?.atTime(23, 59)?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
                sourcePackage = "clipboard",
            )
            dashboard.savePromocode(m.familyId, promo)
                .onSuccess { haptics.success(); transient.update { it.copy(message = "Промокод сохранён 🎟️") }; dismissClipboard(markHandled = true) }
                .onFailure { e -> transient.update { it.copy(message = "Не удалось сохранить: ${e.message}") } }
        }
    }

    fun markPromocodeUsed(promo: Promocode) {
        val m = me.value ?: return
        viewModelScope.launch { dashboard.setPromocodeUsed(m.familyId, promo.id, true).onSuccess { haptics.tap() } }
    }

    fun saveLink(url: String, category: String, title: String) {
        val m = me.value ?: return
        viewModelScope.launch {
            dashboard.saveLink(m.familyId, SavedLink(url = url, category = category, title = title.trim()))
                .onSuccess { saved ->
                    haptics.success()
                    transient.update { it.copy(message = "Ссылка сохранена 🔗") }
                    dismissClipboard(markHandled = true)
                    // ИИ-уточнение категории в фоне (молча, без ключа — без изменений).
                    app.duo.home.core.ai.LinkSorter.refine(dashboard, localState, m.familyId, saved)
                }
                .onFailure { e -> transient.update { it.copy(message = "Не удалось сохранить: ${e.message}") } }
        }
    }

    fun addImportantDate(title: String, date: LocalDate, yearly: Boolean) {
        val m = me.value ?: return
        if (title.isBlank()) return
        viewModelScope.launch {
            dashboard.addImportantDate(m.familyId, ImportantDate(title = title.trim(), date = Dates.toIso(date), repeatYearly = yearly))
                .onSuccess { haptics.tap(); transient.update { it.copy(message = "Дата добавлена 📅") } }
                .onFailure { e -> transient.update { it.copy(message = "Не удалось добавить: ${e.message}") } }
        }
    }

    // ---------------- Буфер обмена ----------------

    /** Вызывается, когда окно получает фокус: только тогда Android отдаёт содержимое буфера. */
    fun checkClipboard() {
        viewModelScope.launch {
            val insight = SmartClipboard.analyze(SmartClipboard.readText(context)) ?: return@launch
            if (insight.hash == localState.lastClipboardHash()) return@launch
            transient.update { it.copy(clipboard = insight) }
        }
    }

    fun dismissClipboard(markHandled: Boolean = true) {
        val current = transient.value.clipboard
        transient.update { it.copy(clipboard = null) }
        if (markHandled && current != null) viewModelScope.launch { localState.markClipboardHandled(current.hash) }
    }

    // ---------------- Pull-to-refresh ----------------

    fun refresh() {
        val m = me.value ?: return
        if (transient.value.refreshing) return
        viewModelScope.launch {
            transient.update { it.copy(refreshing = true) }
            val started = System.currentTimeMillis()
            runCatching { userRepository.registerCurrentDevice() }
            if (m.familyId.isNotBlank()) dashboard.refreshFromServer(m.familyId)
            val elapsed = System.currentTimeMillis() - started
            if (elapsed < 600) delay(600 - elapsed)
            transient.update { it.copy(refreshing = false) }
        }
    }

    fun consumeMessage() = transient.update { it.copy(message = null) }

    // ---------------- Вычисления ----------------

    companion object {
        /** WebP-качество рисунка: линии на ровном фоне жмутся отлично — 400×250 выходит ~5–10 КБ. */
        const val DOODLE_QUALITY = 70

        /** Ближайшие события: дни рождения обоих, годовщина отношений и важные даты (до 90 дней вперёд). */
        fun upcomingEvents(today: LocalDate, me: Member?, partner: Member?, family: Family?, dates: List<ImportantDate>): List<UpcomingEvent> {
            val events = mutableListOf<UpcomingEvent>()
            fun add(emoji: String, title: String, iso: String?, yearly: Boolean) {
                val base = Dates.fromIso(iso) ?: return
                val next = nextOccurrence(today, base, yearly) ?: return
                val days = ChronoUnit.DAYS.between(today, next)
                if (days <= 90) events += UpcomingEvent(emoji, title, next, days)
            }
            me?.let { add("🎂", "Ваш день рождения", it.birthDate, yearly = true) }
            partner?.let { add("🎂", "День рождения: ${it.customNicknameByPartner.ifBlank { it.displayName }}", it.birthDate, yearly = true) }
            family?.relationshipStartDate?.let { start ->
                val base = Dates.fromIso(start)
                if (base != null) {
                    val next = nextOccurrence(today, base, yearly = true)
                    if (next != null && next.year > base.year) add("💞", "Годовщина: ${next.year - base.year} ${pluralYears(next.year - base.year)} вместе", start, yearly = true)
                }
            }
            dates.forEach { add(app.duo.home.ui.house.DateKind.of(it.kind).emoji, it.title, it.date, it.repeatYearly) }
            return events.sortedBy { it.daysLeft }.take(4)
        }

        fun nextOccurrence(today: LocalDate, base: LocalDate, yearly: Boolean): LocalDate? {
            if (!yearly) return base.takeIf { !it.isBefore(today) }
            val md = MonthDay.from(base)
            val thisYear = md.atYear(today.year)
            return if (thisYear.isBefore(today)) md.atYear(today.year + 1) else thisYear
        }

        fun pluralYears(n: Int): String {
            val m10 = n % 10
            val m100 = n % 100
            return when {
                m100 in 11..14 -> "лет"
                m10 == 1 -> "год"
                m10 in 2..4 -> "года"
                else -> "лет"
            }
        }

    }
}
