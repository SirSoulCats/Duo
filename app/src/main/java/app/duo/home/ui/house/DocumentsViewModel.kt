package app.duo.home.ui.house

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.security.DuoBiometrics
import app.duo.home.core.util.ImageCompressor
import app.duo.home.data.model.DocumentCategories
import app.duo.home.data.model.FamilyDocument
import app.duo.home.data.model.Member
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.DocumentsRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

data class DocumentsUiState(
    val loading: Boolean = true,
    val me: Member? = null,
    val partner: Member? = null,
    val all: List<FamilyDocument> = emptyList(),
    val query: String = "",
    val category: String? = null,
    /** Отфильтрованные и сгруппированные по категории. */
    val groups: List<Pair<String, List<FamilyDocument>>> = emptyList(),
    val counts: Map<String, Int> = emptyMap(),
    val editing: FamilyDocument? = null,
    /** Сколько страниц сейчас сжимается (кнопки в редакторе заблокированы). */
    val compressing: Int = 0,
    /** Открытый просмотрщик: документ и индекс страницы. */
    val viewing: FamilyDocument? = null,
    val viewingPage: Int = 0,
    val message: String? = null,
    /** Документ, ждущий undo-снекбара после удаления (null — откат не предложен). */
    val undoDocument: FamilyDocument? = null,
    /** 🔒 Сейф: включён ли вход по биометрии (тумблер в шапке и в «Ещё → Безопасность»). */
    val lockEnabled: Boolean = false,
    /** Можно ли вообще защищать (на устройстве есть биометрия или блокировка экрана). */
    val lockAvailable: Boolean = false,
    /** Раздел разблокирован в этот визит (сбрасывается при выходе из раздела). */
    val unlocked: Boolean = false,
) {
    /** Показывать содержимое: сейф выключен, защищать нечем или уже подтвердили личность. */
    val accessGranted: Boolean get() = !lockEnabled || !lockAvailable || unlocked
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DocumentsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val documents: DocumentsRepository,
    private val haptics: DuoHaptics,
    private val localState: LocalStatePreferences,
) : ViewModel() {

    private val lockAvailable = DuoBiometrics.available(context)
    /** Тумблер по умолчанию включён, если на телефоне настроена биометрия / блокировка. */
    private val lockEnabled: Flow<Boolean> = localState.documentsLock.map { it ?: lockAvailable }

    private val me = userRepository.observeMe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)
    private fun <T> perFamily(empty: T, block: (String) -> Flow<T>) =
        me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(empty) else block(m!!.familyId) }

    private val members = perFamily(emptyList<Member>()) { familyRepository.observeMembers(it) }
    // B1: список/счётчики — lean без страниц; редактор и просмотрщик догружают полную запись.
    private val docs = perFamily(emptyList<FamilyDocument>()) { documents.observeDocumentsLight(it) }

    /** Редактируемый документ догружен полностью (со страницами)? Страховка save() от lean-подмены. */
    @Volatile private var editingFull = false
    private val ui = MutableStateFlow(DocumentsUiState())

    val state: StateFlow<DocumentsUiState> = combine(me, members, docs, ui, lockEnabled) { m, list, all, u, lock ->
        val filtered = filter(all, u.query, u.category)
        u.copy(
            lockEnabled = lock,
            lockAvailable = lockAvailable,
            loading = m == null,
            me = m,
            partner = list.firstOrNull { it.uid != m?.uid },
            all = all,
            groups = group(filtered),
            counts = all.groupingBy { it.category.ifBlank { DocumentCategories.PERSONAL } }.eachCount(),
            // B1: просмотрщик держит полную копию из fetchDocument; lean-список её не заменяет.
            viewing = u.viewing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DocumentsUiState())

    fun consumeMessage() = ui.update { it.copy(message = null) }

    // ---- 🔒 сейф ----

    /** Личность подтверждена (BiometricPrompt) — показываем документы до выхода из раздела. */
    fun unlock() { haptics.tap(); ui.update { it.copy(unlocked = true) } }

    /** Вышли из раздела — в следующий раз снова спросим отпечаток. */
    fun lock() = ui.update { it.copy(unlocked = false, viewing = null, editing = null) }

    fun setLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            localState.setDocumentsLock(enabled)
            ui.update { it.copy(unlocked = if (enabled) it.unlocked else true, message = if (enabled) "Документы открываются по отпечатку / Face Unlock" else "Биометрия для Документов выключена") }
        }
    }
    fun setQuery(q: String) = ui.update { it.copy(query = q.take(60)) }
    fun setCategory(c: String?) = ui.update { it.copy(category = if (it.category == c) null else c) }

    fun edit(doc: FamilyDocument?) {
        if (doc == null || doc.id.isBlank()) {
            editingFull = false
            ui.update {
                it.copy(editing = doc ?: FamilyDocument(category = it.category ?: DocumentCategories.PERSONAL, createdByUid = me.value?.uid.orEmpty()), viewing = null)
            }
            return
        }
        val m = me.value ?: return
        // B1: редактор стартует с полной копии (со страницами); lean из списка страницы бы стёр.
        viewModelScope.launch {
            val full = documents.fetchDocument(m.familyId, doc.id)
            editingFull = full != null
            ui.update { s -> if (s.editing?.id == doc.id || s.editing == null) s.copy(editing = full ?: doc, viewing = null) else s }
        }
    }
    fun closeEditor() = ui.update { it.copy(editing = null, compressing = 0) }
    fun updateEditing(transform: (FamilyDocument) -> FamilyDocument) = ui.update { s -> s.copy(editing = s.editing?.let(transform)) }

    fun view(doc: FamilyDocument?, page: Int = 0) {
        if (doc == null || doc.id.isBlank()) {
            ui.update { it.copy(viewing = doc, viewingPage = page) }
            return
        }
        val m = me.value
        if (m == null) {
            ui.update { it.copy(viewing = doc, viewingPage = page) }
            return
        }
        viewModelScope.launch {
            val full = documents.fetchDocument(m.familyId, doc.id)
            ui.update { it.copy(viewing = full ?: doc, viewingPage = page) }
        }
    }
    fun viewPage(page: Int) = ui.update { s -> s.copy(viewingPage = page.coerceIn(0, (s.viewing?.pagesBase64Webp?.size ?: 1) - 1)) }

    /** Страницы из камеры/галереи/файлов: сжатие в WebP ≤ 1024 px (q80) в фоне, добавляем к редактируемому документу. */
    fun addPages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        ui.update { it.copy(compressing = it.compressing + uris.size) }
        viewModelScope.launch {
            var added = 0
            uris.forEach { uri ->
                val encoded = withContext(Dispatchers.Default) {
                    ImageCompressor.loadBitmap(context, uri, maxSide = 2048)?.let { bmp ->
                        val b64 = ImageCompressor.toWebpBase64(bmp, PAGE_MAX_SIDE, PAGE_QUALITY)
                        bmp.recycle()
                        b64
                    }
                }
                ui.update { s ->
                    val cur = s.editing
                    if (encoded == null || cur == null) s.copy(compressing = (s.compressing - 1).coerceAtLeast(0))
                    else if (cur.pagesBase64Webp.size >= MAX_PAGES) s.copy(compressing = (s.compressing - 1).coerceAtLeast(0), message = "Не больше $MAX_PAGES страниц на документ")
                    else { added++; s.copy(editing = cur.copy(pagesBase64Webp = cur.pagesBase64Webp + encoded), compressing = (s.compressing - 1).coerceAtLeast(0)) }
                }
            }
            if (added > 0) haptics.tap()
        }
    }

    fun removePage(index: Int) = updateEditing { d -> d.copy(pagesBase64Webp = d.pagesBase64Webp.filterIndexed { i, _ -> i != index }) }

    fun save(doc: FamilyDocument) {
        val m = me.value ?: return
        if (doc.title.isBlank()) { ui.update { it.copy(message = "Дайте документу название") }; return }
        viewModelScope.launch {
            // B1-страховка: если редактор оказался на lean-копии (fetch не удался) и страниц нет,
            // а в Firestore они есть — не затираем страницы молча.
            val safeDoc = if (!editingFull && doc.id.isNotBlank() && doc.pagesBase64Webp.isEmpty()) {
                val cur = documents.fetchDocument(m.familyId, doc.id)
                if (cur != null && cur.pagesBase64Webp.isNotEmpty()) doc.copy(pagesBase64Webp = cur.pagesBase64Webp) else doc
            } else doc
            documents.save(m.familyId, safeDoc, m.uid).fold(
                onSuccess = { editingFull = false; haptics.success(); ui.update { it.copy(editing = null, message = "Сохранили «${doc.title.trim()}»") } },
                onFailure = { e -> ui.update { it.copy(message = "Не сохранилось: ${e.message}") } },
            )
        }
    }

    fun delete(doc: FamilyDocument) {
        val m = me.value ?: return
        viewModelScope.launch {
            // Полная копия для отката: лёгкие объекты ленты не содержат страниц.
            val full = documents.fetchDocument(m.familyId, doc.id) ?: doc
            documents.delete(m.familyId, doc.id).fold(
                onSuccess = { ui.update { it.copy(editing = null, viewing = null, undoDocument = full) } },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось удалить: ${e.message}") } },
            )
        }
    }

    /** Восстановить документ после удаления (undo-снекбар на экране документов). */
    fun restoreDocument() {
        val doc = state.value.undoDocument ?: return
        val m = me.value ?: return
        ui.update { it.copy(undoDocument = null) }
        viewModelScope.launch {
            documents.save(m.familyId, doc, m.uid).fold(
                onSuccess = { ui.update { it.copy(message = "Документ восстановлен") } },
                onFailure = { e -> ui.update { it.copy(message = "Не удалось восстановить: ${e.message}") } },
            )
        }
    }

    fun dismissUndoDocument() = ui.update { it.copy(undoDocument = null) }

    /** Номер скопирован — короткая вибрация и подсказка. */
    fun copied(what: String) {
        haptics.tap()
        ui.update { it.copy(message = "$what скопирован") }
    }

    companion object {
        const val PAGE_MAX_SIDE = 1024
        const val PAGE_QUALITY = 80
        /** Документ Firestore ≤ 1 МиБ; страница WebP 1024 px q80 ≈ 60–150 КБ. */
        const val MAX_PAGES = 6

        fun filter(all: List<FamilyDocument>, query: String, category: String?): List<FamilyDocument> {
            val q = query.trim().lowercase()
            return all.filter { d -> category == null || d.category.ifBlank { DocumentCategories.PERSONAL } == category }
                .filter { d -> q.isBlank() || d.title.lowercase().contains(q) || d.documentNumber.lowercase().contains(q) || d.notes.lowercase().contains(q) }
        }

        /** Группы в порядке категорий; внутри — скоро истекающие первыми, затем по названию. */
        fun group(list: List<FamilyDocument>): List<Pair<String, List<FamilyDocument>>> =
            list.groupBy { it.category.ifBlank { DocumentCategories.PERSONAL } }.entries
                .sortedBy { DocumentCategories.all.indexOf(it.key).let { i -> if (i < 0) 99 else i } }
                .map { (c, docs) -> c to docs.sortedWith(compareBy<FamilyDocument> { it.expiresOn ?: LocalDate.MAX }.thenBy { it.title.lowercase() }) }

        /** «истёк», «истекает через 12 дней», «до 12.03.2027». */
        fun expiryLabel(doc: FamilyDocument, today: LocalDate): String? {
            val d = doc.expiresOn ?: return null
            val days = ChronoUnit.DAYS.between(today, d)
            return when {
                days < 0 -> "истёк ${app.duo.home.core.util.Dates.human(doc.expiryDate)}"
                days == 0L -> "истекает сегодня"
                days <= 60 -> "истекает через $days ${HouseViewModel.plural(days.toInt(), "день", "дня", "дней")}"
                else -> "до ${app.duo.home.core.util.Dates.human(doc.expiryDate)}"
            }
        }

        /** Номер группами по 4 для читаемости: «1234 567890». Пробелы внутри не трогаем. */
        fun prettyNumber(n: String): String = if (n.contains(' ') || n.length <= 6) n else n.chunked(4).joinToString(" ")
    }
}
