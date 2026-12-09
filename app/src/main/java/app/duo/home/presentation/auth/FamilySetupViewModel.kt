package app.duo.home.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.domain.model.InviteCode
import app.duo.home.domain.repository.FamilyError
import app.duo.home.domain.repository.FamilyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FamilySetupState(
    val inviteCode: String = "",
    val isBusy: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class FamilySetupViewModel @Inject constructor(
    private val familyRepository: FamilyRepository
) : ViewModel() {

    private val _state = MutableStateFlow(FamilySetupState())
    val state: StateFlow<FamilySetupState> = _state.asStateFlow()

    fun onCodeChange(value: String) {
        val normalized = InviteCode.normalize(value).take(InviteCode.LENGTH)
        _state.value = _state.value.copy(inviteCode = normalized, error = null)
    }

    fun createFamily(uid: String, displayName: String, avatarColorArgb: Long) {
        if (_state.value.isBusy) return
        _state.value = _state.value.copy(isBusy = true, error = null)
        viewModelScope.launch {
            val result = familyRepository.createFamily(uid, displayName, avatarColorArgb)
            _state.value = _state.value.copy(
                isBusy = false,
                error = result.exceptionOrNull()?.toMessage()
            )
        }
    }

    fun joinFamily(uid: String, displayName: String, avatarColorArgb: Long) {
        val code = _state.value.inviteCode
        if (!InviteCode.isValid(code)) {
            _state.value = _state.value.copy(error = "Код состоит из 6 символов: буквы и цифры")
            return
        }
        if (_state.value.isBusy) return
        _state.value = _state.value.copy(isBusy = true, error = null)
        viewModelScope.launch {
            val result = familyRepository.joinFamily(uid, code, displayName, avatarColorArgb)
            _state.value = _state.value.copy(
                isBusy = false,
                error = result.exceptionOrNull()?.toMessage()
            )
        }
    }

    private fun Throwable.toMessage(): String = when (this) {
        FamilyError.InviteCodeNotFound -> "Такой код не нашёлся. Проверьте буквы и цифры"
        FamilyError.FamilyIsFull -> "В этой семье уже двое. Для Duo этого достаточно 💛"
        FamilyError.Network -> "Нет интернета — попробуйте, когда связь вернётся"
        FamilyError.Unknown -> "Не получилось. Попробуйте ещё раз"
        else -> message ?: "Не получилось. Попробуйте ещё раз"
    }
}
