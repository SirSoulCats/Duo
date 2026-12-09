package app.duo.home.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.data.auth.AuthRepository
import app.duo.home.data.family.FamilyRepository
import app.duo.home.data.settings.SettingsRepository
import app.duo.home.domain.model.MemberInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HomeUiState(
    val loading: Boolean = true,
    val userName: String = "",
    val signedIn: Boolean = false,
    val familyId: String? = null,
    val members: List<MemberInfo> = emptyList(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    authRepository: AuthRepository,
    familyRepository: FamilyRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    val state: StateFlow<HomeUiState> = combine(
        authRepository.currentUser,
        settingsRepository.familyId,
        settingsRepository.userName,
        familyRepository.observeMembers(),
    ) { user, familyId, userName, members ->
        HomeUiState(
            loading = false,
            userName = userName?.takeIf { it.isNotBlank() } ?: "родной",
            signedIn = user != null,
            familyId = familyId,
            members = members,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())
}
