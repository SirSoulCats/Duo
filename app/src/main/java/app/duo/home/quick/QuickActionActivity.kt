package app.duo.home.quick

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.MainActivity
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.SmartClipboard
import app.duo.home.data.preferences.AppearancePreferences
import app.duo.home.ui.home.StatusPresets
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import javax.inject.Inject

/**
 * Маленькое окно поверх любого приложения: статус, быстрое добавление, захват буфера.
 * Открывается плитками шторки, виджетом и аппаратной кнопкой. Тема — как в Duo.
 */
@AndroidEntryPoint
class QuickActionActivity : ComponentActivity() {

    @Inject lateinit var appearance: AppearancePreferences
    private val viewModel: QuickActionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // «Поделиться → Duo» (ACTION_SEND): текст приходит напрямую, буфер не читаем.
        val sharedText = if (intent?.action == Intent.ACTION_SEND) intent?.getStringExtra(Intent.EXTRA_TEXT) else null
        val action = if (sharedText != null) QuickAction.CAPTURE else QuickAction.byId(intent?.getStringExtra(EXTRA_ACTION))
        if (sharedText != null) viewModel.analyzeText(sharedText, fromShare = true)
        setContent {
            var settings by remember { mutableStateOf<app.duo.home.core.theme.AppearanceSettings?>(null) }
            LaunchedEffect(Unit) { appearance.settings.collectLatest { settings = it } }
            val current = settings ?: return@setContent
            DuoTheme(settings = current) {
                QuickSheet(action = action, viewModel = viewModel, onClose = { finish() }, onOpenApp = { tab -> openApp(tab) })
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Буфер обмена читается только когда окно в фокусе (Android 10+);
        // приход из ACTION_SEND уже разобран в onCreate — буфер не трогаем.
        val fromShare = intent?.action == Intent.ACTION_SEND
        if (hasFocus && !fromShare && QuickAction.byId(intent?.getStringExtra(EXTRA_ACTION)) == QuickAction.CAPTURE) {
            viewModel.readClipboard()
        }
    }

    private fun openApp(tab: String) {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MainActivity.EXTRA_DEEP_LINK, tab))
        finish()
    }

    companion object {
        const val EXTRA_ACTION = "app.duo.home.extra.QUICK_ACTION"
    }
}

@Composable
private fun QuickSheet(action: QuickAction, viewModel: QuickActionViewModel, onClose: () -> Unit, onOpenApp: (String) -> Unit) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(s.done) {
        s.done?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show(); onClose() }
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp).navigationBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${action.emoji}  ${action.title}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (s.busy) CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
                }
                Spacer(Modifier.height(10.dp))
                when {
                    s.error != null -> {
                        Text(s.error!!, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(8.dp))
                        Row { TextButton(onClick = { onOpenApp("today") }) { Text("Открыть Duo") }; TextButton(onClick = onClose) { Text("Закрыть") } }
                    }
                    s.me == null -> Text("Секундочку…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    action == QuickAction.STATUS -> StatusContent(s, viewModel)
                    action == QuickAction.QUICK_ADD -> QuickAddContent(s, viewModel)
                    action == QuickAction.CAPTURE -> CaptureContent(s, viewModel, onOpenApp)
                }
            }
        }
    }
}

@Composable
private fun StatusContent(s: QuickUiState, vm: QuickActionViewModel) {
    var eta by remember { mutableStateOf<Int?>(null) }
    val current = s.myStatus
    if (current != null && current.emoji.isNotBlank()) {
        Text("Сейчас: ${current.emoji} ${current.statusText}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
    }
    if (eta == null) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusPresets.forEach { p ->
                FilterChip(
                    selected = current?.statusText == p.text,
                    onClick = { if (p.text == "Еду домой") eta = 30 else vm.setStatus(p.emoji, p.text) },
                    label = { Text("${p.emoji} ${p.text}") },
                )
            }
        }
    } else {
        Text("🚗 Буду дома через…", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(10, 15, 20, 30, 45, 60, 90).forEach { m ->
                FilterChip(selected = eta == m, onClick = { eta = m }, label = { Text(if (m < 60) "$m мин" else if (m == 60) "1 ч" else "1,5 ч") })
            }
        }
        Spacer(Modifier.height(10.dp))
        Row {
            Button(onClick = { vm.setStatus("🚗", "Еду домой", eta) }, enabled = !s.busy) { Text("Еду, буду через ${eta} мин") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { eta = null }) { Text("Назад") }
        }
    }
}

