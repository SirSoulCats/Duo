package app.duo.home.ui.screens.devices

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.content.Context
import app.duo.home.data.auth.AuthRepository
import app.duo.home.data.firestore.FamilyRepository
import app.duo.home.domain.model.DeviceInfo
import app.duo.home.domain.repository.DeviceRepository
import app.duo.home.util.FirebaseStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Состояние экрана «Мои устройства». */
data class DevicesUiState(
    val thisDeviceId: String = "",
    val thisDeviceName: String = "",
    val thisDeviceModel: String = "",
    val isPrimary: Boolean = true,
    val cloudEnabled: Boolean = false,
    val familyDevices: List<DeviceInfo> = emptyList(),
    val isLoading: Boolean = true,
    val message: String? = null,
)

/**
 * Мульти-девайс: у одного человека может быть несколько телефонов.
 *
 * Главное правило Duo: статус («Еду домой», заряд батареи) публикует только
 * **основной телефон со мной**. Иначе телефон, забытый дома на зарядке,
 * перебивал бы реальный статус партнёра.
 */
@HiltViewModel
class DevicesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deviceRepository: DeviceRepository,
    private val authRepository: AuthRepository,
    private val familyRepository: FamilyRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(DevicesUiState())
    val state: StateFlow<DevicesUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val id = deviceRepository.deviceId()
            val local = deviceRepository.devices.first().firstOrNull()
            _state.value = _state.value.copy(
                thisDeviceId = id,
                thisDeviceName = deviceRepository.deviceName(),
                thisDeviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                isPrimary = local?.isPrimaryForStatus ?: true,
                cloudEnabled = FirebaseStatus.isConfigured(context),
                isLoading = false,
            )
            val user = authRepository.currentUser
            val familyId = user?.familyId ?: authRepository.inviteCode()
            if (familyId != null && FirebaseStatus.isConfigured(context)) {
                runCatching { deviceRepository.registerCurrentDevice(familyId, user?.uid ?: "", null) }
                familyRepository.members(familyId).collect { members ->
                    _state.value = _state.value.copy(
                        familyDevices = members.flatMap { it.devices }
                            .sortedByDescending { it.isPrimaryForStatus },
                    )
                }
            }
        }
    }

    fun setPrimary(primary: Boolean) {
        viewModelScope.launch {
            deviceRepository.setPrimaryDevice(_state.value.thisDeviceId, primary)
            _state.value = _state.value.copy(
                isPrimary = primary,
                message = if (primary) {
                    "Теперь статус и заряд отправляет этот телефон 🎒"
                } else {
                    "Этот телефон больше не публикует статус"
                },
            )
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }
}
