package com.sirsoulcats.duo.presentation.login

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sirsoulcats.duo.R
import com.sirsoulcats.duo.presentation.core.DuoLoadingState
import com.sirsoulcats.duo.presentation.core.messageRes
import com.sirsoulcats.duo.presentation.theme.DuoBlack
import com.sirsoulcats.duo.presentation.theme.DuoMuted
import com.sirsoulcats.duo.presentation.theme.DuoRed
import com.sirsoulcats.duo.presentation.theme.DuoWhite

@Composable
fun LoginScreen(
    onSignedIn: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.isSignedIn) {
        if (state.isSignedIn) onSignedIn()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DuoBlack),
    ) {
        when {
            state.isPrefilling -> DuoLoadingState()

            state.errorKind != null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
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
                        text = stringResource(state.errorKind!!.messageRes()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DuoMuted,
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = viewModel::clearError,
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

            else -> LoginForm(state = state, viewModel = viewModel)
        }
    }
}

@Composable
private fun LoginForm(state: LoginUiState, viewModel: LoginViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.splash_brand),
            style = MaterialTheme.typography.headlineMedium,
            color = DuoWhite,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.login_subtitle),
            style = MaterialTheme.typography.labelLarge,
            color = DuoRed,
        )
        Spacer(Modifier.height(32.dp))
        Text(
            text = stringResource(R.string.login_title),
            style = MaterialTheme.typography.titleLarge,
            color = DuoWhite,
        )
        Spacer(Modifier.height(20.dp))

        OutlinedTextField(
            value = state.email,
            onValueChange = viewModel::onEmailChange,
            label = { Text(stringResource(R.string.login_email)) },
            singleLine = true,
            enabled = !state.isSubmitting,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
            colors = DuoTextFieldColors(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = state.password,
            onValueChange = viewModel::onPasswordChange,
            label = { Text(stringResource(R.string.login_password)) },
            singleLine = true,
            enabled = !state.isSubmitting,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { viewModel.submit() }),
            modifier = Modifier.fillMaxWidth(),
            colors = DuoTextFieldColors(),
        )

        state.formErrorRes?.let { messageRes ->
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodyMedium,
                color = DuoRed,
            )
        }

        Spacer(Modifier.height(24.dp))
        Button(
            onClick = viewModel::submit,
            enabled = !state.isSubmitting,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = DuoRed,
                contentColor = DuoWhite,
            ),
        ) {
            if (state.isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = DuoWhite,
                    strokeWidth = 2.dp,
                )
            } else {
                Text(
                    text = stringResource(R.string.login_submit),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.login_hint),
            style = MaterialTheme.typography.labelSmall,
            color = DuoMuted,
        )
        if (!state.hasSavedEmail) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(DuoRed),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.login_no_saved_account),
                    style = MaterialTheme.typography.labelSmall,
                    color = DuoMuted,
                )
            }
        }
    }
}

@Composable
private fun DuoTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = DuoWhite,
    unfocusedTextColor = DuoWhite,
    focusedBorderColor = DuoRed,
    unfocusedBorderColor = DuoMuted,
    focusedLabelColor = DuoRed,
    unfocusedLabelColor = DuoMuted,
    cursorColor = DuoRed,
)
