package com.sirsoulcats.duo.presentation.splash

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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sirsoulcats.duo.R
import com.sirsoulcats.duo.domain.model.StartDestination
import com.sirsoulcats.duo.presentation.core.messageRes
import com.sirsoulcats.duo.presentation.theme.DuoBlack
import com.sirsoulcats.duo.presentation.theme.DuoMuted
import com.sirsoulcats.duo.presentation.theme.DuoRed
import com.sirsoulcats.duo.presentation.theme.DuoWhite

@Composable
fun SplashScreen(
    onNavigateHome: () -> Unit,
    onNavigateLogin: () -> Unit,
    viewModel: SplashViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.destination) {
        when (state.destination) {
            StartDestination.HOME -> onNavigateHome()
            StartDestination.LOGIN -> onNavigateLogin()
            StartDestination.SPLASH, null -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DuoBlack)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.splash_brand),
            style = MaterialTheme.typography.displayLarge,
            color = DuoWhite,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(DuoRed),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.splash_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = DuoMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(40.dp))

        when {
            state.errorKind != null -> {
                Text(
                    text = stringResource(state.errorKind!!.messageRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DuoRed,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = viewModel::retry,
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
                TextButton(onClick = viewModel::signOutAndGoToLogin) {
                    Text(
                        text = stringResource(R.string.splash_sign_out),
                        style = MaterialTheme.typography.labelSmall,
                        color = DuoMuted,
                    )
                }
            }

            state.destination == null -> {
                CircularProgressIndicator(color = DuoRed, strokeWidth = 2.dp)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.splash_checking),
                    style = MaterialTheme.typography.labelLarge,
                    color = DuoMuted,
                )
            }

            else -> Unit
        }
    }
}
