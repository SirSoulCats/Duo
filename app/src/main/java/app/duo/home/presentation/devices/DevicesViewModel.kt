package app.duo.home.presentation.devices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.util.DeviceIdentityProvider
import app.duo.home.domain.repository.FamilyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class DevicesViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val deviceIdentity: DeviceIdentityProvider
) : ViewModel() {

    val currentDeviceId: String = deviceIdentity.deviceId

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun makePrimary(uid: String, familyId: String, deviceId: String) {
        viewModelScope.launch {
            val result = familyRepository.setPrimaryDevice(uid, familyId, deviceId)
            _error.value = result.exceptionOrNull()?.message
        }
    }

    fun clearError() {
        _error.value = null
    }
}
