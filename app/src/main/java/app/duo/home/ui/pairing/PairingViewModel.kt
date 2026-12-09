package app.duo.home.ui.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.InviteCodes
import app.duo.home.data.model.Member
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.OpenFamily
import app.duo.home.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PairingUiState(
    val me: Member? = null,
    val discovering: Boolean = true,
    val openFamilies: List<OpenFamily> = emptyList(),
    val discoveryError: String? = null,
    val codeInput: String = "",
    val familyName: String = "Наш дом",
    val busy: Boolean = false,
    val error: String? = null,
) {
    val canJoinByCode: Boolean get() = InviteCodes.isValidCode(codeInput) && !busy
}

/** Шаг 3 онбординга: создать дом или присоединиться (авто-поиск / QR / 4-значный код). */
@HiltViewModel
class PairingViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val haptics: DuoHaptics,
) : ViewModel() {

    private val _state = MutableStateFlow(PairingUiState())
    val state: StateFlow<PairingUiState> = _state

    init {
        viewModelScope.launch { userRepository.observeMe().collect { me -> _state.update { it.copy(me = me) } } }
        discover()
    }

    fun discover() {
        val uid = auth.currentUid ?: return
        _state.update { it.copy(discovering = true, discoveryError = null) }
        viewModelScope.launch {
            familyRepository.discoverOpenFamilies(uid).fold(
                onSuccess = { list -> _state.update { it.copy(discovering = false, openFamilies = list) } },
                onFailure = { e -> _state.update { it.copy(discovering = false, discoveryError = e.message) } },
            )
        }
    }

    fun onCodeInput(v: String) = _state.update { it.copy(codeInput = v.filter(Char::isDigit).take(4), error = null) }
    fun onFamilyName(v: String) = _state.update { it.copy(familyName = v.take(40)) }

    fun createHome() {
        val me = _state.value.me ?: return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            familyRepository.createFamily(me, _state.value.familyName).fold(
                onSuccess = { haptics.success(); _state.update { it.copy(busy = false) } },
                onFailure = { e -> _state.update { it.copy(busy = false, error = e.message ?: "Не удалось создать дом") } },
            )
        }
    }

    fun joinOpenFamily(open: OpenFamily) = join(open.family.id, open.family.inviteCode)

    fun joinByCode() {
        val code = _state.value.codeInput
        if (!InviteCodes.isValidCode(code)) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            familyRepository.findByInviteCode(code).fold(
                onSuccess = { family ->
                    if (family == null) {
                        _state.update { it.copy(busy = false, error = "Дом с кодом $code не найден. Проверьте цифры у партнёра.") }
                    } else {
                        join(family.id, code)
                    }
                },
                onFailure = { e -> _state.update { it.copy(busy = false, error = e.message) } },
            )
        }
    }

    fun joinFromPayload(payload: InviteCodes.JoinPayload) = join(payload.familyId, payload.code)

    fun onScannedRaw(raw: String) {
        val payload = InviteCodes.parseQrPayload(raw)
        if (payload == null) {
            _state.update { it.copy(error = "Это не QR-код Duo. Попросите партнёра открыть экран приглашения.") }
        } else {
            joinFromPayload(payload)
        }
    }

    private fun join(familyId: String, code: String) {
        val me = _state.value.me ?: return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            familyRepository.join(familyId, code, me).fold(
                onSuccess = { haptics.heartbeat(); _state.update { it.copy(busy = false) } },
                onFailure = { e -> _state.update { it.copy(busy = false, error = e.message ?: "Не удалось присоединиться") } },
            )
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }

    fun signOut() = auth.signOut()
}
