package app.duo.home.ui.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import app.duo.home.core.util.Dates
import app.duo.home.core.util.SmartClipboard
import app.duo.home.data.model.Member
import java.time.LocalDate

/** Какой диалог открыт на дашборде. */
sealed interface DashboardDialog {
    data object CustomStatus : DashboardDialog
    data object QuickTask : DashboardDialog
    /** Префилл из авто-парсера: код + магазин/скидка/срок, если парсер их вытащил. */
    data class SavePromo(
        val code: String,
        val shop: String = "",
        val discount: String = "",
        val expiresAt: Long? = null,
    ) : DashboardDialog
    data class SaveLink(val insight: SmartClipboard.Insight.Link) : DashboardDialog
    data object AddDate : DashboardDialog
    /** ✏️ Холст «живой записки» — рисуется в DashboardScreen отдельно (полноэкранный Dialog). */
    data object Doodle : DashboardDialog
    data object Poke : DashboardDialog
    /** «Еду домой»: выбор, через сколько минут буду. */
    data object Eta : DashboardDialog
}

@Composable
fun DashboardDialogs(
    dialog: DashboardDialog?,
    me: Member?,
    partner: Member?,
    onDismiss: () -> Unit,
    onStatus: (emoji: String, text: String) -> Unit,
    onQuickTask: (title: String, assigneeUid: String, dueToday: Boolean) -> Unit,
    onPromo: (shop: String, code: String, discount: String, expires: LocalDate?) -> Unit,
    onLink: (url: String, category: String, title: String) -> Unit,
    onDate: (title: String, date: LocalDate, yearly: Boolean) -> Unit,
    onPoke: (emoji: String, text: String, kind: String) -> Unit = { _, _, _ -> },
    onEta: (minutes: Int) -> Unit = {},
) {
    when (dialog) {
        null -> Unit
        DashboardDialog.Eta -> EtaDialog(onDismiss, onEta)
        DashboardDialog.Poke -> if (partner != null) PokeSheet(partner, onDismiss, onPoke) else onDismiss()
        DashboardDialog.CustomStatus -> CustomStatusDialog(onDismiss, onStatus)
        DashboardDialog.QuickTask -> QuickTaskDialog(me, partner, onDismiss, onQuickTask)
        is DashboardDialog.SavePromo -> SavePromoDialog(
            initialCode = dialog.code,
            initialShop = dialog.shop,
            initialDiscount = dialog.discount,
            initialExpiresAt = dialog.expiresAt,
            onDismiss = onDismiss,
            onSave = onPromo,
        )
        is DashboardDialog.SaveLink -> SaveLinkDialog(dialog.insight, onDismiss, onLink)
        DashboardDialog.AddDate -> AddDateDialog(onDismiss, onDate)
        DashboardDialog.Doodle -> Unit // холст рисует DashboardScreen
    }
}

private val EtaPresets = listOf(10, 15, 20, 30, 45, 60, 90)

