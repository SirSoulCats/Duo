package app.duo.home.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.datastore.PreferencesRepository
import app.duo.home.data.family.FamilyRepository
import app.duo.home.data.model.Member
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface MembersUiState {
    data object Loading : MembersUiState
    data class Error(val message: String) : MembersUiState
    data class Success(val members: List<Member>, val familyId: String) : MembersUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val familyRepository: FamilyRepository
) : ViewModel() {

    private val retryTick = MutableStateFlow(0)

    val uiState: StateFlow<MembersUiState> = combine(
        preferencesRepository.preferences.map { it.familyId },
        retryTick
    ) { familyId, tick -> familyId to tick }
        .flatMapLatest { (familyId, _) ->
            if (familyId.isNullOrBlank()) {
                flowOf<MembersUiState>(
                    MembersUiState.Error("Код семьи не найден — выйдите и войдите заново")
                )
            } else {
                familyRepository.observeMembers(familyId)
                    .map { members -> MembersUiState.Success(members, familyId) as MembersUiState }
                    .catch { e ->
                        emit(MembersUiState.Error(e.message ?: "Нет связи с облаком"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MembersUiState.Loading
        )

    /** Повторная подписка на Firestore (например, после появления сети). */
    fun retry() {
        retryTick.value += 1
    }
}
