package app.duo.home.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.data.dev.DevFakePartner
import app.duo.home.data.model.Member
import app.duo.home.data.model.PokePreset
import app.duo.home.data.model.PokePresets

/**
 * «Тыкнуть» партнёра: готовые фразы по группам (внимание / нежности / срочно) или своё сообщение.
 * Вид тыка выбирает канал уведомления — на Nothing Phone к каждому можно привязать свой Glyph-паттерн.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PokeSheet(
    partner: Member,
    onDismiss: () -> Unit,
    onSend: (emoji: String, text: String, kind: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val name = partner.customNicknameByPartner.ifBlank { partner.displayName }
    val fake = DevFakePartner.isFake(partner.uid)
    var selected by rememberSaveable { mutableStateOf<Int?>(null) } // индекс в PokePresets.all
    var custom by rememberSaveable { mutableStateOf("") }
    var customKind by rememberSaveable { mutableStateOf(PokePresets.ATTENTION) }
    val presets = PokePresets.all

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DuoAvatar(name = partner.displayName, avatarBase64 = partner.avatarBase64Webp, colorHex = partner.avatarColorHex, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Тыкнуть $name", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (fake) "Тестовая половинка: тык придёт на этот же телефон — удобно проверить уведомление и Glyph." else "Короткое уведомление на телефон $name — чтобы обратить внимание.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            PresetGroup("Внимание", PokePresets.attention, presets, selected) { selected = it; custom = "" }
            PresetGroup("Нежности", PokePresets.love, presets, selected) { selected = it; custom = "" }
            PresetGroup("Срочно", PokePresets.urgent, presets, selected) { selected = it; custom = "" }

            Spacer(Modifier.height(8.dp))
            DuoLabel("Своё сообщение")
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = custom,
                onValueChange = { custom = it.take(80); if (it.isNotBlank()) selected = null },
                placeholder = { Text("Например: «Забери посылку, код 1234»") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                supportingText = { Text("${custom.length}/80") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (custom.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = customKind == PokePresets.ATTENTION, onClick = { customKind = PokePresets.ATTENTION }, label = { Text("👋 Обычный") })
                    FilterChip(selected = customKind == PokePresets.LOVE, onClick = { customKind = PokePresets.LOVE }, label = { Text("💛 Нежный") })
                    FilterChip(selected = customKind == PokePresets.URGENT, onClick = { customKind = PokePresets.URGENT }, label = { Text("🚨 Срочный") })
                }
            }

            Spacer(Modifier.height(14.dp))
            val chosen: PokePreset? = selected?.let { presets.getOrNull(it) }
            val label = when {
                custom.isNotBlank() -> "Отправить «${custom.trim()}»"
                chosen != null -> "Отправить «${chosen.emoji} ${chosen.text}»"
                else -> "Выберите фразу или напишите свою"
            }
            DuoPrimaryButton(
                text = label,
                enabled = custom.isNotBlank() || chosen != null,
                onClick = {
                    if (custom.isNotBlank()) {
                        val emoji = when (customKind) { PokePresets.LOVE -> "💛"; PokePresets.URGENT -> "🚨"; else -> "👋" }
                        onSend(emoji, custom.trim(), customKind)
                    } else if (chosen != null) {
                        onSend(chosen.emoji, chosen.text, chosen.kind)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Три канала уведомлений — «Тык», «Тык — нежности» и «Срочно»: на Nothing Phone в настройках Glyph каждому можно задать свой световой паттерн; вибрация тоже разная.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetGroup(title: String, group: List<PokePreset>, all: List<PokePreset>, selected: Int?, onSelect: (Int) -> Unit) {
    DuoLabel(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        group.forEach { p ->
            val idx = all.indexOf(p)
            FilterChip(selected = selected == idx, onClick = { onSelect(idx) }, label = { Text("${p.emoji} ${p.text}", maxLines = 1) })
        }
    }
    Spacer(Modifier.height(6.dp))
}
