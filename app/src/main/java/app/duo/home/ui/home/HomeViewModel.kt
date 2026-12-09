package app.duo.home.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HomeUiState(
    val loading: Boolean = true,
    val me: Member? = null,
    val partner: Member? = null,
    /** Прозвище, которое партнёр дал мне. */
    val myNickname: String = "",
    val family: Family? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val auth: AuthRepository,
    userRepository: UserRepository,
    familyRepository: FamilyRepository,
) : ViewModel() {

    private val me = userRepository.observeMe()

    private val family = me.flatMapLatest { m ->
        if (m?.familyId.isNullOrBlank()) flowOf(null) else familyRepository.observeFamily(m!!.familyId)
    }

    private val members = me.flatMapLatest { m ->
        if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else familyRepository.observeMembers(m!!.familyId)
    }

    val state: StateFlow<HomeUiState> = combine(me, family, members) { m, f, list ->
        HomeUiState(
            loading = m == null,
            me = m,
            partner = list.firstOrNull { it.uid != m?.uid },
            myNickname = list.firstOrNull { it.uid == m?.uid }?.customNicknameByPartner.orEmpty(),
            family = f,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun signOut() = auth.signOut()
}