@Composable
private fun EtaDialog(onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var minutes by rememberSaveable { mutableStateOf(30) }
    var custom by rememberSaveable { mutableStateOf("") }
    val value = custom.toIntOrNull()?.takeIf { it in 1..600 } ?: minutes
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🚗 Еду домой") },
        text = {
            Column {
                Text("Через сколько будете дома? Партнёр увидит обратный отсчёт и получит уведомление.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EtaPresets.forEach { m ->
                        FilterChip(selected = custom.isBlank() && minutes == m, onClick = { minutes = m; custom = "" }, label = { Text(if (m < 60) "$m мин" else if (m == 60) "1 ч" else "1,5 ч") })
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it.filter(Char::isDigit).take(3) },
                    label = { Text("Или своё, минут") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value) }) { Text("Буду через $value мин") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

private val StatusEmojis = listOf("🏠", "💼", "🚗", "🛒", "🍳", "😴", "🏃", "❤️", "☕", "📚", "🎮", "🤒", "✈️", "🎉")

@Composable
private fun CustomStatusDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var emoji by rememberSaveable { mutableStateOf("❤️") }
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Мой статус") },
        text = {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusEmojis.forEach { e -> FilterChip(selected = emoji == e, onClick = { emoji = e }, label = { Text(e) }) }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(60) },
                    label = { Text("Что происходит?") },
                    placeholder = { Text("Задержусь на работе до 20:00") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(emoji, text) }, enabled = text.isNotBlank()) { Text("Отметить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun QuickTaskDialog(me: Member?, partner: Member?, onDismiss: () -> Unit, onSave: (String, String, Boolean) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var assignee by rememberSaveable { mutableStateOf(me?.uid.orEmpty()) }
    var today by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Быстрая задача") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Что нужно сделать?") },
                    placeholder = { Text("Вынести мусор") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Text("Кто делает", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = assignee == me?.uid, onClick = { assignee = me?.uid.orEmpty() }, label = { Text("Я") })
                    if (partner != null) {
                        FilterChip(selected = assignee == partner.uid, onClick = { assignee = partner.uid }, label = { Text(partner.customNicknameByPartner.ifBlank { partner.displayName }, maxLines = 1) })
                    }
                    FilterChip(selected = assignee.isEmpty(), onClick = { assignee = "" }, label = { Text("Вместе") })
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = today, onCheckedChange = { today = it })
                    Text("Срок — сегодня", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(title, assignee, today) }, enabled = title.isNotBlank()) { Text("Добавить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SavePromoDialog(
    initialCode: String,
    initialShop: String = "",
    initialDiscount: String = "",
    initialExpiresAt: Long? = null,
    onDismiss: () -> Unit,
    onSave: (String, String, String, LocalDate?) -> Unit,
) {
    var shop by rememberSaveable { mutableStateOf(initialShop) }
    var code by rememberSaveable { mutableStateOf(initialCode) }
    var discount by rememberSaveable { mutableStateOf(initialDiscount) }
    var expires by rememberSaveable {
        mutableStateOf(initialExpiresAt?.let {
            Dates.toIso(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        })
    }
    var showPicker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сохранить промокод") },
        text = {
            Column {
                OutlinedTextField(value = shop, onValueChange = { shop = it.take(40) }, label = { Text("Магазин / сервис") }, placeholder = { Text("Ozon") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = code, onValueChange = { code = it.take(40).uppercase() }, label = { Text("Код") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = discount, onValueChange = { discount = it.take(40) }, label = { Text("Скидка (необязательно)") }, placeholder = { Text("−15 % на первый заказ") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(expires?.let { "Действует до ${Dates.human(it)}" } ?: "Срок действия (необязательно)", maxLines = 1)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(shop, code, discount, Dates.fromIso(expires)) }, enabled = code.isNotBlank()) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (showPicker) {
        DuoDatePickerDialog(initial = Dates.fromIso(expires), onDismiss = { showPicker = false }) { expires = it?.let(Dates::toIso); showPicker = false }
    }
}

private val LinkCategories = listOf("рецепт", "свидание", "покупка", "мем", "другое")

@Composable
private fun SaveLinkDialog(insight: SmartClipboard.Insight.Link, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var category by rememberSaveable { mutableStateOf(insight.category) }
    var title by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сохранить ссылку") },
        text = {
            Column {
                Text(insight.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinkCategories.forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) }) }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text("Подпись (необязательно)") },
                    placeholder = { Text("Паста с креветками на субботу") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(insight.url, category, title) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun AddDateDialog(onDismiss: () -> Unit, onSave: (String, LocalDate, Boolean) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf<String?>(null) }
    var yearly by rememberSaveable { mutableStateOf(true) }
    var showPicker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Важная дата") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(60) },
                    label = { Text("Что за дата?") },
                    placeholder = { Text("День рождения мамы") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(date?.let { Dates.human(it) } ?: "Выбрать дату", maxLines = 1)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = yearly, onCheckedChange = { yearly = it })
                    Text("Повторять каждый год", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { Dates.fromIso(date)?.let { onSave(title, it, yearly) } }, enabled = title.isNotBlank() && date != null) { Text("Добавить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (showPicker) {
        DuoDatePickerDialog(initial = Dates.fromIso(date), onDismiss = { showPicker = false }) { date = it?.let(Dates::toIso); showPicker = false }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuoDatePickerDialog(initial: LocalDate?, onDismiss: () -> Unit, onPicked: (LocalDate?) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial?.let(Dates::localDateToUtcMillis))
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onPicked(state.selectedDateMillis?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate() }) }) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    ) { DatePicker(state = state) }
}
