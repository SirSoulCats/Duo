package app.duo.home.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.util.DeviceIdentityProvider
import app.duo.home.domain.model.DuoUser
import app.duo.home.domain.model.FamilySnapshot
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.FamilyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Где мы находимся: грузимся, не вошли, вошли но без семьи, или всё готово. */
sealed interface SessionState {
    data object Loading : SessionState
    data object SignedOut : SessionState
    data class NeedsFamily(val user: DuoUser) : SessionState
    data class Ready(val user: DuoUser, val snapshot: FamilySnapshot) : SessionState
    data class Failure(val message: String) : SessionState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SessionViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val familyRepository: FamilyRepository,
    private val deviceIdentity: DeviceIdentityProvider
) : ViewModel() {

    val state: StateFlow<SessionState> = authRepository.authState
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(SessionState.SignedOut)
            } else {
                familyRepository.observeFamily(user.uid).map { snapshot ->
                    if (snapshot == null) {
                        SessionState.NeedsFamily(user)
                    } else {
                        SessionState.Ready(user, snapshot)
                    }
                }
            }
        }
        .catch { throwable ->
            emit(SessionState.Failure(throwable.message ?: "Не удалось загрузить вашу семью"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SessionState.Loading
        )

    /** Ключ «семья + устройство», чтобы не регистрировать телефон на каждое обновление. */
    private var registeredKey: String? = null

    init {
        viewModelScope.launch {
            state.collect { current ->
                if (current is SessionState.Ready) {
                    registerCurrentDeviceIfNeeded(current)
                }
            }
        }
    }

    private fun registerCurrentDeviceIfNeeded(session: SessionState.Ready) {
        val familyId = session.snapshot.family.id
        val key = "$familyId:${deviceIdentity.deviceId}"
        if (registeredKey == key) return
        registeredKey = key

        val myDevices = session.snapshot.memberOf(session.user.uid)?.devices.orEmpty()
        val known = myDevices.firstOrNull { it.deviceId == deviceIdentity.deviceId }
        val device = deviceIdentity.currentDevice().copy(
            // Первый телефон автоматически становится «основным для статуса»
            isPrimaryForStatus = known?.isPrimaryForStatus ?: myDevices.isEmpty()
        )

        viewModelScope.launch {
            familyRepository.registerDevice(
                uid = session.user.uid,
                familyId = familyId,
                device = device
            )
        }
    }
}
