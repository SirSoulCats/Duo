package com.sirsoulcats.duo.presentation.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sirsoulcats.duo.BuildConfig
import com.sirsoulcats.duo.R
import com.sirsoulcats.duo.presentation.core.DuoTopBar
import com.sirsoulcats.duo.presentation.core.ScreenStateContainer
import com.sirsoulcats.duo.presentation.theme.DuoBlack
import com.sirsoulcats.duo.presentation.theme.DuoMuted
import com.sirsoulcats.duo.presentation.theme.DuoRed
import com.sirsoulcats.duo.presentation.theme.DuoWhite

@Composable
fun SettingsScreen(
    onSignedOut: () -> Unit,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val signedOut by viewModel.signedOut.collectAsStateWithLifecycle()

    LaunchedEffect(signedOut) {
        if (signedOut) onSignedOut()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DuoBlack),
    ) {
        DuoTopBar(title = stringResource(R.string.settings_title), onBack = onBack)
        ScreenStateContainer(
            state = state,
            onRetry = viewModel::retry,
            emptyMessage = stringResource(R.string.settings_members_empty),
            modifier = Modifier.weight(1f),
        ) { info ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                DuoInfoRow(
                    label = stringResource(R.string.settings_family_id),
                    value = info.familyId,
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.settings_members),
                    style = MaterialTheme.typography.labelLarge,
                    color = DuoRed,
                )
                Spacer(Modifier.height(8.dp))
                info.members.forEach { member ->
                    DuoInfoRow(label = member.displayName, value = member.uid)
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(24.dp))
                DuoInfoRow(
                    label = stringResource(R.string.settings_version),
                    value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_sign_out_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DuoMuted,
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = viewModel::signOut,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DuoRed,
                        contentColor = DuoWhite,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.settings_sign_out),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun DuoInfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = DuoMuted,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = DuoWhite,
            modifier = Modifier.weight(1.4f),
        )
    }
}
