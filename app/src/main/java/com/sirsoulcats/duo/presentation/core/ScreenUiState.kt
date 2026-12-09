package com.sirsoulcats.duo.presentation.core

import com.sirsoulcats.duo.domain.model.DuoErrorKind
import com.sirsoulcats.duo.domain.model.DuoException

/** Единый контракт состояний экрана: загрузка / пусто / ошибка / данные. */
sealed interface ScreenUiState<out T> {
    data object Loading : ScreenUiState<Nothing>

    data object Empty : ScreenUiState<Nothing>

    data class Error(val kind: DuoErrorKind) : ScreenUiState<Nothing>

    data class Content<T>(val data: T) : ScreenUiState<T>
}

fun Throwable.asDuoErrorKind(): DuoErrorKind =
    (this as? DuoException)?.kind ?: DuoErrorKind.UNKNOWN
