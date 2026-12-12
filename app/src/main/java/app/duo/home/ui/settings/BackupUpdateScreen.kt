package app.duo.home.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoScreenContainer

/**
 * «Бэкап и обновления» (v0.8.3): экспорт/импорт JSON-бэкапа семьи + проверка
 * новых версий через GitHub Releases API.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BackupUpdateScreen(onBack: () -> Unit, viewModel: BackupUpdateViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val exportFile by viewModel.exportFile.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importFrom(it) }
    }

    DuoScreenContainer(kind = BackgroundKind.PLAIN) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                TopAppBar(
                    title = { DuoHeadline("Бэкап и обновления", style = MaterialTheme.typography.titleLarge, rows = 8) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // ---------------- Бэкап
                DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    DuoLabel("Резервная копия семьи")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Полный JSON-бэкап: профили, задачи, покупки, финансы, рецепты, вики, документы и остальные данные семьи. " +
                            "Импорт применяется только к текущей паре — чужие семьи недоступны.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = viewModel::export, modifier = Modifier.weight(1f)) { Text("Экспорт JSON") }
                        OutlinedButton(
                            onClick = { pickFile.launch(arrayOf("application/json", "text/*", "*/*")) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Импорт из файла") }
                    }
                    if (exportFile != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Файл: ${exportFile?.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                viewModel.shareIntent()?.let { intent ->
                                    context.startActivity(Intent.createChooser(intent, "Отправить бэкап Duo"))
                                }
                            }) { Text("Поделиться") }
                        }
                    }
                }

                // ---------------- Обновления
                DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    DuoLabel("Авто-обновление")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Текущая сборка: ${viewModel.currentVersion}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = viewModel::checkUpdate, enabled = update !is BackupUpdateViewModel.UpdateCheck.Checking) {
                        if (update is BackupUpdateViewModel.UpdateCheck.Checking) {
                            CircularProgressIndicator(Modifier.height(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("Проверяем…")
                        } else {
                            Text("Проверить обновления")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    when (val u = update) {
                        is BackupUpdateViewModel.UpdateCheck.Found -> {
                            Text(
                                "Доступна новая версия ${u.latest.tagName} 🎉",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(6.dp))
                            TextButton(onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u.latest.htmlUrl)))
                                }
                            }) { Text("Открыть страницу релиза") }
                            if (u.latest.body.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    u.latest.body.take(600),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        BackupUpdateViewModel.UpdateCheck.UpToDate -> Text(
                            "Установлена последняя версия ✅",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        BackupUpdateViewModel.UpdateCheck.Failed -> Text(
                            "Не удалось проверить: нет сети или GitHub недоступен. Попробуйте позже.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        else -> Unit
                    }
                }

                // ---------------- Статус последнего действия
                when (val s = state) {
                    is BackupUpdateViewModel.UiState.Working -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                        Text(s.message, style = MaterialTheme.typography.bodyMedium)
                    }
                    is BackupUpdateViewModel.UiState.Done -> Text(s.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    is BackupUpdateViewModel.UiState.Error -> Text(s.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    BackupUpdateViewModel.UiState.Idle -> Unit
                }
            }
        }
    }
}
