package app.duo.home.ui.house

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Family
import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.MaintenanceItem
import app.duo.home.data.model.Member
import app.duo.home.data.model.WikiArticle
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.HouseRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.ui.home.DashboardViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

enum class HouseTab(val title: String) { WIKI("Вики"), MAINTENANCE("ТО дома"), DATES("Даты") }

/** Вкладки «кому относится» статьи вики (замечание 23.12): общие / мои / партнёра. */
enum class WikiOwnerFilter { COMMON, MINE, PARTNER }

/** Разделы семейной вики (чипы в редакторе и группировка в списке). */
object WikiCategories {
    const val ABOUT = "О нас"
    const val SIZES = "Размеры"
    const val HOME = "Дом"
    const val DOCS = "Документы"
    const val PETS = "Питомцы"
    const val HEALTH = "Здоровье"
    const val OTHER = "Разное"
    val all = listOf(ABOUT, SIZES, HOME, DOCS, PETS, HEALTH, OTHER)

    fun emoji(category: String): String = when (category) {
        ABOUT -> "💞"; SIZES -> "📏"; HOME -> "🏠"; DOCS -> "📄"; PETS -> "🐾"; HEALTH -> "🩺"; else -> "📝"
    }

    /** Подсказки, с чего начать вики (название → раздел). */
    val starters: List<Pair<String, String>> = listOf(
        "Размеры одежды и обуви" to SIZES, "Wi-Fi дома" to HOME, "Адрес и домофон" to HOME, "Где что лежит" to HOME,
        "Любимые цветы и сладости" to ABOUT, "Аллергии" to HEALTH, "Группа крови и полис" to HEALTH, "Паспорта и СНИЛС" to DOCS,
        "Номера счётчиков" to HOME, "Ветклиника и прививки" to PETS, "Контакты УК и сантехника" to HOME, "Идеи подарков" to ABOUT,
    )
}

/** Виды важных дат для «Радара». */
enum class DateKind(val id: String, val title: String, val emoji: String) {
    BIRTHDAY("birthday", "День рождения", "🎂"),
    ANNIVERSARY("anniversary", "Годовщина", "💞"),
    HOLIDAY("holiday", "Праздник", "🎉"),
    COUNTDOWN("countdown", "Отсчёт", "⏳"),
    DOCUMENT("document", "Документ / срок", "📄"),
    OTHER("other", "Другое", "📌");

    companion object {
        fun of(id: String?): DateKind = entries.firstOrNull { it.id == id } ?: OTHER
    }
}

/** Заготовки ТО дома: название → интервал в днях. */
object MaintenancePresets {
    val all: List<Pair<String, Int>> = listOf(
        "Фильтр для воды (кувшин)" to 30, "Фильтр под мойкой" to 180, "Фильтр вытяжки" to 90, "Фильтр пылесоса" to 90,
        "Чистка стиральной машины" to 60, "Чистка посудомойки" to 30, "Разморозить холодильник" to 180, "Очистить чайник от накипи" to 30,
        "Помыть окна" to 180, "Постирать шторы" to 180, "Перевернуть матрас" to 90, "Сменить зубные щётки" to 90,
        "Проверить аптечку (сроки)" to 180, "Сменить батарейки в датчике дыма" to 365, "Передать показания счётчиков" to 30, "Полить цветы" to 7,
        "Протереть пыль на шкафах" to 30, "Почистить сливы" to 90, "Смазать петли" to 365, "Техобслуживание машины" to 365,
    )
}

data class MaintenanceRow(val item: MaintenanceItem, val daysLeft: Long?) {
    val overdue: Boolean get() = daysLeft != null && daysLeft < 0
    val dueSoon: Boolean get() = daysLeft != null && daysLeft in 0..7
}

data class DateRow(val date: ImportantDate, val next: LocalDate?, val daysLeft: Long?, val years: Int?) {
    val kind: DateKind get() = DateKind.of(date.kind)
}

