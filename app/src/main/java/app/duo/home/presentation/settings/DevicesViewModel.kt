package app.duo.home.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.datastore.PreferencesRepository
import app.duo.home.data.auth.AuthRepository
import app.duo.home.data.family.FamilyRepository
import app.duo.home.data.model.Member
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DevicesUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val members: List<Member> = emptyList(),
    val thisDeviceId: String? = null
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class DevicesViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val familyRepository: FamilyRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val retryTick = MutableStateFlow(0)

    val uiState: StateFlow<DevicesUiState> = combine(
        preferencesRepository.preferences,
        retryTick
    ) { prefs, _ -> prefs }
        .flatMapLatest { prefs ->
            val familyId = prefs.familyId
            if (familyId.isNullOrBlank()) {
                flowOf(
                    DevicesUiState(
                        loading = false,
                        error = "Код семьи не найден — выйдите и войдите заново",
                        thisDeviceId = prefs.deviceId
                    )
                )
            } else {
                familyRepository.observeMembers(familyId)
                    .map { members ->
                        DevicesUiState(
                            loading = false,
                            members = members,
                            thisDeviceId = prefs.deviceId
                        )
                    }
                    .catch { e ->
                        emit(
                            DevicesUiState(
                                loading = false,
                                error = e.message ?: "Нет связи с облаком",
                                thisDeviceId = prefs.deviceId
                            )
                        )
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DevicesUiState()
        )

    fun retry() {
        retryTick.value += 1
    }

    /** Делает это устройство основным для статусов (заряд, ETA). */
    fun makeThisDevicePrimary() {
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val familyId = prefs.familyId ?: return@launch
            val userId = authRepository.currentUserId() ?: return@launch
            val deviceId = prefs.deviceId ?: return@launch
            preferencesRepository.setPrimaryStatusDevice(true)
            runCatching {
                familyRepository.setActiveStatusDevice(familyId, userId, deviceId)
            }
        }
    }

    fun setPrimaryFlag(isPrimary: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setPrimaryStatusDevice(isPrimary)
            if (isPrimary) makeThisDevicePrimary()
        }
    }
}
