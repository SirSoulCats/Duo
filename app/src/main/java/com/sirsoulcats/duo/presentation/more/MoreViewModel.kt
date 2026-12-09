@file:OptIn(ExperimentalCoroutinesApi::class)

package com.sirsoulcats.duo.presentation.more

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sirsoulcats.duo.domain.model.Family
import com.sirsoulcats.duo.domain.usecase.ObserveFamilyUseCase
import com.sirsoulcats.duo.domain.usecase.RefreshFamilyUseCase
import com.sirsoulcats.duo.presentation.core.ScreenUiState
import com.sirsoulcats.duo.presentation.core.asDuoErrorKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MoreViewModel @Inject constructor(
    private val observeFamily: ObserveFamilyUseCase,
    private val refreshFamily: RefreshFamilyUseCase,
) : ViewModel() {

    private val retryTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val state: StateFlow<ScreenUiState<Family>> = retryTrigger
        .onStart { emit(Unit) }
        .flatMapLatest {
            observeFamily()
                .map { result ->
                    val nextState: ScreenUiState<Family> = result.fold(
                        onSuccess = { family -> ScreenUiState.Content(family) },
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

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
