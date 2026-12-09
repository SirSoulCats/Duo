package app.duo.home.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import app.duo.home.core.util.BuildInfo
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.R
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.theme.DuoTheme

/** Шаг 1 онбординга: вход или регистрация по email/паролю. */
@Composable
fun AuthScreen(viewModel: AuthViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val focus = LocalFocusManager.current
    var showPassword by remember { mutableStateOf(false) }

    LaunchedEffect(state.error, state.info) {
        val msg = state.error ?: state.info
        if (msg != null) {
            snackbar.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(48.dp))
            Image(
                painter = painterResource(if (DuoTheme.style.nothingMode) R.drawable.ic_fg_nothing else if (DuoTheme.style.isDark) R.drawable.ic_fg_dark else R.drawable.ic_fg_light),
                contentDescription = null,
                modifier = Modifier.size(140.dp),
            )
            DuoHeadline(text = "Duo", style = MaterialTheme.typography.displayLarge, rows = 11)
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (state.mode == AuthMode.SIGN_IN) "С возвращением домой 🏡" else "Создадим ваш уголок на двоих",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))

            DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
                OutlinedTextField(
                    value = state.email,
                    onValueChange = viewModel::onEmail,
                    label = { Text("Почта") },
                    singleLine = true,
                    isError = state.email.isNotEmpty() && !state.emailValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.password,
                    onValueChange = viewModel::onPassword,
                    label = { Text("Пароль") },
                    singleLine = true,
                    supportingText = { Text("Минимум 6 символов") },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPassword) "Скрыть пароль" else "Показать пароль",
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = if (state.mode == AuthMode.SIGN_IN) ImeAction.Done else ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); viewModel.submit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                AnimatedVisibility(visible = state.mode == AuthMode.REGISTER) {
                    Column {
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = state.passwordRepeat,
                            onValueChange = viewModel::onPasswordRepeat,
                            label = { Text("Повторите пароль") },
                            singleLine = true,
                            isError = state.passwordRepeat.isNotEmpty() && state.passwordRepeat != state.password,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); viewModel.submit() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.onRemember(!state.remember) },
                ) {
                    Checkbox(checked = state.remember, onCheckedChange = viewModel::onRemember)
                    Column(Modifier.weight(1f)) {
                        Text("Запомнить логин и пароль на этом устройстве", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (state.prefilled) "Сохранено. Если выкинет из аккаунта — войдём сами." else "Пароль хранится зашифрованным в защищённом хранилище телефона.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.prefilled) {
                        TextButton(onClick = viewModel::forgetSaved) { Text("Забыть") }
                    }
                }
                Spacer(Modifier.height(12.dp))
                DuoPrimaryButton(
                    text = when {
                        state.autoSigningIn -> "Входим…"
                        state.mode == AuthMode.SIGN_IN -> "Войти"
                        else -> "Зарегистрироваться"
                    },
                    onClick = { focus.clearFocus(); viewModel.submit() },
                    enabled = state.canSubmit,
                    loading = state.loading,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.mode == AuthMode.SIGN_IN) {
                    TextButton(onClick = viewModel::resetPassword, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Забыли пароль?")
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            TextButton(onClick = viewModel::toggleMode) {
                Text(
                    if (state.mode == AuthMode.SIGN_IN) "Впервые здесь? Создать аккаунт" else "Уже есть аккаунт? Войти",
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(12.dp))
            val placeholder = remember { BuildInfo.isFirebasePlaceholder }
            Text(
                text = if (placeholder) "⚠️ Сборка без Firebase — вход не заработает. Скачайте свежий APK." else BuildInfo.summary,
                style = MaterialTheme.typography.labelSmall,
                color = if (placeholder) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(24.dp))
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .imePadding()
                .padding(16.dp),
        )
    }
}
