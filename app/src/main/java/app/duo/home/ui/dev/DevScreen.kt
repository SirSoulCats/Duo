package app.duo.home.ui.dev

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.horizontalScroll
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.notifications.DuoNotificationChannels
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.SectionTitle
import app.duo.home.core.designsystem.SettingRow
import app.duo.home.data.dev.DevFakePartner

/**
 * «Разработчику»: тестовая половинка (проверка функций с одного телефона), ручной сброс состояния,
 * выход из аккаунта, служебная информация и последний сбой. Раздел временный — до Фазы 3.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevScreen(onBack: () -> Unit, viewModel: DevViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    var confirmReset by remember { mutableStateOf(false) }

    LaunchedEffect(s.message) {
        s.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    DuoScreenContainer(kind = BackgroundKind.PLAIN) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = { DuoHeadline("Разработчику", style = MaterialTheme.typography.titleLarge, rows = 8) },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState()),
            ) {
                // ---- Тестовая половинка ----
                SectionTitle("Тестовая половинка")
                DuoCard(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    SettingRow(
                        title = "Включить «${DevFakePartner.NAME}»",
                        subtitle = if (s.hasRealPartner) {
                            "В доме уже есть настоящий партнёр — подмена не нужна и не применяется"
                        } else {
                            "Виртуальная партнёрша на этом телефоне: дом считается полным, появляются карточка партнёра и все функции для двоих. На сервере ничего не создаётся — настоящее сопряжение не ломается."
                        },
                        trailing = { Switch(checked = s.dev.fakePartner, enabled = !s.hasRealPartner, onCheckedChange = viewModel::setFakePartner) },
                    )
                    if (s.dev.fakePartner && !s.hasRealPartner) {
                        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                            OutlinedTextField(
                                value = s.nicknameDraft,
                                onValueChange = viewModel::onNicknameDraft,
                                label = { Text("Как она называет вас") },
                                placeholder = { Text("Котик / Зай / Любимый") },
                                singleLine = true,
                                supportingText = { Text("Прозвище даёт партнёр, поэтому для теста его «даёт» ${DevFakePartner.NAME}. Как вы называете её — в «Профиль и пара».") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            TextButton(onClick = viewModel::saveMyNickname, modifier = Modifier.align(Alignment.End)) { Text("Сохранить") }
                        }
                    }
                }

                // ---- Уведомления ----
                SectionTitle("Проверка уведомлений")
                DuoCard(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    Text("«Подпихнуть» в свою сторону", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (s.dev.fakePartner && !s.hasRealPartner) {
                            "Создаст задачу «${DevViewModel.TEST_TASK_TITLE}» на вас и подпихнёт её от имени ${DevFakePartner.NAME} — уведомление придёт так же, как от настоящего партнёра. Повторное нажатие подпихивает ту же задачу ещё раз."
                        } else {
                            "Включите тестовую половинку выше — тогда она сможет «подпихнуть» вас."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    DuoPrimaryButton(
                        text = "👉 Подпихни меня, ${DevFakePartner.NAME.substringBefore(" ")}",
                        onClick = viewModel::nudgeMeFromFakePartner,
                        enabled = s.dev.fakePartner && !s.hasRealPartner,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = viewModel::seedHomeFromFakePartner,
                        enabled = s.dev.fakePartner && !s.hasRealPartner,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("🏡 Пусть ${DevFakePartner.NAME.substringBefore(" ")} наполнит дом примерами") }
                    Text(
                        "Добавит от её имени несколько покупок, запасов (еда, бытовое, аптечка), статей вики, дел по дому и дат — чтобы увидеть чужие записи на одном телефоне. Повтор не дублирует.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Тестовое уведомление в канал", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            DuoNotificationChannels.NUDGE_URGENT to "Срочно",
                            DuoNotificationChannels.POKE to "Тык",
                            DuoNotificationChannels.POKE_LOVE to "Тык — нежности",
                            DuoNotificationChannels.ETA_HOME to "Еду домой",
                            DuoNotificationChannels.PARCEL_READY to "Посылки",
                            DuoNotificationChannels.TIMERS to "Таймеры",
                            DuoNotificationChannels.PAYMENTS to "Платежи",
                            DuoNotificationChannels.HOUSE to "Дом",
                            DuoNotificationChannels.GENERAL to "Общие",
                        ).forEach { (ch, label) ->
                            OutlinedButton(onClick = { viewModel.showTestNotification(ch) }) { Text(label, maxLines = 1) }
                        }
                    }
                }

                // ---- Состояние ----
                SectionTitle("Состояние приложения")
                DuoCard(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    Text(
                        "Пока идёт разработка (до Фазы 3) каждая новая сборка сама сбрасывает состояние на телефоне. " +
                            "Здесь то же самое можно сделать вручную. Аккаунт и данные на сервере остаются — просто войдите снова.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.weight(1f)) { Text("Сбросить всё", maxLines = 1) }
                        OutlinedButton(onClick = viewModel::signOut, modifier = Modifier.weight(1f)) { Text("Выйти", maxLines = 1) }
                    }
                }

                // ---- Информация ----
                SectionTitle("Информация")
                DuoCard(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    Text(viewModel.infoText(), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { clipboard.setText(AnnotatedString(viewModel.infoText())) }, modifier = Modifier.align(Alignment.End)) { Text("Скопировать") }
                }

                // ---- Последний сбой ----
                SectionTitle("Последний сбой")
                DuoCard(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    val crash = s.lastCrash
                    if (crash == null) {
                        Text("Сбоев не зафиксировано 🎉", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(crash.take(1200), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = viewModel::clearCrash) { Text("Очистить") }
                            TextButton(onClick = { clipboard.setText(AnnotatedString(crash)) }) { Text("Скопировать") }
                        }
                    }
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Сбросить состояние?") },
            text = { Text("Приложение выйдет из аккаунта, сотрёт настройки и кэш на этом телефоне и перезапустится. Данные на сервере останутся.") },
            confirmButton = { TextButton(onClick = { confirmReset = false; viewModel.resetAndRestart() }) { Text("Сбросить") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Отмена") } },
        )
    }
}