@Composable
private fun QuickAddContent(s: QuickUiState, vm: QuickActionViewModel) {
    var text by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("task") }
    var forPartner by remember { mutableStateOf(false) }
    var today by remember { mutableStateOf(true) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = mode == "task", onClick = { mode = "task" }, label = { Text("✅ Задача") })
        FilterChip(selected = mode == "shop", onClick = { mode = "shop" }, label = { Text("🛒 Покупка") })
    }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = text, onValueChange = { text = it.take(120) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text(if (mode == "task") "Задача" else "Покупка") },
        placeholder = { Text(if (mode == "task") "Например: вынести мусор" else "Например: молоко 2 л") },
        trailingIcon = {
            app.duo.home.core.voice.VoiceMicIcon(
                onText = { raw ->
                    text = raw.take(120)
                    if (mode == "shop") {
                        // 🎤 Ф11: покупки голосом добавляются сразу списком (сроки из отдела).
                        vm.addShoppingVoice(raw)
                    } else {
                        vm.polishVoice(raw) { polished -> text = polished.take(120) }
                    }
                },
                onError = { vm.showVoiceError(it) },
            )
        },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
    )
    if (mode == "task") {
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !forPartner, onClick = { forPartner = false }, label = { Text("Мне") })
            s.partner?.let { p -> FilterChip(selected = forPartner, onClick = { forPartner = true }, label = { Text(p.customNicknameByPartner.ifBlank { p.displayName }.ifBlank { "Партнёру" }) }) }
            FilterChip(selected = today, onClick = { today = !today }, label = { Text("Сегодня") })
        }
    }
    Spacer(Modifier.height(10.dp))
    Button(onClick = { if (mode == "task") vm.addTask(text, forPartner, today) else vm.addShopping(text) }, enabled = text.isNotBlank() && !s.busy, modifier = Modifier.fillMaxWidth()) {
        Text(if (mode == "task") "Добавить задачу" else "В список покупок")
    }
}

@Composable
private fun CaptureContent(s: QuickUiState, vm: QuickActionViewModel, onOpenApp: (String) -> Unit) {
    when (val c = s.clipboard) {
        is SmartClipboard.Insight.Link -> {
            Text("🔗 ${c.host}", style = MaterialTheme.typography.titleMedium)
            Text(c.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            Text("Категория: ${c.category}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Row { Button(onClick = { vm.saveLink(c) }, enabled = !s.busy) { Text("Сохранить ссылку") }; Spacer(Modifier.width(8.dp)); TextButton(onClick = { vm.saveAsTask(c.raw) }) { Text("Как задачу") } }
        }
        is SmartClipboard.Insight.Promo -> {
            var shop by remember(c.code, c.raw) { mutableStateOf(c.shop) }
            Text("🎟️ Похоже на промокод: ${c.code}", style = MaterialTheme.typography.titleMedium)
            val extras = listOf(c.shop, c.discount).filter { it.isNotBlank() }.joinToString(" · ")
            if (extras.isNotBlank()) {
                Text(extras, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = shop, onValueChange = { shop = it.take(40) }, singleLine = true, label = { Text("Магазин") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Button(onClick = { vm.savePromo(c, shop) }, enabled = !s.busy) { Text("Сохранить промокод") }
        }
        else -> {
            Text(
                when {
                    s.clipboardEmpty && s.fromShare -> "В общем тексте нет ссылки или промокода."
                    s.clipboardEmpty -> "В буфере нет ссылки или промокода. Скопируйте что-нибудь и нажмите плитку ещё раз."
                    else -> "Читаем буфер обмена…"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { onOpenApp("today") }) { Text("Открыть Duo") }
        }
    }
}
