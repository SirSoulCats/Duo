package app.duo.home.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.data.family.FamilyRepository
import app.duo.home.data.settings.SettingsRepository
import app.duo.home.domain.model.DeviceInfo
import app.duo.home.domain.model.MemberInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DevicesUiState(
    val loading: Boolean = true,
    val signedIn: Boolean = false,
    val self: MemberInfo? = null,
    val partnerDevices: List<DeviceInfo> = emptyList(),
)

@HiltViewModel
class DevicesViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val state: StateFlow<DevicesUiState> = combine(
        familyRepository.observeSelf(),
        familyRepository.observeMembers(),
        settingsRepository.familyId,
    ) { self, members, familyId ->
        val partnerDevices = members
            .filter { it.uid != self?.uid }
            .flatMap { it.devices }
        DevicesUiState(
            loading = false,
            signedIn = familyId != null,
            self = self,
            partnerDevices = partnerDevices,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DevicesUiState())

    fun setPrimaryDevice(deviceId: String) {
        viewModelScope.launch {
            runCatching { familyRepository.setPrimaryStatusDevice(deviceId) }
        }
    }

    fun refreshDevices() {
        viewModelScope.launch {
            runCatching { familyRepository.registerDevice() }
        }
    }
}
