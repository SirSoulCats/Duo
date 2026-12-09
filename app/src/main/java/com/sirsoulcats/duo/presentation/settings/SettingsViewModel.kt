@file:OptIn(ExperimentalCoroutinesApi::class)

package com.sirsoulcats.duo.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sirsoulcats.duo.di.DuoQualifiers
import com.sirsoulcats.duo.domain.model.FamilyMember
import com.sirsoulcats.duo.domain.repository.AuthRepository
import com.sirsoulcats.duo.domain.repository.FamilyRepository
import com.sirsoulcats.duo.domain.usecase.RefreshFamilyUseCase
import com.sirsoulcats.duo.presentation.core.ScreenUiState
import com.sirsoulcats.duo.presentation.core.asDuoErrorKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named

data class SettingsInfo(
    val familyId: String,
    val members: List<FamilyMember>,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val authRepository: AuthRepository,
    private val refreshFamily: RefreshFamilyUseCase,
    @Named(DuoQualifiers.FAMILY_ID) private val familyId: String,
) : ViewModel() {

    private val retryTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val _signedOut = MutableStateFlow(false)
    val signedOut: StateFlow<Boolean> = _signedOut.asStateFlow()

    val state: StateFlow<ScreenUiState<SettingsInfo>> = retryTrigger
        .onStart { emit(Unit) }
        .flatMapLatest {
            familyRepository.observeMembers()
                .map { result ->
                    val nextState: ScreenUiState<SettingsInfo> = result.fold(
                        onSuccess = { members ->
                            if (members.isEmpty()) {
                                ScreenUiState.Empty
                            } else {
                                ScreenUiState.Content(SettingsInfo(familyId, members))
                            }
                        },
                        onFailure = { ScreenUiState.Error(it.asDuoErrorKind()) },
                    )
                    nextState
                }
                .onStart { emit(ScreenUiState.Loading) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ScreenUiState.Loading,
        )

    fun retry() {
        viewModelScope.launch {
            refreshFamily()
            retryTrigger.emit(Unit)
        }
    }

    fun signOut() {
        authRepository.signOut()
        _signedOut.update { true }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
