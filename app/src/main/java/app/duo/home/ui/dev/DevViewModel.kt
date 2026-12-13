package app.duo.home.ui.dev

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.security.FamilyCrypto
import app.duo.home.core.util.BuildInfo
import app.duo.home.core.util.CrashReporter
import app.duo.home.core.util.DevResetGuard
import app.duo.home.data.maintenance.FamilyDataSanitizer
import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.notifications.DuoNotifier
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Состояние шифрования семьи для карточки диагностики. */
enum class CryptoStatus(val label: String) {
    CHECKING("Проверяем…"),
    ACTIVE("Активно"),
    NO_FAMILY("Нет семьи — шифровать нечего"),
    NO_SECRET("Нет секрета пары — ждём синхронизации"),
}

data class DevUiState(
    val me: Member? = null,
    val family: Family? = null,
    val members: List<Member> = emptyList(),
    val deviceId: String = "",
    val lastCrash: String? = null,
    val crypto: CryptoStatus = CryptoStatus.CHECKING,
    val purging: Boolean = false,
    val lastPurge: FamilyDataSanitizer.Report? = null,
    val message: String? = null,
) {
    val partner: Member? get() = members.firstOrNull { it.uid != me?.uid }
}

/**
 * «Разработчику» (0.8.2.1): диагностика без тестовых аккаунтов — санитайзер базы, пересинхронизация кэша,
 * статус шифрования, проверка каналов уведомлений, сброс, информация о сборке и последний сбой.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DevViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: AuthRepository,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val notifier: DuoNotifier,
    private val sanitizer: FamilyDataSanitizer,
    private val crypto: FamilyCrypto,
) : ViewModel() {

    private val _state = MutableStateFlow(DevUiState(lastCrash = CrashReporter.pending(context)))
    val state: StateFlow<DevUiState> = _state

    init {
        viewModelScope.launch { _state.update { it.copy(deviceId = userRepository.currentDeviceId()) } }
        viewModelScope.launch {
            val me = userRepository.observeMe()
            val family = me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(null) else familyRepository.observeFamily(m!!.familyId) }
            val members = me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else familyRepository.observeMembers(m!!.familyId) }
            combine(me, family, members) { m, f, list -> Triple(m, f, list) }.collect { (m, f, list) ->
                _state.update { it.copy(me = m, family = f, members = list) }
                refreshCrypto(m?.familyId.orEmpty())
            }
        }
    }

    private suspend fun refreshCrypto(familyId: String) {
        val status = when {
            familyId.isBlank() -> CryptoStatus.NO_FAMILY
            crypto.keyFor(familyId) != null -> CryptoStatus.ACTIVE
            else -> CryptoStatus.NO_SECRET
        }
        _state.update { it.copy(crypto = status) }
    }

    /** 🧹 Санитайзер: демо-мусор, фантомные профили и осиротевшие ссылки. */
    fun purgeDemoData() {
        val fid = _state.value.me?.familyId.orEmpty()
        if (fid.isBlank()) { _state.update { it.copy(message = "Сначала нужно создать или найти семью") }; return }
        if (_state.value.purging) return
        _state.update { it.copy(purging = true) }
        viewModelScope.launch {
            sanitizer.purgeLegacyAliceAndDemoData(fid).fold(
                onSuccess = { r -> _state.update { it.copy(purging = false, lastPurge = r, message = "🧹 ${r.summary()}") } },
                onFailure = { e -> _state.update { it.copy(purging = false, message = "Не удалось проверить базу: ${e.message ?: "нет сети"}") } },
            )
        }
    }

    /** 🔄 Очистить офлайн-кэш Firestore и перезапуститься — данные подтянутся с сервера заново. */
    fun resyncFromServer() = DevResetGuard.scheduleCacheClearAndRestart(context)

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }

    /** Простое тестовое уведомление в выбранный канал (проверка разрешений, звука, стиля Nothing/Cozy). */
    fun showTestNotification(channelId: String) {
        val partnerName = _state.value.partner?.let { it.customNicknameByPartner.ifBlank { it.displayName } }?.ifBlank { null } ?: "Партнёр"
        val title = when (channelId) {
            DuoNotificationChannels.NUDGE_URGENT -> "$partnerName подпихивает 👉"
            DuoNotificationChannels.POKE -> "$partnerName 📱 Возьми телефон"
            DuoNotificationChannels.POKE_LOVE -> "$partnerName 💛 Скучаю"
            DuoNotificationChannels.ETA_HOME -> "$partnerName едет домой 🚗"
            DuoNotificationChannels.PARCEL_READY -> "Посылка готова к выдаче 📦"
            DuoNotificationChannels.TIMERS -> "Таймер: паста готова 🍝"
            DuoNotificationChannels.PAYMENTS -> "Завтра: Интернет 🧾"
            DuoNotificationChannels.HOUSE -> "🛡 Гарантия на холодильник — через 14 дней"
            else -> "Привет от Duo 💛"
        }
        notifier.show(id = 9_000 + channelId.hashCode().mod(1000), channelId = channelId, title = title, text = "Тестовое уведомление — так оно будет выглядеть по-настоящему.")
        _state.update { it.copy(message = "Отправлено. Если не пришло — проверьте «Разрешения и фон → Уведомления».") }
    }

    fun resetAndRestart() = DevResetGuard.scheduleResetAndRestart(context)

    fun clearCrash() {
        CrashReporter.clear(context)
        _state.update { it.copy(lastCrash = null) }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun infoText(): String {
        val s = _state.value
        return buildString {
            appendLine(BuildInfo.summary)
            appendLine("Сброс при новой сборке: ${if (DevResetGuard.ENABLED) "включён (${DevResetGuard.buildId})" else "выключен"}")
            appendLine("Устройство: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("deviceId: ${s.deviceId}")
            appendLine("uid: ${s.me?.uid.orEmpty()}  email: ${s.me?.email.orEmpty()}")
            appendLine("familyId: ${s.me?.familyId.orEmpty()}  код: ${s.family?.inviteCode.orEmpty()}  участников: ${s.family?.memberCount ?: 0}")
            appendLine("Шифрование: AES-256-GCM — ${s.crypto.label}")
            append("Участники: ${s.members.joinToString { "${it.displayName} (${it.uid.take(8)})" }}")
        }
    }
}
