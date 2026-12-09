package app.duo.home.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.designsystem.DuoScreenContainer

/** Шаг 2 онбординга: создание профиля. */
@Composable
fun ProfileSetupScreen(viewModel: ProfileSetupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.error) {
        state.error?.let {
            snackbar.showSnackbar(it)
            viewModel.clearError()
        }
    }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(32.dp))
            DuoHeadline("Расскажите о себе")
            Spacer(Modifier.height(6.dp))
            Text(
                "Пара штрихов — и партнёр сразу вас узнает.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))

            DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
                ProfileForm(
                    state = state,
                    onName = viewModel::onName,
                    onAffectionateTitle = viewModel::onAffectionateTitle,
                    onColor = viewModel::onColor,
                    onBirthDate = viewModel::onBirthDate,
                    onImagePicked = viewModel::onImagePicked,
                    onCameraBitmap = viewModel::onCameraBitmap,
                    onRemoveAvatar = viewModel::removeAvatar,
                    onCropCancelled = viewModel::onCropCancelled,
                    onCropped = viewModel::onCropped,
                )
            }

            Spacer(Modifier.height(24.dp))
            DuoPrimaryButton(
                text = "Продолжить",
                onClick = viewModel::save,
                enabled = state.canSave,
                loading = state.saving,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(32.dp))
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(16.dp),
        )
    }
}
