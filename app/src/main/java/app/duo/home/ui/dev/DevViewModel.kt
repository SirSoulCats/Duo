package app.duo.home.ui.dev

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.util.BuildInfo
import app.duo.home.core.util.CrashReporter
import app.duo.home.core.util.DevResetGuard
import app.duo.home.data.dev.DevFakePartner
import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import app.duo.home.data.preferences.DevModePreferences
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DevUiState(
    val dev: DevModePreferences.State = DevModePreferences.State(),
    val me: Member? = null,
    val family: Family? = null,
    val members: List<Member> = emptyList(),
    val deviceId: String = "",
    val lastCrash: String? = null,
    val nicknameDraft: String = "",
    val message: String? = null,
) {
    val hasRealPartner: Boolean get() = members.any { it.uid != me?.uid && it.uid != app.duo.home.data.dev.DevFakePartner.UID }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DevViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val devPrefs: DevModePreferences,
    private val auth: AuthRepository,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val tasks: app.duo.home.domain.repository.TaskRepository,
    private val notifier: app.duo.home.notifications.DuoNotifier,
) : ViewModel() {

    private val _state = MutableStateFlow(DevUiState(lastCrash = CrashReporter.pending(context)))
    val state: StateFlow<DevUiState> = _state
    private var draftInitialized = false

    init {
        viewModelScope.launch { _state.update { it.copy(deviceId = userRepository.currentDeviceId()) } }
        viewModelScope.launch {
            val me = userRepository.observeMe()
            val family = me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(null) else familyRepository.observeFamily(m!!.familyId) }
            val members = me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else familyRepository.observeMembers(m!!.familyId) }
            combine(me, family, members, devPrefs.state) { m, f, list, d -> DevUiState(dev = d, me = m, family = f, members = list) }
                .collect { fresh ->
                    _state.update { s ->
                        val draft = if (!draftInitialized) { draftInitialized = true; fresh.dev.myNicknameFromFake } else s.nicknameDraft
                        s.copy(dev = fresh.dev, me = fresh.me, family = fresh.family, members = fresh.members, nicknameDraft = draft)
                    }
                }
        }
    }

    fun setFakePartner(enabled: Boolean) {
        viewModelScope.launch {
            devPrefs.setFakePartner(enabled)
            _state.update { it.copy(message = if (enabled) "Тестовая половинка добавлена — загляните на главный экран" else "Тестовая половинка выключена") }
        }
    }

    fun onNicknameDraft(v: String) = _state.update { it.copy(nicknameDraft = v.take(30)) }
    fun saveMyNickname() {
        viewModelScope.launch {
            devPrefs.setMyNicknameFromFake(_state.value.nicknameDraft)
            _state.update { it.copy(message = "Готово: теперь она называет вас «${it.nicknameDraft.trim()}»") }
        }
    }

    fun signOut() = auth.signOut()

    /**
     * Тест «Подпихнуть» в свою сторону: создаём задачу на меня (если её ещё нет) и «подпихиваем» её
     * от имени тестовой половинки — NudgeWatcher покажет уведомление ровно так, как от настоящего партнёра.
     */
    fun nudgeMeFromFakePartner() {
        val s = _state.value
        val me = s.me ?: return
        if (me.familyId.isBlank()) return
        viewModelScope.launch {
            val existing = tasks.observeTasks(me.familyId).first().firstOrNull { !it.done && it.title == TEST_TASK_TITLE }
            val task = existing ?: tasks.add(
                me.familyId,
                app.duo.home.data.model.Task(
                    title = TEST_TASK_TITLE,
                    notes = "Тестовая задача из «Разработчику». Можно смело выполнить или удалить.",
                    assigneeUid = me.uid,
                    dueDate = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    priority = 2,
                    tags = listOf("тест"),
                    createdByUid = DevFakePartner.UID,
                ),
            ).getOrElse { e -> _state.update { it.copy(message = "Не удалось создать задачу: ${e.message}") }; return@launch }
            tasks.nudge(me.familyId, task.id, DevFakePartner.UID).fold(
                onSuccess = { _state.update { it.copy(message = "${DevFakePartner.NAME} подпихнула вас — уведомление сейчас придёт 👉 (задача «$TEST_TASK_TITLE» во вкладке «Задачи»)") } },
                onFailure = { e -> _state.update { it.copy(message = "Не вышло: ${e.message}") } },
            )
        }
    }

    /** Простое тестовое уведомление в выбранный канал (проверка разрешений, звука, стиля Nothing/Cozy). */
    fun showTestNotification(channelId: String) {
        val title = when (channelId) {
            app.duo.home.notifications.DuoNotificationChannels.NUDGE_URGENT -> "${DevFakePartner.NAME} подпихивает 👉"
            app.duo.home.notifications.DuoNotificationChannels.POKE -> "${DevFakePartner.NAME} 📱 Возьми телефон"
            app.duo.home.notifications.DuoNotificationChannels.POKE_LOVE -> "${DevFakePartner.NAME} 💛 Скучаю"
            app.duo.home.notifications.DuoNotificationChannels.ETA_HOME -> "${DevFakePartner.NAME} едет домой 🚗"
            app.duo.home.notifications.DuoNotificationChannels.PARCEL_READY -> "Посылка готова к выдаче 📦"
            app.duo.home.notifications.DuoNotificationChannels.TIMERS -> "Таймер: паста готова 🍝"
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

    companion object {
        const val TEST_TASK_TITLE = "Тест: подпихни меня"
    }

    fun infoText(): String {
        val s = _state.value
        return buildString {
            appendLine(BuildInfo.summary)
            appendLine("Сброс при новой сборке: ${if (DevResetGuard.ENABLED) "включён (${DevResetGuard.buildId})" else "выключен"}")
            appendLine("Устройство: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("deviceId: ${s.deviceId}")
            appendLine("uid: ${s.me?.uid.orEmpty()}  email: ${s.me?.email.orEmpty()}")
            appendLine("familyId: ${s.me?.familyId.orEmpty()}  код: ${s.family?.inviteCode.orEmpty()}  участников: ${s.family?.memberCount ?: 0}")
            append("Участники: ${s.members.joinToString { "${it.displayName} (${it.uid.take(8)})" }}")
        }
    }
}
