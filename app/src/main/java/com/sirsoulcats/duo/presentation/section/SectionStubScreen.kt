package com.sirsoulcats.duo.presentation.section

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sirsoulcats.duo.R
import com.sirsoulcats.duo.presentation.core.DuoEmptyState
import com.sirsoulcats.duo.presentation.core.DuoSection
import com.sirsoulcats.duo.presentation.core.DuoTopBar
import com.sirsoulcats.duo.presentation.core.ScreenStateContainer
import com.sirsoulcats.duo.presentation.theme.DuoBlack

@Composable
fun SectionStubScreen(
    section: DuoSection,
    onBack: (() -> Unit)? = null,
    viewModel: SectionStubViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val emptyMessage = stringResource(section.emptyRes)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DuoBlack),
    ) {
        DuoTopBar(
            title = stringResource(section.titleRes),
            subtitle = stringResource(R.string.section_phase, section.phase),
            onBack = onBack,
        )
        ScreenStateContainer(
            state = state,
            onRetry = viewModel::retry,
            emptyMessage = emptyMessage,
            modifier = Modifier.weight(1f),
            content = { DuoEmptyState(message = emptyMessage) },
        )
    }
}
