package app.duo.home.quick

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.Dates
import app.duo.home.core.util.SmartClipboard
import app.duo.home.data.model.Member
import app.duo.home.data.model.PartnerStatus
import app.duo.home.data.model.Promocode
import app.duo.home.data.model.SavedLink
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingInput
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.Task
import app.duo.home.domain.repository.DashboardRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.ShoppingRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.domain.usecase.StatusUpdater
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class QuickUiState(
    val me: Member? = null,
    val partner: Member? = null,
    val myStatus: PartnerStatus? = null,
    val clipboard: SmartClipboard.Insight? = null,
    val clipboardEmpty: Boolean = false,
    /** Текст пришёл из «Поделиться → Duo» (ACTION_SEND), а не из буфера обмена. */
    val fromShare: Boolean = false,
    val busy: Boolean = false,
    /** Сообщение об итоге; после него окно закрывается. */
    val done: String? = null,
    val error: String? = null,
)

/** Логика окна быстрых действий: без тяжёлых подписок — одно чтение и одно действие. */
@HiltViewModel
class QuickActionViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val dashboard: DashboardRepository,
    private val shopping: ShoppingRepository,
    private val statusUpdater: StatusUpdater,
    private val haptics: DuoHaptics,
    private val localState: app.duo.home.data.preferences.LocalStatePreferences,
) : ViewModel() {

    private val ui = MutableStateFlow(QuickUiState())
    val state: StateFlow<QuickUiState> = ui

    init {
        viewModelScope.launch {
            val me = runCatching { userRepository.getMe() }.getOrNull()
            if (me == null || me.familyId.isBlank()) {
                ui.update { it.copy(error = "Сначала войдите в Duo и создайте пару") }
                return@launch
            }
            val members = runCatching { familyRepository.observeMembers(me.familyId).first() }.getOrDefault(emptyList())
            val partner = members.firstOrNull { it.uid != me.uid }
            val mine = runCatching { dashboard.observeStatuses(me.familyId).first().firstOrNull { it.uid == me.uid } }.getOrNull()
            ui.update { it.copy(me = me, partner = partner, myStatus = mine) }
        }
    }

    fun readClipboard() = analyzeText(SmartClipboard.readText(context), fromShare = false)

    /** Разобрать произвольный текст: буфер обмена или общий текст из «Поделиться → Duo». */
    fun analyzeText(text: String?, fromShare: Boolean = false) {
        val insight = SmartClipboard.analyze(text)
        ui.update { it.copy(clipboard = insight, clipboardEmpty = insight == null, fromShare = fromShare) }
    }

    fun setStatus(emoji: String, text: String, etaMinutes: Int? = null) = run("Статус обновлён: $emoji $text") { me, partner ->
        statusUpdater.set(me, partner, emoji, text, etaMinutes).map { }
    }

    fun addTask(title: String, forPartner: Boolean, today: Boolean) = run("Задача добавлена ✅") { me, partner ->
        val task = Task(
            title = title.trim(),
            assigneeUid = if (forPartner) partner?.uid.orEmpty() else me.uid,
            dueDate = if (today) LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() else null,
            createdByUid = me.uid,
        )
        dashboard.addTask(me.familyId, task)
    }

    fun addShopping(text: String) = run("В список покупок 🛒") { me, _ ->
        val parsed = ShoppingInput.parse(text)
        if (parsed.name.isBlank()) return@run Result.failure(IllegalArgumentException("Пустое название"))
        val category = ShoppingCatalog.guessDepartment(parsed.name)
        shopping.add(
            me.familyId,
            ShoppingItem(
                name = parsed.name,
                quantity = parsed.quantity,
                unit = parsed.unit,
                category = category,
                addedByUid = me.uid,
                // Ф11: срок отдела сразу в позиции.
                expiryDays = ShoppingCatalog.defaultExpiryDays(category),
            ),
        ).map { }
    }

    /** 🎤 Ф11 (§3.1): голосовой ввод покупок — сразу N позиций (Gemini при ключе, иначе plain). */
    fun addShoppingVoice(raw: String) {
        val me = ui.value.me ?: return
        if (ui.value.busy) return
        ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val key = localState.geminiApiKey.first().trim()
            val items = if (key.isNotEmpty()) {
                val args = app.duo.home.core.ai.GeminiClient.callFunction(
                    app.duo.home.core.ai.VoiceShoppingParser.prompt(raw),
                    app.duo.home.core.ai.VoiceShoppingParser.decl(),
                    key,
                )
                app.duo.home.core.ai.VoiceShoppingParser.parseArgs(args) ?: app.duo.home.core.ai.VoiceShoppingParser.plain(raw)
            } else {
                app.duo.home.core.ai.VoiceShoppingParser.plain(raw)
            }
            if (items.isEmpty()) {
                ui.update { it.copy(busy = false, error = "Не разобрал речь, попробуйте ещё") }
                return@launch
            }
            var added = 0
            for (pos in items) {
                val category = ShoppingCatalog.guessDepartment(pos.title)
                val days = pos.expiryDays ?: ShoppingCatalog.defaultExpiryDays(category)
                shopping.add(
                    me.familyId,
                    ShoppingItem(
                        name = pos.title,
                        quantity = pos.quantity,
                        unit = pos.unit,
                        category = category,
                        addedByUid = me.uid,
                        expiryDays = days,
                    ),
                ).onSuccess { added++ }
            }
            haptics.success()
            ui.update { it.copy(busy = false, done = "Добавлено покупок: $added 🛒") }
        }
    }

    fun saveLink(link: SmartClipboard.Insight.Link) = run("Ссылка сохранена 🔗") { me, _ ->
        dashboard.saveLink(me.familyId, SavedLink(url = link.url, category = link.category, title = link.host))
            .onSuccess { saved -> app.duo.home.core.ai.LinkSorter.refine(dashboard, localState, me.familyId, saved) }
            .map { }
    }

    /** Голосовой ввод задачи: без ключа — локальный [VoiceTaskParser.plain]; с ключом — Gemini, иначе plain. */
    fun polishVoice(raw: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val key = localState.geminiApiKey.first().trim()
            val ai = if (key.isNotEmpty()) {
                val args = app.duo.home.core.ai.GeminiClient.callFunction(
                    app.duo.home.core.ai.VoiceTaskParser.prompt(raw),
                    app.duo.home.core.ai.VoiceTaskParser.decl(),
                    key,
                )
                app.duo.home.core.ai.VoiceTaskParser.parseArgs(args)
            } else null
            val parsed = ai ?: app.duo.home.core.ai.VoiceTaskParser.plain(raw)
            onResult(parsed.title.take(140))
        }
    }

    /** Ошибка голосового ввода — показываем в шторке. */
    fun showVoiceError(message: String) {
        ui.update { it.copy(error = message) }
    }

    fun savePromo(promo: SmartClipboard.Insight.Promo, shop: String) = run("Промокод сохранён 🎟️") { me, _ ->
        dashboard.savePromocode(
            me.familyId,
            Promocode(
                shop = shop.trim().ifBlank { promo.shop.ifBlank { "Магазин" } },
                code = promo.code.uppercase(),
                discount = promo.discount,
                expiresAt = promo.expiresAt,
                sourcePackage = "tile",
                createdAt = Dates.now(),
            ),
        )
    }

    fun saveAsTask(text: String) = addTask(text.take(120), forPartner = false, today = false)

    private fun run(success: String, block: suspend (Member, Member?) -> Result<Unit>) {
        val me = ui.value.me ?: return
        if (ui.value.busy) return
        ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            block(me, ui.value.partner).fold(
                onSuccess = { haptics.success(); ui.update { it.copy(busy = false, done = success) } },
                onFailure = { e -> ui.update { it.copy(busy = false, error = e.message ?: "Не получилось") } },
            )
        }
    }
}
