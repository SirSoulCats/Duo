package app.duo.home.ui.dev

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.util.BuildInfo
import app.duo.home.core.util.CrashReporter
import app.duo.home.core.util.DevResetGuard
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
            append("Участники: ${s.members.joinToString { "${it.displayName} (${it.uid.take(8)})" }}")
        }
    }
}
