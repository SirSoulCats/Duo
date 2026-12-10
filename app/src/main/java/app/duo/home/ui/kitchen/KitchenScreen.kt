package app.duo.home.ui.kitchen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.EmptyState
import app.duo.home.core.designsystem.LoadingState
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.model.Member
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.ShoppingItem
import java.time.LocalDate

/** Вкладка «Дом» (Фаза 3): список покупок с отделами и режимом «В магазине» + холодильник «Съешь меня скоро». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KitchenScreen(contentPadding: PaddingValues, viewModel: KitchenViewModel = hiltViewModel(), recipesViewModel: RecipesViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val rs by recipesViewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    LaunchedEffect(rs.message) { rs.message?.let { snackbar.showSnackbar(it); recipesViewModel.consumeMessage() } }

    if (s.storeMode) {
        StoreModeScreen(s, viewModel, contentPadding)
        return
    }
    if (rs.cooking != null) {
        CookScreen(rs, recipesViewModel, contentPadding)
        return
    }

    DuoScreenContainer(kind = BackgroundKind.KITCHEN) {
        if (s.loading) {
            LoadingState()
            return@DuoScreenContainer
        }
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    DuoHeadline("Дом", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    if (s.tab == KitchenTab.SHOPPING && s.openCount > 0) {
                        OutlinedButton(onClick = { viewModel.setStoreMode(true) }) {
                            Icon(Icons.Filled.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("В магазине", maxLines = 1)
                        }
                    }
                }
                ScrollableTabRow(selectedTabIndex = s.tab.ordinal, edgePadding = 8.dp, containerColor = androidx.compose.ui.graphics.Color.Transparent, contentColor = DuoTheme.style.accent) {
                    KitchenTab.entries.forEach { t ->
                        val badge = when (t) {
                            KitchenTab.SHOPPING -> s.openCount
                            KitchenTab.PANTRY -> s.soonCount
                            KitchenTab.RECIPES -> 0
                            KitchenTab.MENU -> 0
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
                    KitchenTab.SHOPPING -> ShoppingList(s, viewModel)
                    KitchenTab.PANTRY -> PantryList(s, viewModel)
                    KitchenTab.RECIPES -> RecipesList(rs, recipesViewModel)
                    KitchenTab.MENU -> MenuWeek(rs, recipesViewModel)
                }
            }

            if (s.tab == KitchenTab.PANTRY || s.tab == KitchenTab.RECIPES) {
                FloatingActionButton(
                    onClick = { if (s.tab == KitchenTab.PANTRY) viewModel.openPantry(null) else recipesViewModel.newRecipe() },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                    containerColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onPrimaryContainer,
                ) { Icon(Icons.Filled.Add, contentDescription = "В холодильник") }
            }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }

    if (rs.open != null) RecipeDetailSheet(rs, recipesViewModel)
    rs.editing?.let { editing ->
        RecipeEditorSheet(initial = editing, onDismiss = recipesViewModel::closeEditor, onSave = recipesViewModel::save, onImport = recipesViewModel::askImport)
    }
    rs.importUrl?.let { url ->
        ImportDialog(url = url, importing = rs.importing, onUrl = recipesViewModel::setImportUrl, onImport = recipesViewModel::import, onDismiss = { recipesViewModel.setImportUrlClosed() })
    }
    rs.pickFor?.let { (date, meal) -> MenuPickSheet(date = date, meal = meal, s = rs, viewModel = recipesViewModel) }
    if (rs.catalogOpen) RecipeCatalogSheet(rs, recipesViewModel)
    if (rs.autoMenuOpen) AutoMenuSheet(rs, recipesViewModel)
    if (s.catalogOpen) {
        CatalogSheet(
            inList = (s.sections.flatMap { it.items }).map { it.name.lowercase() }.toSet(),
            onDismiss = { viewModel.setCatalogOpen(false) },
            onAdd = { viewModel.addFromInput(it) },
        )
    }
    s.editingItem?.let { item ->
        ShoppingItemSheet(item = item, onDismiss = { viewModel.openItem(null) }, onSave = viewModel::saveItem, onDelete = viewModel::deleteItem)
    }
    s.editingPantry?.let { item ->
        PantryItemSheet(
            item = item,
            onDismiss = viewModel::closePantry,
            onSave = viewModel::savePantry,
            onEaten = viewModel::removePantry,
            onToShopping = { viewModel.pantryToShopping(it, removeFromPantry = true) },
        )
    }
    if (s.confirmClear) {
        var toPantry by remember { mutableStateOf(true) }
        val perishable = s.bought.count { app.duo.home.data.model.ShoppingCatalog.defaultExpiryDays(it.category) != null }
        AlertDialog(
            onDismissRequest = viewModel::dismissClear,
            title = { Text("Купили ${s.bought.size} ${KitchenViewModel.plural(s.bought.size, "позицию", "позиции", "позиций")}?") },
            text = {
                Column {
                    Text("Отмеченное уйдёт из списка и запомнится для подсказок.")
                    if (perishable > 0) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { toPantry = !toPantry }) {
                            Checkbox(checked = toPantry, onCheckedChange = { toPantry = it })
                            Text("Положить скоропортящееся в холодильник ($perishable) со сроком по умолчанию", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.clearBought(toPantry && perishable > 0) }) { Text("Готово") } },
            dismissButton = { TextButton(onClick = viewModel::dismissClear) { Text("Отмена") } },
        )
    }
}

// ---------------------------------------------------------------- Покупки

@Composable
private fun ShoppingList(s: KitchenUiState, viewModel: KitchenViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            OutlinedTextField(
                value = s.input,
                onValueChange = viewModel::onInput,
                placeholder = { Text("Молоко 2, яйца 10 шт, сыр 300г…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { viewModel.addFromInput() }),
                trailingIcon = {
                    if (s.input.isNotBlank()) {
                        IconButton(onClick = { viewModel.addFromInput() }) { Icon(Icons.Filled.Add, contentDescription = "Добавить") }
                    } else {
                        IconButton(onClick = { viewModel.setCatalogOpen(true) }) { Icon(Icons.Filled.MenuBook, contentDescription = "Каталог") }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (s.suggestions.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.suggestions.forEach { name ->
                        FilterChip(selected = false, onClick = { viewModel.addFromInput(name) }, label = { Text(name, maxLines = 1) })
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        if (s.sections.isEmpty() && s.bought.isEmpty()) {
            item {
                EmptyState(
                    emoji = DuoTheme.style.animalTheme?.emoji ?: "🧺",
                    title = "Список пуст",
                    hint = "Напишите, что купить — количество и единицы поймём сами: «молоко 2», «яйца 10 шт», «фарш 500г». Партнёр увидит список сразу.",
                )
            }
        }

        s.sections.forEach { section ->
            item(key = "dep_" + section.department.name) {
                DuoLabel("${section.department.emoji} ${section.department.name} · ${section.items.size}", modifier = Modifier.padding(top = 8.dp, bottom = 2.dp), color = DuoTheme.style.accent)
            }
            items(section.items, key = { it.id }) { item ->
                ShoppingRow(item = item, me = s.me, partner = s.partner, onToggle = { viewModel.toggle(item) }, onClick = { viewModel.openItem(item) })
            }
        }

        if (s.bought.isNotEmpty()) {
            item(key = "bought_header") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                    DuoLabel("В корзине · ${s.bought.size}", modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::askClear) { Text("Купили ✓") }
                }
            }
            items(s.bought, key = { it.id }) { item ->
                ShoppingRow(item = item, me = s.me, partner = s.partner, onToggle = { viewModel.toggle(item) }, onClick = { viewModel.openItem(item) })
            }
        }
    }
}

@Composable
private fun ShoppingRow(item: ShoppingItem, me: Member?, partner: Member?, onToggle: () -> Unit, onClick: () -> Unit, big: Boolean = false) {
    val who = when {
        item.checked && item.checkedByUid.isNotBlank() -> if (item.checkedByUid == me?.uid) me else partner
        !item.checked && item.addedByUid.isNotBlank() && item.addedByUid != me?.uid -> partner
        else -> null
    }
    DuoCard(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        onClick = onClick,
        contentPadding = PaddingValues(start = 4.dp, end = 12.dp, top = if (big) 6.dp else 2.dp, bottom = if (big) 6.dp else 2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = item.checked, onCheckedChange = { onToggle() }, modifier = if (big) Modifier.size(56.dp) else Modifier)
            Column(Modifier.weight(1f)) {
                Text(
                    item.name,
                    style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                    textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                    color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.note.isNotBlank()) {
                    Text(item.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                item.quantityLabel,
                style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            if (who != null) {
                Spacer(Modifier.width(8.dp))
                DuoAvatar(name = who.displayName, avatarBase64 = who.avatarBase64Webp, colorHex = who.avatarColorHex, size = 22.dp)
            }
        }
    }
}

/** Режим «В магазине»: крупные строки по отделам, прогресс, экран не гаснет, живое уведомление. */
@Composable
private fun StoreModeScreen(s: KitchenUiState, viewModel: KitchenViewModel, contentPadding: PaddingValues) {
    BackHandler { viewModel.setStoreMode(false) }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val total = s.openCount + s.bought.size
    DuoScreenContainer(kind = BackgroundKind.PLAIN) {
        Column(Modifier.fillMaxSize().padding(contentPadding).statusBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column(Modifier.weight(1f)) {
                    DuoHeadline("В магазине", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (s.openCount == 0) "Всё куплено 🎉" else "Осталось ${s.openCount} из $total",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { viewModel.setStoreMode(false) }) { Icon(Icons.Filled.Close, contentDescription = "Выйти из режима") }
            }
            LinearProgressIndicator(
                progress = { if (total == 0) 0f else s.bought.size.toFloat() / total },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = DuoTheme.style.accent,
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                s.sections.forEach { section ->
                    item(key = "sdep_" + section.department.name) {
                        DuoLabel("${section.department.emoji} ${section.department.name}", modifier = Modifier.padding(top = 10.dp, bottom = 2.dp), color = DuoTheme.style.accent)
                    }
                    items(section.items, key = { it.id }) { item ->
                        ShoppingRow(item = item, me = s.me, partner = s.partner, onToggle = { viewModel.toggle(item) }, onClick = { viewModel.toggle(item) }, big = true)
                    }
                }
                if (s.bought.isNotEmpty()) {
                    item(key = "sbought") { DuoLabel("В корзине · ${s.bought.size}", modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)) }
                    items(s.bought, key = { it.id }) { item ->
                        ShoppingRow(item = item, me = s.me, partner = s.partner, onToggle = { viewModel.toggle(item) }, onClick = { viewModel.toggle(item) })
                    }
                }
            }
            if (s.bought.isNotEmpty()) {
                DuoPrimaryButton(
                    text = if (s.openCount == 0) "Купили всё — закончить" else "Купили ${s.bought.size} — убрать из списка",
                    onClick = viewModel::askClear,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
    if (s.confirmClear) {
        var toPantry by remember { mutableStateOf(true) }
        val perishable = s.bought.count { app.duo.home.data.model.ShoppingCatalog.defaultExpiryDays(it.category) != null }
        AlertDialog(
            onDismissRequest = viewModel::dismissClear,
            title = { Text("Купили ${s.bought.size} ${KitchenViewModel.plural(s.bought.size, "позицию", "позиции", "позиций")}?") },
            text = {
                Column {
                    Text("Отмеченное уйдёт из списка и запомнится для подсказок.")
                    if (perishable > 0) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { toPantry = !toPantry }) {
                            Checkbox(checked = toPantry, onCheckedChange = { toPantry = it })
                            Text("Положить скоропортящееся в холодильник ($perishable)", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearBought(toPantry && perishable > 0)
                    if (s.openCount == 0) viewModel.setStoreMode(false)
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissClear) { Text("Отмена") } },
        )
    }
}

// ---------------------------------------------------------------- Холодильник

@Composable
private fun PantryList(s: KitchenUiState, viewModel: KitchenViewModel) {
    val today = remember { LocalDate.now() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (s.pantrySections.isEmpty()) {
            item {
                EmptyState(
                    emoji = "🧊",
                    title = "Холодильник пуст",
                    hint = "Добавьте продукты со сроком годности — Duo напомнит «съешь меня скоро». После «Купили ✓» скоропортящееся попадает сюда само.",
                )
            }
        }
        s.pantrySections.forEach { section ->
            item(key = "p_" + section.title) {
                DuoLabel(
                    "${if (section.alert) "⏳ " else ""}${section.title} · ${section.items.size}",
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    color = if (section.alert) MaterialTheme.colorScheme.error else DuoTheme.style.accent,
                )
            }
            items(section.items, key = { it.id }) { item ->
                PantryRow(item = item, today = today, onClick = { viewModel.openPantry(item) }, onEaten = { viewModel.removePantry(item) })
            }
        }
    }
}

@Composable
private fun PantryRow(item: PantryItem, today: LocalDate, onClick: () -> Unit, onEaten: () -> Unit) {
    val exp = item.expiresOn
    val expired = exp != null && exp.isBefore(today)
    val soon = exp != null && !expired && !exp.isAfter(today.plusDays(KitchenViewModel.SOON_DAYS))
    val dep = app.duo.home.data.model.ShoppingCatalog.department(item.category)
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(dep.emoji, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val label = buildString {
                    append(app.duo.home.data.model.formatQuantity(item.quantity, item.unit))
                    exp?.let { append(" · ").append(KitchenViewModel.expiryLabel(it, today)) }
                    if (item.note.isNotBlank()) append(" · ").append(item.note)
                }
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = when { expired -> MaterialTheme.colorScheme.error; soon -> DuoTheme.style.accent; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onEaten) { Text(if (expired) "Выкинуть" else "Съели") }
        }
    }
}
