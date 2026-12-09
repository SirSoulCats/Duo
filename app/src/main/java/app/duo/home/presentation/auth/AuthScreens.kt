package app.duo.home.presentation.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.design.BackgroundMotif
import app.duo.home.core.design.DuoCard
import app.duo.home.core.design.DuoPrimaryButton
import app.duo.home.core.design.DuoScreenContainer
import app.duo.home.core.design.DuoSecondaryButton
import app.duo.home.core.design.rememberDuoHaptics
import app.duo.home.presentation.common.DuoBrandMark

@Composable
fun WelcomeScreen(
    onSignIn: () -> Unit,
    onSignUp: () -> Unit
) {
    DuoScreenContainer(motif = BackgroundMotif.DUO) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(64.dp))
            DuoBrandMark(size = 124.dp)
            Spacer(Modifier.height(22.dp))
            Text(
                text = "Duo",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Маленький дом для двоих: дела, покупки, ужины и деньги — в одном уютном месте.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(36.dp))
            DuoPrimaryButton(
                text = "Создать наш аккаунт",
                onClick = onSignUp
            )
            Spacer(Modifier.height(12.dp))
            DuoSecondaryButton(
                text = "У нас уже есть аккаунт",
                onClick = onSignIn
            )
            Spacer(Modifier.height(28.dp))
            Text(
                text = "Приватно. Без рекламы. Только для нас двоих.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
fun AuthFormScreen(
    isSignUp: Boolean,
    viewModel: AuthViewModel = hiltViewModel(),
    onBack: () -> Unit,
    onSwitchMode: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = rememberDuoHaptics()
    var passwordVisible by remember { mutableStateOf(false) }

    LaunchedEffect(state.error) {
        if (state.error != null) haptics.reject()
    }

    DuoScreenContainer(motif = BackgroundMotif.DUO) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBack,
                        contentDescription = "Назад",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            DuoBrandMark(size = 64.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                text = if (isSignUp) "Давай знакомиться" else "С возвращением",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isSignUp) {
                    "Пара полей — и ваш общий дом готов."
                } else {
                    "Войдите на любом своём телефоне — всё синхронизируется."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))

            DuoCard(contentPadding = PaddingValues(18.dp)) {
                if (isSignUp) {
                    OutlinedTextField(
                        value = state.displayName,
                        onValueChange = viewModel::onNameChange,
                        label = { Text("Как тебя зовут?") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                    )
                    Spacer(Modifier.height(12.dp))
                }
                OutlinedTextField(
                    value = state.email,
                    onValueChange = viewModel::onEmailChange,
                    label = { Text("Почта") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    )
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.password,
                    onValueChange = viewModel::onPasswordChange,
                    label = { Text("Пароль") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    isError = state.error != null
                )
                if (state.error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = state.error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(18.dp))
                if (state.isSubmitting) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.5.dp
                        )
                    }
                } else {
                    DuoPrimaryButton(
                        text = if (isSignUp) "Создать аккаунт" else "Войти",
                        onClick = {
                            haptics.tap()
                            if (isSignUp) viewModel.signUp() else viewModel.signIn()
                        }
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            TextButton(
                onClick = {
                    viewModel.clearError()
                    onSwitchMode()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isSignUp) "Уже есть аккаунт? Войти" else "Нет аккаунта? Создать",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun FamilySetupScreen(
    userUid: String,
    displayName: String,
    viewModel: FamilySetupViewModel = hiltViewModel(),
    onSignOut: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = rememberDuoHaptics()
    val avatarColor = 0xFFC68A5B

    DuoScreenContainer(motif = BackgroundMotif.DUO) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
        ) {
            Spacer(Modifier.height(36.dp))
            DuoBrandMark(size = 72.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Ваша семья",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Один создаёт дом, второй присоединяется по коду. Всего два места — как и задумано.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(22.dp))

            DuoCard {
                Text(
                    text = "Создать семью",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Вы получите код из 6 символов — передайте его второй половинке.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                DuoPrimaryButton(
                    text = if (state.isBusy) "Создаём…" else "Создать семью",
                    enabled = !state.isBusy,
                    onClick = {
                        haptics.confirm()
                        viewModel.createFamily(userUid, displayName, avatarColor)
                    }
                )
            }

            Spacer(Modifier.height(14.dp))

            DuoCard {
                Text(
                    text = "Присоединиться по коду",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.inviteCode,
                    onValueChange = viewModel::onCodeChange,
                    label = { Text("Код приглашения") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done
                    )
                )
                Spacer(Modifier.height(14.dp))
                DuoSecondaryButton(
                    text = if (state.isBusy) "Ищем вашу семью…" else "Присоединиться",
                    enabled = !state.isBusy,
                    onClick = {
                        haptics.tap()
                        viewModel.joinFamily(userUid, displayName, avatarColor)
                    }
                )
            }

            if (state.error != null) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = state.error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(18.dp))
            TextButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                Text(text = "Выйти из аккаунта", style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** Заглушка на случай, если настройки не загрузились. */
@Composable
fun AuthErrorMessage(message: String, onRetry: () -> Unit) {
    DuoScreenContainer(motif = BackgroundMotif.DUO) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
            DuoSecondaryButton(text = "Попробовать снова", onClick = onRetry)
        }
    }
}
