package app.duo.home.ui.house

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.EmptyState
import app.duo.home.core.designsystem.LoadingState
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.Dates
import app.duo.home.data.model.WikiArticle
import java.time.LocalDate

/** Вкладка «Дом» (Фаза 9): семейная вики, ТО дома и радар важных дат. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseScreen(contentPadding: PaddingValues, viewModel: HouseViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        if (s.loading) {
            LoadingState()
            return@DuoScreenContainer
        }
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    DuoHeadline("Дом", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                }
                ScrollableTabRow(selectedTabIndex = s.tab.ordinal, edgePadding = 8.dp, containerColor = Color.Transparent, contentColor = DuoTheme.style.accent) {
                    HouseTab.entries.forEach { t ->
                        val badge = when (t) {
                            HouseTab.WIKI -> 0
                            HouseTab.MAINTENANCE -> s.overdueCount
                            HouseTab.DATES -> s.soonDatesCount
                        }
                        Tab(
                            selected = s.tab == t,
                            onClick = { viewModel.setTab(t) },
                            text = { Text(if (badge > 0) "${t.title} · $badge" else t.title, maxLines = 1) },
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                when (s.tab) {
                    HouseTab.WIKI -> WikiList(s, viewModel)
                    HouseTab.MAINTENANCE -> MaintenanceList(s, viewModel)
                    HouseTab.DATES -> DatesList(s, viewModel)
                }
            }
            FloatingActionButton(
                onClick = {
                    when (s.tab) {
                        HouseTab.WIKI -> viewModel.editWiki(null)
                        HouseTab.MAINTENANCE -> viewModel.editMaintenance(null)
                        HouseTab.DATES -> viewModel.editDate(null)
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                containerColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onPrimaryContainer,
            ) { Icon(Icons.Filled.Add, contentDescription = "Добавить") }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }

    s.openWiki?.let { a -> WikiArticleSheet(article = a, me = s.me, partner = s.partner, onDismiss = { viewModel.openWiki(null) }, onEdit = { viewModel.editWiki(a) }) }
    s.editingWiki?.let { a -> WikiEditorSheet(initial = a, onDismiss = viewModel::closeWikiEditor, onSave = viewModel::saveWiki, onDelete = viewModel::deleteWiki) }
    s.editingMaintenance?.let { m -> MaintenanceEditorSheet(initial = m, onDismiss = viewModel::closeMaintenanceEditor, onSave = viewModel::saveMaintenance, onDelete = viewModel::deleteMaintenance) }
    s.editingDate?.let { d -> DateEditorSheet(initial = d, onDismiss = viewModel::closeDateEditor, onSave = viewModel::saveDate, onDelete = viewModel::deleteDate) }
}

// ---------------------------------------------------------------- Вики

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WikiList(s: HouseUiState, viewModel: HouseViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "search") {
            OutlinedTextField(
                value = s.wikiQuery,
                onValueChange = viewModel::setWikiQuery,
                placeholder = { Text("Размер обуви, пароль Wi-Fi, номер полиса…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = { if (s.wikiQuery.isNotEmpty()) IconButton(onClick = { viewModel.setWikiQuery("") }) { Icon(Icons.Filled.Close, contentDescription = "Очистить") } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WikiCategories.all.forEach { c ->
                    val n = s.wikiCounts[c] ?: 0
                    FilterChip(
                        selected = s.wikiCategory == c,
                        onClick = { viewModel.setWikiCategory(c) },
                        label = { Text(if (n > 0) "${WikiCategories.emoji(c)} $c · $n" else "${WikiCategories.emoji(c)} $c", maxLines = 1) },
                    )
                }
            }
        }
        if (s.wiki.isEmpty()) {
            item(key = "empty") {
                if (s.wikiQuery.isBlank() && s.wikiCategory == null) {
                    EmptyState(
                        emoji = "📚",
                        title = "Семейная вики пуста",
                        hint = "Всё, что вы вечно переспрашиваете друг у друга: размеры, пароль от Wi-Fi, номера документов, аллергии, где лежит отвёртка. С чего начать:",
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp), modifier = Modifier.fillMaxWidth()) {
                        WikiCategories.starters.forEach { (title, cat) ->
                            SuggestionChip(onClick = { viewModel.newWikiFromStarter(title, cat) }, label = { Text("${WikiCategories.emoji(cat)} $title", maxLines = 1) })
                        }
                    }
                } else {
                    EmptyState(emoji = "🔍", title = "Ничего не нашли", hint = "Попробуйте другое слово или снимите фильтр раздела.")
                }
            }
        }
        val grouped = s.wiki.groupBy { it.category.ifBlank { WikiCategories.OTHER } }
        grouped.forEach { (cat, list) ->
            item(key = "cat_$cat") {
                DuoLabel("${WikiCategories.emoji(cat)} $cat · ${list.size}", modifier = Modifier.padding(top = 8.dp, bottom = 2.dp), color = DuoTheme.style.accent)
            }
            items(list, key = { it.id }) { a -> WikiRow(a, onClick = { viewModel.openWiki(a) }) }
        }
    }
}

@Composable
private fun WikiRow(a: WikiArticle, onClick: () -> Unit) {
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Text(a.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (a.content.isNotBlank()) {
            Text(
                a.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------- ТО дома

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaintenanceList(s: HouseUiState, viewModel: HouseViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (s.maintenance.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    emoji = "🧰",
                    title = "ТО дома",
                    hint = "Регулярные дела с интервалом: фильтры, чистка техники, показания счётчиков. Нажали «Сделано» — следующий срок посчитается сам.",
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp), modifier = Modifier.fillMaxWidth()) {
                    MaintenancePresets.all.forEach { (title, days) ->
                        SuggestionChip(onClick = { viewModel.newMaintenanceFromPreset(title, days) }, label = { Text(title, maxLines = 1) })
                    }
                }
            }
        }
        val overdue = s.maintenance.filter { it.overdue || it.daysLeft == 0L }
        val soon = s.maintenance.filter { it.dueSoon && it.daysLeft != 0L }
        val later = s.maintenance.filter { !it.overdue && !it.dueSoon }
        listOf("Пора" to overdue, "На этой неделе" to soon, "Позже" to later).forEach { (title, list) ->
            if (list.isNotEmpty()) {
                item(key = "mh_$title") {
                    DuoLabel(
                        "$title · ${list.size}",
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        color = if (title == "Пора") MaterialTheme.colorScheme.error else DuoTheme.style.accent,
                    )
                }
                items(list, key = { it.item.id }) { row ->
                    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = { viewModel.editMaintenance(row.item) }, contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    buildString {
                                        append(HouseViewModel.daysLabel(row.daysLeft))
                                        append(" · ").append(HouseViewModel.intervalLabel(row.item.intervalDays))
                                        if (row.item.lastDoneAt > 0) append(" · было ").append(Dates.human(Dates.toIso(Dates.epochMillisToLocalDate(row.item.lastDoneAt))))
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when { row.overdue -> MaterialTheme.colorScheme.error; row.dueSoon -> DuoTheme.style.accent; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(onClick = { viewModel.markMaintenanceDone(row.item) }) { Text("Сделано ✓") }
                        }
                    }
                }
            }
        }
        if (s.maintenance.isNotEmpty()) {
            item(key = "presets") {
                DuoLabel("Добавить из заготовок", modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                val have = s.maintenance.map { it.item.title.lowercase() }.toSet()
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MaintenancePresets.all.filter { it.first.lowercase() !in have }.forEach { (title, days) ->
                        SuggestionChip(onClick = { viewModel.newMaintenanceFromPreset(title, days) }, label = { Text(title, maxLines = 1) })
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Даты

@Composable
private fun DatesList(s: HouseUiState, viewModel: HouseViewModel) {
    val today = remember { LocalDate.now() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "builtin") {
            // Встроенные даты из профилей: дни рождения и годовщина — их меняют в «Профиль и пара».
            val builtin = app.duo.home.ui.home.DashboardViewModel.upcomingEvents(today, s.me, s.partner, s.family, emptyList())
            if (builtin.isNotEmpty()) {
                DuoLabel("Из профиля", modifier = Modifier.padding(bottom = 2.dp), color = DuoTheme.style.accent)
                builtin.forEach { e ->
                    DuoCard(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e.emoji, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${Dates.human(Dates.toIso(e.date))} · ${HouseViewModel.daysLabel(e.daysLeft)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        if (s.dates.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    emoji = "📅",
                    title = "Радар дат",
                    hint = "Дни рождения родных, годовщины, праздники, сроки документов и отсчёты до событий. Напомним заранее — за сколько дней, выбираете сами.",
                )
            }
        } else {
            item(key = "mine_h") { DuoLabel("Наши даты · ${s.dates.size}", modifier = Modifier.padding(top = 4.dp, bottom = 2.dp), color = DuoTheme.style.accent) }
            items(s.dates, key = { it.date.id }) { row ->
                val soon = (row.daysLeft ?: Long.MAX_VALUE) <= 7
                DuoCard(modifier = Modifier.fillMaxWidth(), onClick = { viewModel.editDate(row.date) }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(row.kind.emoji, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                row.date.title + (row.years?.let { " · $it ${app.duo.home.ui.home.DashboardViewModel.pluralYears(it)}" } ?: ""),
                                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                buildString {
                                    append(row.next?.let { Dates.human(Dates.toIso(it)) } ?: Dates.human(row.date.date))
                                    append(" · ").append(if (row.next == null) "уже прошло" else HouseViewModel.daysLabel(row.daysLeft))
                                    if (row.date.repeatYearly) append(" · ежегодно")
                                    if (row.date.note.isNotBlank()) append(" · ").append(row.date.note)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (soon) DuoTheme.style.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
