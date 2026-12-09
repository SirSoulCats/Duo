package com.sirsoulcats.duo.presentation.more

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sirsoulcats.duo.R
import com.sirsoulcats.duo.presentation.core.DuoSection
import com.sirsoulcats.duo.presentation.core.DuoTopBar
import com.sirsoulcats.duo.presentation.core.ScreenStateContainer
import com.sirsoulcats.duo.presentation.theme.DuoBlack
import com.sirsoulcats.duo.presentation.theme.DuoMuted
import com.sirsoulcats.duo.presentation.theme.DuoRed
import com.sirsoulcats.duo.presentation.theme.DuoWhite

@Composable
fun MoreScreen(
    onOpenSection: (DuoSection) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: MoreViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DuoBlack),
    ) {
        DuoTopBar(
            title = stringResource(R.string.more_title),
            subtitle = stringResource(R.string.more_subtitle),
        )
        ScreenStateContainer(
            state = state,
            onRetry = viewModel::retry,
            emptyMessage = stringResource(R.string.more_empty),
            modifier = Modifier.weight(1f),
        ) { family ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.more_family_label, family.name),
                    style = MaterialTheme.typography.labelLarge,
                    color = DuoRed,
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(DuoSection.secondary, key = { it.id }) { section ->
                        DuoSectionRow(
                            section = section,
                            onClick = { onOpenSection(section) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DuoRed,
                        contentColor = DuoWhite,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun DuoSectionRow(section: DuoSection, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(section.titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = DuoWhite,
        )
        Text(
            text = stringResource(R.string.section_phase, section.phase),
            style = MaterialTheme.typography.labelSmall,
            color = DuoMuted,
        )
    }
}
