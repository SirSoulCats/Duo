package com.sirsoulcats.duo.presentation.core

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sirsoulcats.duo.R
import com.sirsoulcats.duo.domain.model.DuoErrorKind
import com.sirsoulcats.duo.presentation.theme.DuoBlack
import com.sirsoulcats.duo.presentation.theme.DuoMuted
import com.sirsoulcats.duo.presentation.theme.DuoRed
import com.sirsoulcats.duo.presentation.theme.DuoWhite

/** Один контейнер на все экраны: одинаковые Loading / Empty / Error / Content. */
@Composable
fun <T> ScreenStateContainer(
    state: ScreenUiState<T>,
    onRetry: () -> Unit,
    emptyMessage: String,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    Box(modifier = modifier.fillMaxSize().background(DuoBlack)) {
        when (state) {
            ScreenUiState.Loading -> DuoLoadingState()
            ScreenUiState.Empty -> DuoEmptyState(emptyMessage)
            is ScreenUiState.Error -> DuoErrorState(state.kind, onRetry)
            is ScreenUiState.Content -> content(state.data)
        }
    }
}

@Composable
fun DuoLoadingState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = DuoRed, strokeWidth = 2.dp)
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.state_loading),
            style = MaterialTheme.typography.labelLarge,
            color = DuoMuted,
        )
    }
}

@Composable
fun DuoEmptyState(message: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(DuoRed),
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.state_empty_title),
            style = MaterialTheme.typography.headlineMedium,
            color = DuoWhite,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = DuoMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun DuoErrorState(kind: DuoErrorKind, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.state_error_title),
            style = MaterialTheme.typography.headlineMedium,
            color = DuoRed,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(kind.messageRes()),
            style = MaterialTheme.typography.bodyMedium,
            color = DuoMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(
                containerColor = DuoRed,
                contentColor = DuoWhite,
            ),
        ) {
            Text(
                text = stringResource(R.string.action_retry),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