data class HouseUiState(
    val loading: Boolean = true,
    val me: Member? = null,
    val partner: Member? = null,
    val family: Family? = null,
    val tab: HouseTab = HouseTab.WIKI,
    // --- вики ---
    val wikiQuery: String = "",
    val wikiCategory: String? = null,
    /** Вкладка «кому относится»: null — все (замечание 23.12). */
    val wikiOwner: WikiOwnerFilter? = null,
    val wiki: List<WikiArticle> = emptyList(),
    val wikiCounts: Map<String, Int> = emptyMap(),
    val editingWiki: WikiArticle? = null,
    val openWiki: WikiArticle? = null,
    // --- ТО дома ---
    val maintenance: List<MaintenanceRow> = emptyList(),
    val overdueCount: Int = 0,
    val editingMaintenance: MaintenanceItem? = null,
    /** У12 фаза 4: карточка просмотра дела по дому (тап по строке → просмотр → «Редактировать»). */
    val viewingMaintenance: MaintenanceItem? = null,
    // --- даты ---
    val dates: List<DateRow> = emptyList(),
    val soonDatesCount: Int = 0,
    val editingDate: ImportantDate? = null,
    /** У12 фаза 4: карточка просмотра важной даты (тап по строке → просмотр → «Редактировать»). */
    val viewingDate: ImportantDate? = null,
    val message: String? = null,
    /** Undo-снекбар (P1-5): «Удалено · Отменить». */
    val undoMessage: String? = null,
    val undoAction: (() -> Unit)? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HouseViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val house: HouseRepository,
    private val haptics: DuoHaptics,
) : ViewModel() {

    private val me = userRepository.observeMe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    private fun <T> perFamily(empty: T, block: (String) -> Flow<T>) =
        me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(empty) else block(m!!.familyId) }

    private val family = perFamily<Family?>(null) { familyRepository.observeFamily(it) }
    private val members = perFamily(emptyList<Member>()) { familyRepository.observeMembers(it) }
    private val wiki = perFamily(emptyList<WikiArticle>()) { house.observeWiki(it) }
    private val maintenance = perFamily(emptyList<MaintenanceItem>()) { house.observeMaintenance(it) }
    private val dates = perFamily(emptyList<ImportantDate>()) { house.observeDates(it) }
    private val ui = MutableStateFlow(HouseUiState())

    val state: StateFlow<HouseUiState> = combine(
        combine(me, members, family) { m, list, f -> Triple(m, list, f) },
        wiki, maintenance, dates, ui,
    ) { (m, list, f), w, mt, d, u ->
        val today = LocalDate.now()
        val rows = maintenanceRows(mt, today)
        val dateRows = dateRows(d, today)
        u.copy(
            loading = m == null,
            me = m,
            partner = list.firstOrNull { it.uid != m?.uid },
            family = f,
            wiki = filterWiki(w, u.wikiQuery, u.wikiCategory, u.wikiOwner, m?.uid, list.firstOrNull { it.uid != m?.uid }?.uid),
            wikiCounts = w.groupingBy { it.category.ifBlank { WikiCategories.OTHER } }.eachCount(),
            maintenance = rows,
            overdueCount = rows.count { it.overdue || it.daysLeft == 0L },
            dates = dateRows,
            soonDatesCount = dateRows.count { (it.daysLeft ?: Long.MAX_VALUE) <= 7 },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HouseUiState())

    fun setTab(tab: HouseTab) = ui.update { it.copy(tab = tab) }
    fun consumeMessage() = ui.update { it.copy(message = null) }

    fun consumeUndo() = ui.update { it.copy(undoMessage = null, undoAction = null) }
    private fun fail(prefix: String, e: Throwable) = ui.update { it.copy(message = "$prefix: ${e.message}") }

    // ---------------- Вики ----------------

    fun setWikiQuery(q: String) = ui.update { it.copy(wikiQuery = q.take(60)) }
    fun setWikiCategory(c: String?) = ui.update { it.copy(wikiCategory = if (it.wikiCategory == c) null else c) }
    fun setWikiOwner(f: WikiOwnerFilter) = ui.update { it.copy(wikiOwner = if (it.wikiOwner == f) null else f) }
    fun openWiki(a: WikiArticle?) = ui.update { it.copy(openWiki = a) }
    fun editWiki(a: WikiArticle?) = ui.update { it.copy(editingWiki = a ?: WikiArticle(category = it.wikiCategory ?: WikiCategories.OTHER), openWiki = null) }
    fun newWikiFromStarter(title: String, category: String) = ui.update { it.copy(editingWiki = WikiArticle(title = title, category = category)) }
    fun closeWikiEditor() = ui.update { it.copy(editingWiki = null) }

    fun saveWiki(a: WikiArticle) {
        val m = me.value ?: return
        if (a.title.isBlank()) return
        viewModelScope.launch {
            house.saveWiki(m.familyId, a.copy(title = a.title.trim(), content = a.content.trim(), category = a.category.ifBlank { WikiCategories.OTHER }), m.uid).fold(
                onSuccess = { saved -> haptics.tap(); ui.update { it.copy(editingWiki = null, openWiki = saved, message = "Сохранено") } },
                onFailure = { e -> fail("Не удалось сохранить", e) },
            )
        }
    }

    fun deleteWiki(a: WikiArticle) {
        val m = me.value ?: return
        viewModelScope.launch {
            house.deleteWiki(m.familyId, a.id).fold(
                onSuccess = {
                    // Undo (P1-5): откат через повторное сохранение статьи.
                    ui.update {
                        it.copy(
                            editingWiki = null,
                            openWiki = null,
                            undoMessage = "Статья удалена",
                            undoAction = { saveWiki(a) },
                        )
                    }
                },
                onFailure = { e -> fail("Не удалось удалить", e) },
            )
        }
    }

    // ---------------- ТО дома ----------------

    fun editMaintenance(item: MaintenanceItem?) = ui.update { it.copy(editingMaintenance = item ?: MaintenanceItem()) }

    /** У12 фаза 4: просмотр дела по дому; «Редактировать» — в редактор, просмотр закрыт (после правок — в список). */
    fun openMaintenanceView(item: MaintenanceItem?) = ui.update { it.copy(viewingMaintenance = item) }
    fun editMaintenanceFromView(item: MaintenanceItem) = ui.update { it.copy(viewingMaintenance = null, editingMaintenance = item) }
    fun newMaintenanceFromPreset(title: String, days: Int) = ui.update { it.copy(editingMaintenance = MaintenanceItem(title = title, intervalDays = days)) }
    fun closeMaintenanceEditor() = ui.update { it.copy(editingMaintenance = null) }

    fun saveMaintenance(item: MaintenanceItem) {
        val m = me.value ?: return
        if (item.title.isBlank()) return
        viewModelScope.launch {
            house.saveMaintenance(m.familyId, item.copy(title = item.title.trim(), note = item.note.trim()), m.uid).fold(
                onSuccess = { haptics.tap(); ui.update { it.copy(editingMaintenance = null, message = if (item.id.isBlank()) "Добавили в ТО дома" else "Сохранено") } },
                onFailure = { e -> fail("Не удалось сохранить", e) },
            )
        }
    }

    fun markMaintenanceDone(item: MaintenanceItem) {
        val m = me.value ?: return
        viewModelScope.launch {
            house.markMaintenanceDone(m.familyId, item).fold(
                onSuccess = {
                    haptics.success()
                    val next = LocalDate.now().plusDays(item.intervalDays.coerceAtLeast(1).toLong())
                    ui.update { it.copy(message = "«${item.title}» — сделано. Следующий раз ${Dates.human(Dates.toIso(next))}") }
                },
                onFailure = { e -> fail("Не вышло", e) },
            )
        }
    }

    fun deleteMaintenance(item: MaintenanceItem) {
        val m = me.value ?: return
        viewModelScope.launch {
            house.deleteMaintenance(m.familyId, item.id).fold(
                onSuccess = {
                    // Undo (P1-5): откат через повторное сохранение дела.
                    ui.update {
                        it.copy(
                            editingMaintenance = null,
                            undoMessage = "Удалено",
                            undoAction = { saveMaintenance(item) },
                        )
                    }
                },
                onFailure = { e -> fail("Не удалось удалить", e) },
            )
        }
    }

    // ---------------- Даты ----------------

    fun editDate(d: ImportantDate?) = ui.update { it.copy(editingDate = d ?: ImportantDate(date = Dates.toIso(LocalDate.now()))) }
    fun closeDateEditor() = ui.update { it.copy(editingDate = null) }

    /** У12 фаза 4: просмотр важной даты; «Редактировать» — в редактор, просмотр закрыт (после правок — в список). */
    fun openDateView(d: ImportantDate?) = ui.update { it.copy(viewingDate = d) }
    fun editDateFromView(d: ImportantDate) = ui.update { it.copy(viewingDate = null, editingDate = d) }

    fun saveDate(d: ImportantDate) {
        val m = me.value ?: return
        if (d.title.isBlank() || Dates.fromIso(d.date) == null) return
        viewModelScope.launch {
            house.saveDate(m.familyId, d.copy(title = d.title.trim(), note = d.note.trim()), m.uid).fold(
                onSuccess = { haptics.tap(); ui.update { it.copy(editingDate = null, message = if (d.id.isBlank()) "Дата добавлена" else "Сохранено") } },
                onFailure = { e -> fail("Не удалось сохранить", e) },
            )
        }
    }

    fun deleteDate(d: ImportantDate) {
        val m = me.value ?: return
        viewModelScope.launch {
            house.deleteDate(m.familyId, d.id).fold(
                onSuccess = {
                    // Undo (P1-5): откат через повторное сохранение даты.
                    ui.update {
                        it.copy(
                            editingDate = null,
                            undoMessage = "Дата удалена",
                            undoAction = { saveDate(d) },
                        )
                    }
                },
                onFailure = { e -> fail("Не удалось удалить", e) },
            )
        }
    }

    companion object {
        /** Поиск по названию, разделу и тексту; фильтры по разделу и по принадлежности.
         *  Разделы «Дом» и «Питомцы» из вики исключены (замечание 23.12) — они живут
         *  в отдельных экранах; статьи тех разделов показываются там. */
        fun filterWiki(
            all: List<WikiArticle>,
            query: String,
            category: String?,
            owner: WikiOwnerFilter? = null,
            myUid: String? = null,
            partnerUid: String? = null,
        ): List<WikiArticle> {
            val q = query.trim().lowercase()
            return all
                .filter { it.category != WikiCategories.HOME && it.category != WikiCategories.PETS }
                .filter { category == null || it.category.ifBlank { WikiCategories.OTHER } == category }
                .filter {
                    when (owner) {
                        null -> true
                        WikiOwnerFilter.COMMON -> it.ownerUid.isBlank()
                        WikiOwnerFilter.MINE -> myUid != null && it.ownerUid == myUid
                        WikiOwnerFilter.PARTNER -> partnerUid != null && it.ownerUid == partnerUid
                    }
                }
                .filter { q.isBlank() || it.title.lowercase().contains(q) || it.content.lowercase().contains(q) || it.category.lowercase().contains(q) }
                .sortedWith(compareBy<WikiArticle> { WikiCategories.all.indexOf(it.category.ifBlank { WikiCategories.OTHER }).let { i -> if (i < 0) 99 else i } }.thenByDescending { it.updatedAt })
        }

        /** Просроченные и ближайшие — первыми. */
        fun maintenanceRows(items: List<MaintenanceItem>, today: LocalDate): List<MaintenanceRow> =
            items.map { MaintenanceRow(it, it.nextDueOn?.let { d -> ChronoUnit.DAYS.between(today, d) }) }
                .sortedWith(compareBy<MaintenanceRow> { it.daysLeft ?: Long.MAX_VALUE }.thenBy { it.item.title.lowercase() })

        /** Ближайшее наступление каждой даты (ежегодные — в этом или следующем году), прошедшие разовые — в конце. */
        fun dateRows(dates: List<ImportantDate>, today: LocalDate): List<DateRow> =
            dates.map { d ->
                val base = Dates.fromIso(d.date)
                val next = base?.let { DashboardViewModel.nextOccurrence(today, it, d.repeatYearly) }
                val days = next?.let { ChronoUnit.DAYS.between(today, it) }
                val years = if (base != null && next != null && d.repeatYearly && next.year > base.year) next.year - base.year else null
                DateRow(d, next, days, years)
            }.sortedWith(compareBy<DateRow> { it.daysLeft ?: Long.MAX_VALUE }.thenBy { it.date.title.lowercase() })

        /** «сегодня», «завтра», «через 5 дней», «просрочено на 3 дня», «прошло». */
        fun daysLabel(days: Long?): String = when {
            days == null -> "без даты"
            days < -1 -> "просрочено на ${-days} ${plural((-days).toInt(), "день", "дня", "дней")}"
            days == -1L -> "просрочено на 1 день"
            days == 0L -> "сегодня"
            days == 1L -> "завтра"
            else -> "через $days ${plural(days.toInt(), "день", "дня", "дней")}"
        }

        fun intervalLabel(days: Int): String = when {
            days % 365 == 0 -> "раз в ${if (days == 365) "год" else "${days / 365} ${plural(days / 365, "год", "года", "лет")}"}"
            days % 30 == 0 -> "раз в ${if (days == 30) "месяц" else "${days / 30} ${plural(days / 30, "месяц", "месяца", "месяцев")}"}"
            days % 7 == 0 -> "раз в ${if (days == 7) "неделю" else "${days / 7} ${plural(days / 7, "неделю", "недели", "недель")}"}"
            else -> "раз в $days ${plural(days, "день", "дня", "дней")}"
        }

        fun plural(n: Int, one: String, few: String, many: String): String {
            val n10 = n % 10
            val n100 = n % 100
            return when {
                n10 == 1 && n100 != 11 -> one
                n10 in 2..4 && n100 !in 12..14 -> few
                else -> many
            }
        }
    }
}
