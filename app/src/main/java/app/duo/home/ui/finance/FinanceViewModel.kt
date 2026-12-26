package app.duo.home.ui.finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Expense
import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.FnsReceipt
import app.duo.home.data.model.Member
import app.duo.home.data.model.MeterReading
import app.duo.home.data.model.MeterType
import app.duo.home.data.model.PinnedExpense
import app.duo.home.data.model.RecurringPayment
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.FinanceRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.domain.usecase.FinanceMath
import app.duo.home.domain.usecase.MeterRow
import app.duo.home.domain.usecase.MonthSummary
import app.duo.home.domain.usecase.RecurringStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

enum class FinanceTab(val title: String) { EXPENSES("Расходы"), PAYMENTS("Платежи"), METERS("Счётчики") }

/** Группа трат за один день. */
data class ExpenseDay(val date: LocalDate, val items: List<Expense>, val total: Long)

data class FinanceUiState(
    val loading: Boolean = true,
    val me: Member? = null,
    val partner: Member? = null,
    val tab: FinanceTab = FinanceTab.EXPENSES,
    val month: YearMonth = YearMonth.now(),
    val expenses: List<Expense> = emptyList(),
    val days: List<ExpenseDay> = emptyList(),
    /** Фильтр списка трат по категории (тап по строке статистики); null — показываем всё. */
    val filterCategory: String? = null,
    /** Ф2: фильтр по подкатегории внутри выбранной категории (тап по подстроке статистики); null — любая. */
    val filterSubcategory: String? = null,
    /** У3: фильтр по «кто платил» (тап по пилюле в «Платили»); null — все. */
    val filterPayer: String? = null,
    val summary: MonthSummary? = null,
    val recurring: List<RecurringStatus> = emptyList(),
    val readings: List<MeterReading> = emptyList(),
    val settings: FinanceSettings = FinanceSettings(),
    val meterTypes: List<MeterType> = MeterType.DEFAULT,
    val meterRows: Map<MeterType, List<MeterRow>> = emptyMap(),
    // --- листы/диалоги ---
    val editingExpense: Expense? = null,
    /** У12 фаза 3: карточка просмотра траты (тап по строке → просмотр → «Редактировать»). */
    val viewingExpense: Expense? = null,
    val scanning: Boolean = false,
    val editingRecurring: RecurringPayment? = null,
    /** У12 фаза 3: карточка просмотра регулярного платежа (тап по строке → просмотр → «Редактировать»). */
    val viewingRecurring: RecurringPayment? = null,
    val paying: RecurringStatus? = null,
    val addingReading: MeterType? = null,
    val tariffsOpen: Boolean = false,
    val message: String? = null,
    // --- PR-6 (Cashew-идеи) ---
    /** Открытый диалог лимита категории (null — закрыт). */
    val limitCategory: String? = null,
    /** Ф2: открытый диалог лимита подкатегории — пара (родитель, подкатегория); null — закрыт. */
    val limitSub: Pair<String, String>? = null,
    /** Undo-снекбар: «Записано · Отменить» для быстрой траты (pinned). */
    val undoMessage: String? = null,
    val undoAction: (() -> Unit)? = null,
) {
    val isCurrentMonth: Boolean get() = month == YearMonth.now()
    /** Тариф в копейках за единицу: деньги-значение из настроек или дефолт типа. */
    fun tariffK(t: MeterType): Long = settings.tariffKopecks(t.id) ?: t.defaultTariffKopecks
    fun member(uid: String): Member? = when (uid) {
        me?.uid -> me
        partner?.uid -> partner
        else -> null
    }

    fun name(uid: String): String {
        val p = partner
        return when {
            uid == me?.uid -> "Я"
            p != null && uid == p.uid -> p.customNicknameByPartner.ifBlank { p.displayName }.ifBlank { "Партнёр" }
            else -> "?"
        }
    }

    /** Эмодзи категории с учётом правок встроенных и пользовательских категорий семьи. */
    fun categoryEmoji(name: String): String = ExpenseCategories.emojiFor(name, settings)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FinanceViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val finance: FinanceRepository,
    private val haptics: DuoHaptics,
    private val localState: app.duo.home.data.preferences.LocalStatePreferences,
) : ViewModel() {

    private val me = userRepository.observeMe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    private fun <T> perFamily(empty: T, block: (String) -> Flow<T>) =
        me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(empty) else block(m!!.familyId) }

    private val ui = MutableStateFlow(FinanceUiState())
    private val members = perFamily(emptyList<Member>()) { familyRepository.observeMembers(it) }
    private val expenses = perFamily(emptyList<Expense>()) { finance.observeExpenses(it) }
    private val recurring = perFamily(emptyList<RecurringPayment>()) { finance.observeRecurring(it) }
    private val readings = perFamily(emptyList<MeterReading>()) { finance.observeReadings(it) }
    private val settings = perFamily(FinanceSettings()) { finance.observeSettings(it) }

    val state: StateFlow<FinanceUiState> = combine(
        combine(me, members) { m, list -> m to list },
        expenses, recurring, readings,
        combine(settings, ui) { s, u -> s to u },
    ) { (m, memberList), exp, rec, rd, (st, u) ->
        val partner = memberList.firstOrNull { it.uid != m?.uid }
        val today = LocalDate.now()
        val monthList = FinanceMath.inMonth(exp, u.month).sortedByDescending { it.date }
        val visible = FinanceMath.applyFilters(monthList, u.filterCategory, u.filterPayer, u.filterSubcategory)
        val days = visible.groupBy { Dates.epochMillisToLocalDate(it.date) }.entries.sortedByDescending { it.key }
            .map { (d, l) -> ExpenseDay(d, l, l.sumOf { it.amountK }) }
        val types = st.meters.mapNotNull { MeterType.of(it) }.ifEmpty { MeterType.DEFAULT }
        u.copy(
            loading = m == null,
            me = m,
            partner = partner,
            expenses = exp,
            days = days,
            summary = FinanceMath.summary(exp, u.month, m?.uid, partner?.uid),
            recurring = FinanceMath.recurringStatuses(rec, u.month, today),
            readings = rd,
            settings = st,
            meterTypes = types,
            meterRows = types.associateWith { t -> FinanceMath.meterRows(rd, t, st.tariffKopecks(t.id) ?: t.defaultTariffKopecks) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FinanceUiState())

    private val familyId: String? get() = me.value?.familyId?.takeIf { it.isNotBlank() }
    private val uid: String get() = me.value?.uid.orEmpty()

    fun consumeMessage() = ui.update { it.copy(message = null) }
    fun setTab(t: FinanceTab) {
        haptics.tap()
        ui.update { it.copy(tab = t) }
    }
    fun shiftMonth(delta: Int) = ui.update { it.copy(month = it.month.plusMonths(delta.toLong())) }
    fun toToday() = ui.update { it.copy(month = YearMonth.now()) }

    /** У2: переход к выбранному периоду (дата из пикера в шапке); не дальше текущего месяца. */
    fun jumpToMonth(target: YearMonth) = ui.update { it.copy(month = FinanceMath.boundMonth(target, YearMonth.now())) }

    /**
     * Тап по категории в статистике: показать только её траты (повторный тап — снять фильтр).
     * Ф2: смена/снятие категории всегда сбрасывает фильтр подкатегории.
     */
    fun setCategoryFilter(category: String?) = ui.update {
        if (it.filterCategory == category) it.copy(filterCategory = null, filterSubcategory = null)
        else it.copy(filterCategory = category, filterSubcategory = null)
    }

    /** Ф2: тап по подкатегории в статистике: фильтр по паре (повторный тап — снять подкатегорию). */
    fun setSubcategoryFilter(category: String, subcategory: String) = ui.update {
        if (it.filterCategory == category && it.filterSubcategory == subcategory) it.copy(filterSubcategory = null)
        else it.copy(filterCategory = category, filterSubcategory = subcategory)
    }

    /** У3: тап по пилюле «Платили»: показать только его траты (повторный тап — снять фильтр). */
    fun setPayerFilter(payer: String?) = ui.update { it.copy(filterPayer = if (it.filterPayer == payer) null else payer) }

    /** Своя категория трат — в настройки семьи; дубликаты (в т.ч. встроенные) отклоняются. */
    fun addCustomCategory(name: String, emoji: String) {
        val fid = familyId ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return
        val settingsNow = state.value.settings
        val exists = ExpenseCategories.ALL.any { it.name.equals(clean, true) } ||
            settingsNow.customCategories.any { it.name.equals(clean, true) }
        if (exists) { ui.update { it.copy(message = "Категория «$clean» уже есть") }; return }
        val updated = settingsNow.copy(customCategories = settingsNow.customCategories + ExpenseCategories.CustomCategory(clean, emoji))
        viewModelScope.launch {
            finance.saveSettings(fid, updated).fold(
                onSuccess = { haptics.tap(); ui.update { it.copy(message = "Категория «$clean» добавлена") } },
                onFailure = { e -> ui.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    // ---------------------------------------------------------------- траты

    fun newExpense(prefill: Expense? = null) = ui.update {
        it.copy(editingExpense = prefill ?: Expense(paidByUid = uid, date = Dates.now(), category = ""), scanning = false)
    }

    fun edit(e: Expense) = ui.update { it.copy(editingExpense = e) }
    fun closeEditor() = ui.update { it.copy(editingExpense = null) }

    /** У12 фаза 3: просмотр траты; «Редактировать» — в редактор, просмотр закрыт (после правок — в список). */
    fun openExpenseView(e: Expense?) = ui.update { it.copy(viewingExpense = e) }
    fun editExpenseFromView(e: Expense) = ui.update { it.copy(viewingExpense = null, editingExpense = e) }

    /** Ф1: общая чистка траты перед записью (одиночной и частями) — поведение как раньше в saveExpense. */
    private fun cleanExpense(e: Expense): Expense {
        // Ф2: подкатегория обязательна при наличии подкатегорий у категории — пустую добиваем первой эффективной.
        val cat = e.category.ifBlank { ExpenseCategories.guess(e.title) }
        val sub = e.subcategory.ifBlank {
            ExpenseCategories.subcategoriesOf(cat, state.value.settings).firstOrNull()?.name.orEmpty()
        }
        return e.copy(
            title = e.title.trim().ifBlank { ExpenseCategories.emojiFor(e.category, state.value.settings) + " " + e.category.ifBlank { "Трата" } }.trim(),
            category = cat,
            subcategory = sub,
            paidByUid = e.paidByUid.ifBlank { uid },
            createdByUid = e.createdByUid.ifBlank { uid },
        )
    }

    fun saveExpense(e: Expense) {
        val fid = familyId ?: return
        if (e.amountK <= 0) { ui.update { it.copy(message = "Введите сумму") }; return }
        val clean = cleanExpense(e)
        viewModelScope.launch {
            val result: Result<Unit> = if (clean.id.isBlank()) finance.addExpense(fid, clean).map { } else finance.updateExpense(fid, clean)
            result.fold(
                onSuccess = { haptics.success(); ui.update { it.copy(editingExpense = null, message = "Записали ${FinanceMath.moneyExactK(clean.amountK)} · ${clean.title}") } },
                onFailure = { err -> ui.update { it.copy(message = "Не сохранилось: ${err.message}") } },
            )
        }
    }

    /**
     * Ф1 «Разделить чек»: записать трату частями. [replaceExpenseId] — id исходной траты
     * при разделении уже записанной (батч удаляет её теми же записями, атомарно).
     */
    fun saveSplitExpenses(parts: List<Expense>, replaceExpenseId: String?) {
        val fid = familyId ?: return
        if (parts.isEmpty() || parts.any { it.amountK <= 0 }) { ui.update { it.copy(message = "Проверьте суммы частей") }; return }
        val cleanParts = parts.map { cleanExpense(it) }
        viewModelScope.launch {
            finance.addExpenses(fid, cleanParts, replaceExpenseId).fold(
                onSuccess = { saved ->
                    haptics.success()
                    val total = FinanceMath.moneyK(saved.sumOf { it.amountK })
                    val msg = if (replaceExpenseId != null) "Разделили на ${saved.size} траты · $total" else "Записали ${saved.size} траты · $total"
                    ui.update { it.copy(editingExpense = null, message = msg) }
                },
                onFailure = { err -> ui.update { it.copy(message = "Не сохранилось: ${err.message}") } },
            )
        }
    }

    fun deleteExpense(e: Expense, offerUndo: Boolean = true) {
        val fid = familyId ?: return
        viewModelScope.launch {
            finance.deleteExpense(fid, e.id).fold(
                onSuccess = {
                    haptics.success()
                    if (offerUndo) {
                        ui.update {
                            it.copy(
                                editingExpense = null,
                                undoMessage = "Удалили «${e.title}»",
                                undoAction = { restoreExpense(e) },
                            )
                        }
                    } else {
                        ui.update { it.copy(editingExpense = null, message = "Удалили «${e.title}»") }
                    }
                },
                onFailure = { err -> ui.update { it.copy(message = "Не удалось удалить: ${err.message}") } },
            )
        }
    }

    private fun restoreExpense(e: Expense) {
        val fid = familyId ?: return
        viewModelScope.launch { finance.addExpense(fid, e) }
    }

    // ---------------------------------------------------------------- чек ФНС

    fun startScan() = ui.update { it.copy(scanning = true) }
    fun stopScan() = ui.update { it.copy(scanning = false) }

    /** Результат сканера или вставленная строка QR. */
    fun onReceipt(raw: String) {
        val r = FnsReceipt.parse(raw)
        if (r == null) {
            ui.update { it.copy(scanning = false, message = "Это не QR чека ФНС (нужны параметры t, s, fn, i, fp)") }
            return
        }
        haptics.success()
        val dup = state.value.expenses.firstOrNull { it.receiptFnQrRaw.isNotBlank() && sameReceipt(it.receiptFnQrRaw, r) }
        if (dup != null) {
            ui.update { it.copy(scanning = false, message = "Этот чек уже записан: «${dup.title}» ${FinanceMath.moneyExactK(dup.amountK)}") }
            return
        }
        newExpense(
            Expense(
                title = "Чек",
                amount = r.sumKopecks / 100.0,
                amountKopecks = r.sumKopecks,
                paidByUid = uid,
                date = r.dateMillis ?: Dates.now(),
                receiptFnQrRaw = r.raw,
                category = "Продукты",
            ),
        )
    }

    private fun sameReceipt(raw: String, r: FnsReceipt): Boolean {
        val other = FnsReceipt.parse(raw) ?: return false
        return other.fn == r.fn && other.fd == r.fd && other.fp == r.fp && r.fn.isNotBlank()
    }

    // ---------------------------------------------------------------- регулярные платежи

    fun newRecurring() = ui.update { it.copy(editingRecurring = RecurringPayment(dayOfMonth = 10)) }
    fun editRecurring(r: RecurringPayment) = ui.update { it.copy(editingRecurring = r) }
    fun closeRecurring() = ui.update { it.copy(editingRecurring = null) }

    /** У12 фаза 3: просмотр регулярного платежа; «Редактировать» — в редактор, просмотр закрыт (после правок — в список). */
    fun openRecurringView(r: RecurringPayment?) = ui.update { it.copy(viewingRecurring = r) }
    fun editRecurringFromView(r: RecurringPayment) = ui.update { it.copy(viewingRecurring = null, editingRecurring = r) }

    fun saveRecurring(r: RecurringPayment) {
        val fid = familyId ?: return
        if (r.title.isBlank()) return
        viewModelScope.launch {
            finance.upsertRecurring(fid, r.copy(title = r.title.trim(), dayOfMonth = r.dayOfMonth.coerceIn(1, 31)))
                .onSuccess { haptics.success(); ui.update { it.copy(editingRecurring = null, message = "Сохранили «${r.title.trim()}»") } }
        }
    }

    fun deleteRecurring(r: RecurringPayment) {
        val fid = familyId ?: return
        viewModelScope.launch {
            finance.deleteRecurring(fid, r.id).fold(
                onSuccess = {
                    haptics.success()
                    ui.update {
                        it.copy(
                            editingRecurring = null,
                            undoMessage = "Удалили «${r.title}»",
                            undoAction = { restoreRecurring(r) },
                        )
                    }
                },
                onFailure = { err -> ui.update { it.copy(message = "Не удалось удалить: ${err.message}") } },
            )
        }
    }

    private fun restoreRecurring(r: RecurringPayment) {
        val fid = familyId ?: return
        viewModelScope.launch { finance.upsertRecurring(fid, r) }
    }

    fun askPay(status: RecurringStatus) = ui.update { it.copy(paying = status) }
    fun closePay() = ui.update { it.copy(paying = null) }

    /** «Оплачено»: записываем трату и отмечаем период. */
    fun pay(status: RecurringStatus, amountKopecks: Long, paidByUid: String) {
        val fid = familyId ?: return
        if (amountKopecks <= 0) { ui.update { it.copy(message = "Введите сумму") }; return }
        val r = status.payment
        viewModelScope.launch {
            finance.addExpense(
                fid,
                Expense(
                    title = r.title, amount = amountKopecks / 100.0, amountKopecks = amountKopecks, paidByUid = paidByUid.ifBlank { uid }, category = r.category,
                    date = Dates.now(), recurringId = r.id, period = status.period, createdByUid = uid,
                ),
            ).onSuccess {
                finance.upsertRecurring(fid, r.copy(lastPaidPeriod = status.period, lastPaidAt = Dates.now(), lastPaidByUid = paidByUid.ifBlank { uid }, amountKopecks = if (r.amountK <= 0) r.amountKopecks else amountKopecks, amount = if (r.amountK <= 0) r.amount else amountKopecks / 100.0))
                haptics.success()
                ui.update { it.copy(paying = null, message = "«${r.title}» за ${status.period} оплачен: ${FinanceMath.moneyExactK(amountKopecks)}") }
            }
        }
    }

    /** Отменить отметку оплаты за текущий период (саму трату не удаляем — её можно убрать в списке). */
    fun unpay(status: RecurringStatus) {
        val fid = familyId ?: return
        viewModelScope.launch { finance.upsertRecurring(fid, status.payment.copy(lastPaidPeriod = "", lastPaidByUid = "")) }
    }

    // ---------------------------------------------------------------- счётчики

    fun askReading(t: MeterType) = ui.update { it.copy(addingReading = t) }
    fun closeReading() = ui.update { it.copy(addingReading = null) }

    fun addReading(t: MeterType, value: Double, date: LocalDate) {
        val fid = familyId ?: return
        val last = FinanceMath.lastReading(state.value.readings, t)
        if (last != null && value < last.value && FinanceMath.startOfDayMillis(date) >= last.date) {
            ui.update { it.copy(message = "Показание меньше предыдущего (${FinanceMath.formatReading(last.value)}) — проверьте цифры") }
            return
        }
        viewModelScope.launch {
            finance.addReading(fid, MeterReading(type = t.id, value = value, date = FinanceMath.startOfDayMillis(date), enteredByUid = uid))
                .onSuccess { haptics.success(); ui.update { it.copy(addingReading = null, message = "${t.emoji} ${t.short}: ${FinanceMath.formatReading(value)} ${t.unit}") } }
        }
    }

    fun deleteReading(r: MeterReading) {
        val fid = familyId ?: return
        viewModelScope.launch {
            finance.deleteReading(fid, r.id).fold(
                onSuccess = {
                    haptics.success()
                    ui.update {
                        it.copy(
                            undoMessage = "Показание удалено",
                            undoAction = { restoreReading(r) },
                        )
                    }
                },
                onFailure = { err -> ui.update { it.copy(message = "Не удалось удалить: ${err.message}") } },
            )
        }
    }

    private fun restoreReading(r: MeterReading) {
        val fid = familyId ?: return
        viewModelScope.launch { finance.addReading(fid, r) }
    }

    fun openTariffs() = ui.update { it.copy(tariffsOpen = true) }
    fun closeTariffs() = ui.update { it.copy(tariffsOpen = false) }

    fun saveSettings(tariffsKopecks: Map<String, Long>, meters: List<String>, budgetKopecks: Long) {
        val fid = familyId ?: return
        viewModelScope.launch {
            // Пишем оба представления: копейки — новые, рубли-Double — легаси для отката версии.
            finance.saveSettings(
                fid,
                state.value.settings.copy(
                    tariffsKopecks = tariffsKopecks,
                    tariffs = tariffsKopecks.mapValues { it.value / 100.0 },
                    meters = meters,
                    monthlyBudgetKopecks = budgetKopecks,
                    monthlyBudget = budgetKopecks / 100.0,
                ),
            )
                .onSuccess { haptics.success(); ui.update { it.copy(tariffsOpen = false, message = "Настройки сохранены") } }
        }
    }

    /** Стоимость последнего периода по всем счётчикам — одной тратой «ЖКХ». */
    fun metersToExpense() {
        val s = state.value
        val cost = s.meterTypes.sumOf { t -> s.meterRows[t]?.firstOrNull()?.cost ?: 0L }
        if (cost <= 0) { ui.update { it.copy(message = "Нужно хотя бы два показания по счётчику, чтобы посчитать расход") }; return }
        newExpense(Expense(title = "Коммуналка по счётчикам", amount = cost / 100.0, amountKopecks = cost, paidByUid = uid, category = "ЖКХ", date = Dates.now()))
    }

    fun readingsText(): String = FinanceMath.readingsText(state.value.readings, state.value.meterTypes, state.value.month)

    // ---------------------------------------------------------------- PR-6: лимиты, pinned, диктовка, CSV

    fun openLimit(category: String) = ui.update { it.copy(limitCategory = category) }
    fun closeLimit() = ui.update { it.copy(limitCategory = null) }

    fun saveCategoryLimit(category: String, limitKopecks: Long) {
        val fid = familyId ?: return
        if (limitKopecks <= 0) {
            ui.update { it.copy(message = "Лимит должен быть больше нуля") }
            return
        }
        viewModelScope.launch {
            val st = state.value.settings
            finance.saveSettings(fid, st.copy(categoryLimits = st.categoryLimits + (category to limitKopecks / 100.0), categoryLimitsKopecks = st.categoryLimitsKopecks + (category to limitKopecks), updatedAt = Dates.now()))
                .fold(
                    onSuccess = { haptics.success(); ui.update { it.copy(limitCategory = null, message = "Лимит «$category» — ${FinanceMath.moneyK(limitKopecks)} в месяц") } },
                    onFailure = { err -> ui.update { it.copy(message = "Не сохранилось: ${err.message}") } },
                )
        }
    }

    fun removeCategoryLimit(category: String) {
        val fid = familyId ?: return
        viewModelScope.launch {
            val st = state.value.settings
            finance.saveSettings(fid, st.copy(categoryLimits = st.categoryLimits - category, categoryLimitsKopecks = st.categoryLimitsKopecks - category, updatedAt = Dates.now()))
                .onSuccess { ui.update { it.copy(limitCategory = null, message = "Лимит «$category» убран") } }
        }
    }

    // --- Ф2: лимиты подкатегорий (ключ «Родитель/Подкатегория»; нет ключа — лимита нет) ---

    fun openSubLimit(category: String, subcategory: String) = ui.update { it.copy(limitSub = category to subcategory) }
    fun closeSubLimit() = ui.update { it.copy(limitSub = null) }

    fun saveSubcategoryLimit(category: String, subcategory: String, limitKopecks: Long) {
        val fid = familyId ?: return
        if (limitKopecks <= 0) {
            ui.update { it.copy(message = "Лимит должен быть больше нуля") }
            return
        }
        val key = ExpenseCategories.subLimitKey(category, subcategory)
        viewModelScope.launch {
            val st = state.value.settings
            finance.saveSettings(fid, st.copy(subcategoryLimits = st.subcategoryLimits + (key to limitKopecks / 100.0), subcategoryLimitsKopecks = st.subcategoryLimitsKopecks + (key to limitKopecks), updatedAt = Dates.now()))
                .fold(
                    onSuccess = { haptics.success(); ui.update { it.copy(limitSub = null, message = "Лимит «$subcategory» — ${FinanceMath.moneyK(limitKopecks)} в месяц") } },
                    onFailure = { err -> ui.update { it.copy(message = "Не сохранилось: ${err.message}") } },
                )
        }
    }

    fun removeSubcategoryLimit(category: String, subcategory: String) {
        val fid = familyId ?: return
        val key = ExpenseCategories.subLimitKey(category, subcategory)
        viewModelScope.launch {
            val st = state.value.settings
            finance.saveSettings(fid, st.copy(subcategoryLimits = st.subcategoryLimits - key, subcategoryLimitsKopecks = st.subcategoryLimitsKopecks - key, updatedAt = Dates.now()))
                .onSuccess { ui.update { it.copy(limitSub = null, message = "Лимит «$subcategory» убран") } }
        }
    }

    /** Закрепить трата из редактора → строка «Быстрые траты» (один тап = запись). */
    fun pinExpense(e: Expense) {
        val fid = familyId ?: return
        val title = e.title.trim()
        if (title.isBlank() || e.amountK <= 0) {
            ui.update { it.copy(message = "Сначала заполните название и сумму") }
            return
        }
        val st = state.value.settings
        if (st.pinned.any { it.title.equals(title, true) && it.amountK == e.amountK }) {
            ui.update { it.copy(message = "«$title» уже закреплён") }
            return
        }
        val pinned = PinnedExpense(title = title, amount = e.amountK / 100.0, amountKopecks = e.amountK, category = e.category, subcategory = e.subcategory)
        viewModelScope.launch {
            finance.saveSettings(fid, st.copy(pinned = st.pinned + pinned, updatedAt = Dates.now()))
                .fold(
                    onSuccess = { haptics.success(); ui.update { it.copy(message = "📌 «$title» закреплён — появился над списком трат") } },
                    onFailure = { err -> ui.update { it.copy(message = "Не сохранилось: ${err.message}") } },
                )
        }
    }

    fun unpin(index: Int) {
        val fid = familyId ?: return
        val st = state.value.settings
        if (index !in st.pinned.indices) return
        val removed = st.pinned[index]
        viewModelScope.launch {
            finance.saveSettings(fid, st.copy(pinned = st.pinned.filterIndexed { i, _ -> i != index }, updatedAt = Dates.now()))
                .onSuccess { ui.update { it.copy(message = "«${removed.title}» откреплён") } }
        }
    }

    /** Один тап — записать закреплённую трату; undo-снекбар даёт откат. */
    fun quickAdd(p: PinnedExpense) {
        val fid = familyId ?: return
        val myUid = uid
        val now = Dates.now()
        val e = Expense(
            title = p.title,
            amount = p.amountK / 100.0,
            amountKopecks = p.amountK,
            category = p.category,
            subcategory = p.subcategory,
            date = now,
            paidByUid = myUid,
            createdByUid = myUid,
            createdAt = now,
            updatedAt = now,
        )
        viewModelScope.launch {
            finance.addExpense(fid, e).fold(
                onSuccess = { saved ->
                    haptics.success()
                    ui.update {
                        it.copy(
                            undoMessage = "Записано «${p.title}» ${FinanceMath.moneyExactK(p.amountK)}",
                            undoAction = { deleteExpense(saved, offerUndo = false) },
                        )
                    }
                },
                onFailure = { err -> ui.update { it.copy(message = "Не записалось: ${err.message}") } },
            )
        }
    }

    /** Показать сообщение из UI (например, ошибка микрофона диктовки). */
    fun notify(msg: String) = ui.update { it.copy(message = msg) }

    fun consumeUndo() = ui.update { it.copy(undoMessage = null, undoAction = null) }

    fun runUndo() {
        val action = state.value.undoAction
        consumeUndo()
        action?.invoke()
    }

    /**
     * «Умная» диктовка траты (PR-6): с ключом Gemini — структура (название/сумма/категория/дата).
     * Без ключа колбэк не вызывается — UI сразу подставляет [app.duo.home.core.ai.VoiceExpenseParser.plain].
     */
    fun polishExpenseVoice(raw: String, onResult: (app.duo.home.core.ai.VoiceExpenseParser.Structured) -> Unit) {
        viewModelScope.launch {
            val key = localState.geminiApiKey.first().trim()
            if (key.isEmpty()) return@launch
            val categories = ExpenseCategories.allWith(state.value.settings).map { it.name }
            val args = app.duo.home.core.ai.GeminiClient.callFunction(
                app.duo.home.core.ai.VoiceExpenseParser.prompt(raw, categories),
                app.duo.home.core.ai.VoiceExpenseParser.decl(),
                key,
            )
            val parsed = app.duo.home.core.ai.VoiceExpenseParser.parseArgs(args) ?: return@launch
            onResult(parsed)
        }
    }

    /** CSV текущего месяца (разделитель `;`, BOM) — для «Поделиться» из шапки. */
    fun csvText(): String {
        val s = state.value
        return app.duo.home.domain.usecase.CsvExport.expenses(s.days.flatMap { it.items }) { u -> s.name(u) }
    }
}
