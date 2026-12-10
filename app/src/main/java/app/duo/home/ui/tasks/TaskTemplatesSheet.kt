package app.duo.home.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.EmptyState
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.model.Member
import app.duo.home.data.model.TaskTemplate

/** Список шаблонов задач: нажатие — применить (откроется редактор со сроком и исполнителем), корзина — удалить. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskTemplatesSheet(
    templates: List<TaskTemplate>,
    me: Member?,
    partner: Member?,
    onDismiss: () -> Unit,
    onApply: (TaskTemplate) -> Unit,
    onDelete: (TaskTemplate) -> Unit,
    onCreateNew: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmDelete by remember { mutableStateOf<TaskTemplate?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Шаблоны задач", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Заготовки без срока и исполнителя — их выбираете при применении",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onCreateNew) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Новый")
                }
            }
            Spacer(Modifier.height(8.dp))
            if (templates.isEmpty()) {
                EmptyState(
                    emoji = DuoTheme.style.animalTheme?.emoji ?: "🔖",
                    title = "Шаблонов пока нет",
                    hint = "Откройте любую задачу (или создайте новую) и нажмите «Сохранить как шаблон». Название, заметка, приоритет, теги, подзадачи и повтор сохранятся; срок и исполнителя будете выбирать каждый раз.",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
                Spacer(Modifier.height(24.dp))
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(templates, key = { it.id }, contentType = { "template" }) { t ->
                        val author = when (t.createdByUid) {
                            me?.uid -> me
                            partner?.uid -> partner
                            else -> null
                        }
                        DuoCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onApply(t) },
                            contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (t.priority > 0) {
                                            Text(priorityFlag(t.priority), style = MaterialTheme.typography.bodyMedium)
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (t.notes.isNotBlank()) {
                                        Text(t.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    val meta = buildList {
                                        if (t.repeatRule != "none") add(repeatLabel(t.repeatRule) + if (t.rotate) " · по очереди" else "")
                                        if (t.subtasks.isNotEmpty()) add("${t.subtasks.size} шаг(а)")
                                        t.tags.forEach { add("#$it") }
                                        if (t.useCount > 0) add("использован ${t.useCount}×")
                                    }
                                    if (meta.isNotEmpty()) {
                                        Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                        if (author != null) {
                                            DuoAvatar(name = author.displayName, avatarBase64 = author.avatarBase64Webp, colorHex = author.avatarColorHex, size = 18.dp)
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text(
                                            "создал(а) " + when {
                                                author == null -> "—"
                                                author.uid == me?.uid -> "вы"
                                                else -> author.customNicknameByPartner.ifBlank { author.displayName }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = DuoTheme.style.accent,
                                        )
                                    }
                                }
                                IconButton(onClick = { confirmDelete = t }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Удалить шаблон", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Удалить шаблон?") },
            text = { Text("«${t.title}» исчезнет из шаблонов у обоих. Уже созданные задачи останутся.") },
            confirmButton = { TextButton(onClick = { onDelete(t); confirmDelete = null }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Отмена") } },
        )
    }
}
