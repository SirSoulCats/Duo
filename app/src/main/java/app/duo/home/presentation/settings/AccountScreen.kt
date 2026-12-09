package app.duo.home.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.ui.BackgroundSection
import app.duo.home.core.ui.DuoCard
import app.duo.home.core.ui.DuoScreenContainer
import app.duo.home.core.ui.rememberDuoHaptics

/**
 * Аккаунт и семья: вход, создание семьи (семейный код) и присоединение по коду.
 * Firestore: families/{familyId}/members/{userId} + мульти-девайс устройства.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    onBack: () -> Unit,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = rememberDuoHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    DuoScreenContainer(section = BackgroundSection.DASHBOARD) {
        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { Text("Аккаунт и семья") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "Назад")
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    state.loading -> {
                        CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    }

                    state.signedIn -> {
                        DuoCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Favorite,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.size(12.dp))
                                Column {
                                    Text(
                                        "Вы вошли как ${state.name.ifBlank { state.email }}",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        state.email,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        DuoCard {
                            Text("Семейный код", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Введи его на втором смартфоне, чтобы объединиться",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    state.familyId ?: "—",
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        haptics.tap()
                                        state.familyId?.let {
                                            clipboard.setText(AnnotatedString(it))
                                            viewModel.notifyCopied()
                                        }
                                    },
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Скопировать")
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                haptics.confirm()
                                viewModel.signOut()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Выйти")
                        }
                    }

                    else -> {
                        SignInUpCard(
                            busy = state.busy,
                            error = state.error,
                            onSignIn = { email, password ->
                                haptics.confirm()
                                viewModel.signIn(email, password)
                            },
                            onSignUp = { name, email, password ->
                                haptics.confirm()
                                viewModel.signUp(name, email, password)
                            },
                            onJoin = { familyId, name ->
                                haptics.confirm()
                                viewModel.joinFamily(familyId, name)
                            },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SignInUpCard(
    busy: Boolean,
    error: String?,
    onSignIn: (email: String, password: String) -> Unit,
    onSignUp: (name: String, email: String, password: String) -> Unit,
    onJoin: (familyId: String, name: String) -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var familyId by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    DuoCard {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Войти") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Создать семью") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("По коду") })
        }

        Spacer(Modifier.height(10.dp))

        when (tab) {
            0 -> Text(
                "Войди в общее семейное пространство",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            1 -> Text(
                "Мы создадим семейное пространство и выдадим код для второго телефона",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            2 -> Text(
                "Введи код, который видно в профиле на первом смартфоне",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(10.dp))

        if (tab != 0) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Как тебя звать?") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (tab != 2) {
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Эл. почта") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Пароль") },
                singleLine = true,
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = null,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            OutlinedTextField(
                value = familyId,
                onValueChange = { familyId = it },
                label = { Text("Семейный код") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.height(12.dp))

        if (busy) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        } else {
            when (tab) {
                0 -> Button(
                    onClick = { onSignIn(email, password) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Войти") }

                1 -> Button(
                    onClick = { onSignUp(name, email, password) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Создать семью") }

                else -> Button(
                    onClick = { onJoin(familyId, name) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Присоединиться") }
            }
        }
    }
}
