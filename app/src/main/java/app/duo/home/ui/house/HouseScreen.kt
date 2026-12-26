package app.duo.home.ui.house

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.R
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoIcons
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.DuoSkeleton
import app.duo.home.core.designsystem.EmptyState
import app.duo.home.core.designsystem.HouseSkeleton
import app.duo.home.core.designsystem.rememberBase64Bitmap
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Parcel
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.WikiArticle
import app.duo.home.ui.kitchen.KitchenSection
import java.time.LocalDate

/**
 * Вкладка «Дом» (0.8.1): Bento-сетка 2×5 из 10 плиток с живыми бейджами (П.1: «Запасы» объединяет
 * Продукты/Химию/Аптечку). Каждая плитка открывает отдельный
 * экран с шапкой «← Дом» и горизонтальной лентой чипов для перехода между разделами.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseScreen(
    contentPadding: PaddingValues,
    pendingSection: String? = null,
    onPendingSectionConsumed: () -> Unit = {},
    hub: HouseHubViewModel = hiltViewModel(),
    viewModel: HouseViewModel = hiltViewModel(),
) {
    var section by rememberSaveable { mutableStateOf<HouseSection?>(null) }
    LaunchedEffect(pendingSection) {
        HouseSection.of(pendingSection)?.let { section = it; onPendingSectionConsumed() }
    }
    val current = section
    if (current == null) {
        HouseHubGrid(contentPadding = contentPadding, hub = hub, onOpen = { section = it })
        return
    }
    // «Назад» из любого раздела — на сетку «Дома», а не из вкладки. Более глубокие состояния
    // (режим готовки, режим магазина, удаление, поиск в каталоге) перехватывают жест своими BackHandler.
    BackHandler { section = null }
    val header: @Composable (actions: @Composable RowScope.() -> Unit) -> Unit = { actions ->
        HouseSectionHeader(section = current, onBack = { section = null }, onJump = { section = it }, actions = actions)
    }
    when (current) {
        HouseSection.SHOPPING, HouseSection.STOCK, HouseSection.FOOD, HouseSection.CHEMISTRY, HouseSection.MEDICINE, HouseSection.RECIPES, HouseSection.MENU ->
            KitchenSection(section = current, contentPadding = contentPadding, header = header)
        HouseSection.WIKI, HouseSection.MAINTENANCE, HouseSection.DATES ->
            HouseTabSection(section = current, contentPadding = contentPadding, header = header, viewModel = viewModel)
        HouseSection.DOCUMENTS -> DocumentsSection(contentPadding = contentPadding, header = header)
        HouseSection.PETS -> PetsSection(contentPadding = contentPadding, header = header, hub = hub, viewModel = viewModel)
        HouseSection.PARCELS -> ParcelsSection(contentPadding = contentPadding, header = header, hub = hub)
    }
}

/** Шапка раздела: «← Дом» + название + действия, под ней — лента чипов для прыжка между разделами. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseSectionHeader(section: HouseSection, onBack: () -> Unit, onJump: (HouseSection) -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Column {
        TopAppBar(
            title = { Text("${section.emoji} ${section.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(DuoIcons.FilledArrowBack, contentDescription = "Назад к «Дому»")
                    Spacer(Modifier.width(4.dp))
                    Text("Дом")
                }
            },
            actions = actions,
            windowInsets = WindowInsets(0, 0, 0, 0),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        // Чипы — только «живые» разделы (плитки); легаси-якоря (Продукты/Химия/Аптечка) показываем,
        // только если открыт сам раздел (П.1: глубокие ссылки продолжают работать).
        val visible = HouseSection.entries.filter { it.tile || it == section }
        val listState = rememberLazyListState()
        LaunchedEffect(section) { listState.animateScrollToItem(visible.indexOf(section).coerceAtLeast(0)) }
        LazyRow(state = listState, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(visible, key = { it.id }, contentType = { "chip" }) { sec ->
                FilterChip(selected = sec == section, onClick = { onJump(sec) }, label = { Text("${sec.emoji} ${sec.title}", maxLines = 1) })
            }
        }
    }
}

// ---------------------------------------------------------------- Хаб: Bento-сетка

@Composable
private fun HouseHubGrid(contentPadding: PaddingValues, hub: HouseHubViewModel, onOpen: (HouseSection) -> Unit) {
    // B3: счётчики плиток — tilesState; база (сообщения) этому экрану не нужна.
    val s by hub.tilesState.collectAsStateWithLifecycle()
    DuoScreenContainer(kind = BackgroundKind.HOME) {
        if (s.loading) {
            HouseSkeleton()
            return@DuoScreenContainer
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().padding(contentPadding).statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "title", span = { GridItemSpan(2) }, contentType = "title") {
                Column {
                    DuoHeadline("Дом", style = MaterialTheme.typography.headlineMedium)
                    Text("Всё хозяйство в 10 плитках — закупки, запасы, рецепты, документы, даты", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                }
            }
            val tiles = HouseSection.entries.filter { it.tile }
            items(tiles, key = { it.id }, contentType = { "tile" }) { sec ->
                val (badge, alert) = tileBadge(sec, s)
                HouseTile(section = sec, badge = badge, alert = alert, onClick = { onOpen(sec) })
            }
        }
    }
}

/** Подпись плитки по живым данным. Второй элемент — подсветить ли бейдж (просрочки, скоро истекает). */
internal fun tileBadge(sec: HouseSection, s: HouseHubState): Pair<String, Boolean> = when (sec) {
    HouseSection.SHOPPING -> (if (s.shoppingOpen > 0) "Купить: ${s.shoppingOpen} поз. • Каталог" else "Список пуст • Каталог") to false
    HouseSection.STOCK -> (
        if (s.foodCount + s.chemistryCount + s.medsCount > 0) {
            "Запасов: ${s.foodCount + s.chemistryCount + s.medsCount} • Скоро истекут: ${s.foodSoon + s.medsSoon}"
        } else {
            "Продукты, химия, аптечка"
        }
        ) to (s.foodSoon + s.medsSoon > 0)
    HouseSection.FOOD -> "Запасов: ${s.foodCount} • Скоро истекут: ${s.foodSoon}" to (s.foodSoon > 0)
    HouseSection.RECIPES -> "${s.recipesCount} ${HouseViewModel.plural(s.recipesCount, "рецепт", "рецепта", "рецептов")} • 🎲 Удиви меня" to false
    HouseSection.MENU -> (s.todayDish?.let { "Сегодня: $it" } ?: "План питания") to false
    HouseSection.CHEMISTRY -> "В наличии: ${s.chemistryCount} ср-в" to false
    HouseSection.MEDICINE -> "Лекарств: ${s.medsCount} • Проверить срок: ${s.medsSoon}" to (s.medsSoon > 0)
    HouseSection.DOCUMENTS -> "Хранилище сканов и номеров (${s.docsCount})" + (if (s.docsExpiring > 0) " • истекает: ${s.docsExpiring}" else "") to (s.docsExpiring > 0)
    HouseSection.WIKI -> (if (s.wikiCount > 0) "Размеры, техпаспорт, Wi-Fi QR (${s.wikiCount})" else "Размеры, техпаспорт, Wi-Fi QR") to false
    HouseSection.MAINTENANCE -> "Обслуживание и расходники (${s.maintenanceCount})" + (if (s.maintenanceOverdue > 0) " • пора: ${s.maintenanceOverdue}" else "") to (s.maintenanceOverdue > 0)
    HouseSection.PETS -> (if (s.petsArticles.isEmpty() && s.petSupplies.isEmpty()) "Уход, ветпаспорт, корм" else "Записей: ${s.petsArticles.size} • Запасов: ${s.petSupplies.size}") to false
    HouseSection.DATES -> (s.nearestDate?.let { (t, d) -> "$t • ${HouseViewModel.daysLabel(d)}" } ?: "Дни рождения, годовщины, сроки") to (s.nearestDate?.second?.let { it <= 7 } == true)
    HouseSection.PARCELS -> "Посылок: ${s.parcelsActive} • Промо: ${s.promoActive}" to false
}

@Composable
private fun HouseTile(section: HouseSection, badge: String, alert: Boolean, onClick: () -> Unit) {
    val accent = DuoTheme.style.accent
    DuoCard(
        modifier = Modifier.fillMaxWidth().aspectRatio(1.35f),
        onClick = onClick,
        contentPadding = PaddingValues(14.dp),
        containerColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.surfaceContainerLow else accent.copy(alpha = 0.08f),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Text(section.emoji, style = MaterialTheme.typography.headlineSmall)
            Column {
                Text(section.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Вики / ТО дома / Даты (HouseViewModel)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HouseTabSection(
    section: HouseSection,
    contentPadding: PaddingValues,
    header: @Composable (actions: @Composable RowScope.() -> Unit) -> Unit,
    viewModel: HouseViewModel,
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    // Undo (P1-5): «Удалено · Отменить» для статей/дат/дел.
    LaunchedEffect(s.undoMessage) {
        s.undoMessage?.let {
            val result = snackbar.showSnackbar(it, actionLabel = "Отменить")
            if (result == SnackbarResult.ActionPerformed) s.undoAction?.invoke()
            viewModel.consumeUndo()
        }
    }
    val tab = when (section) { HouseSection.MAINTENANCE -> HouseTab.MAINTENANCE; HouseSection.DATES -> HouseTab.DATES; else -> HouseTab.WIKI }
    LaunchedEffect(tab) { viewModel.setTab(tab) }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        if (s.loading) {
            HouseSkeleton()
            return@DuoScreenContainer
        }
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                header {
                    val badge = when (tab) { HouseTab.WIKI -> 0; HouseTab.MAINTENANCE -> s.overdueCount; HouseTab.DATES -> s.soonDatesCount }
                    if (badge > 0) Text("$badge", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(end = 12.dp))
                }
                when (tab) {
                    HouseTab.WIKI -> WikiList(s, viewModel)
                    HouseTab.MAINTENANCE -> MaintenanceList(s, viewModel)
                    HouseTab.DATES -> DatesList(s, viewModel)
                }
            }
            FloatingActionButton(
                onClick = {
                    when (tab) {
                        HouseTab.WIKI -> viewModel.editWiki(null)
                        HouseTab.MAINTENANCE -> viewModel.editMaintenance(null)
                        HouseTab.DATES -> viewModel.editDate(null)
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                containerColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onPrimaryContainer,
            ) { Icon(DuoIcons.FilledAdd, contentDescription = "Добавить") }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }

    HouseSheets(s, viewModel)
}

/** Листы вики / ТО / дат — общие для разделов «Дома» и «Питомцев». */
@Composable
private fun HouseSheets(s: HouseUiState, viewModel: HouseViewModel) {
    s.openWiki?.let { a -> WikiArticleSheet(article = a, me = s.me, partner = s.partner, onDismiss = { viewModel.openWiki(null) }, onEdit = { viewModel.editWiki(a) }) }
    s.editingWiki?.let { a -> WikiEditorSheet(initial = a, me = s.me, partner = s.partner, onDismiss = viewModel::closeWikiEditor, onSave = viewModel::saveWiki, onDelete = viewModel::deleteWiki) }
    // У12 фаза 4: сначала просмотр, «Редактировать» — в редактор; после сохранения/отмены — в список.
    s.viewingMaintenance?.let { m ->
        MaintenanceViewSheet(item = m, onDismiss = { viewModel.openMaintenanceView(null) }, onEdit = { viewModel.editMaintenanceFromView(m) })
    }
    s.viewingDate?.let { d ->
        DateViewSheet(d = d, onDismiss = { viewModel.openDateView(null) }, onEdit = { viewModel.editDateFromView(d) })
    }
    s.editingMaintenance?.let { m -> MaintenanceEditorSheet(initial = m, onDismiss = viewModel::closeMaintenanceEditor, onSave = viewModel::saveMaintenance, onDelete = viewModel::deleteMaintenance) }
    s.editingDate?.let { d -> DateEditorSheet(initial = d, onDismiss = viewModel::closeDateEditor, onSave = viewModel::saveDate, onDelete = viewModel::deleteDate) }
}

// ---------------------------------------------------------------- Питомцы

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PetsSection(
    contentPadding: PaddingValues,
    header: @Composable (actions: @Composable RowScope.() -> Unit) -> Unit,
    hub: HouseHubViewModel,
    viewModel: HouseViewModel,
) {
    val h by hub.state.collectAsStateWithLifecycle()
    val pets by hub.petsState.collectAsStateWithLifecycle()
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(h.message) { h.message?.let { snackbar.showSnackbar(it); hub.consumeMessage() } }
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    // Undo (P1-5): «Удалено · Отменить».
    LaunchedEffect(h.undoMessage) {
        h.undoMessage?.let {
            val result = snackbar.showSnackbar(it, actionLabel = "Отменить")
            if (result == SnackbarResult.ActionPerformed) h.undoAction?.invoke()
            hub.consumeUndo()
        }
    }
    LaunchedEffect(s.undoMessage) {
        s.undoMessage?.let {
            val result = snackbar.showSnackbar(it, actionLabel = "Отменить")
            if (result == SnackbarResult.ActionPerformed) s.undoAction?.invoke()
            viewModel.consumeUndo()
        }
    }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                header { }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "quick", contentType = "header") {
                        DuoLabel("🛒 Быстро в Закупки", color = DuoTheme.style.accent)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            HouseHubViewModel.PET_QUICK.forEach { name -> SuggestionChip(onClick = { hub.addPetSupply(name) }, label = { Text(name, maxLines = 1) }) }
                        }
                    }
                    item(key = "supplies_h", contentType = "header") {
                        DuoLabel("🧺 Корм и расходники · ${pets.petSupplies.size}", modifier = Modifier.padding(top = 8.dp), color = DuoTheme.style.accent)
                    }
                    if (pets.petSupplies.isEmpty()) {
                        item(key = "supplies_empty", contentType = "empty") {
                            Text("Запасы питомца появятся здесь сами после «Купили ✓» (отдел «Для питомцев»).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(pets.petSupplies, key = { it.id }, contentType = { "supply" }) { item ->
                        DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(ShoppingCatalog.emojiFor(item.name, item.category), style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.duo.home.data.model.formatQuantity(item.quantity, item.unit) + if (item.note.isNotBlank()) " · ${item.note}" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = { hub.petSupplyOut(item) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Кончилось") }
                            }
                        }
                    }
                    item(key = "wiki_h", contentType = "header") {
                        DuoLabel("🐾 Уход, ветпаспорт, прививки · ${pets.petsArticles.size}", modifier = Modifier.padding(top = 8.dp), color = DuoTheme.style.accent)
                    }
                    if (pets.petsArticles.isEmpty()) {
                        item(key = "wiki_empty", contentType = "empty") {
                            Column {
                                Text("Заведите карточку питомца: кличка и порода, номер чипа и ветпаспорта, график прививок, корм и дозировка, контакты ветклиники.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf("Карточка питомца", "Ветпаспорт и прививки", "Корм и дозировка", "Ветклиника и контакты").forEach { t ->
                                        SuggestionChip(onClick = { viewModel.newWikiFromStarter(t, WikiCategories.PETS) }, label = { Text(t, maxLines = 1) })
                                    }
                                }
                            }
                        }
                    }
                    items(pets.petsArticles, key = { it.id }, contentType = { "article" }) { a -> WikiRow(a, onClick = { viewModel.openWiki(a) }) }
                }
            }
            FloatingActionButton(
                onClick = { viewModel.newWikiFromStarter("", WikiCategories.PETS) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                containerColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onPrimaryContainer,
            ) { Icon(DuoIcons.FilledAdd, contentDescription = "Запись о питомце") }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }
    HouseSheets(s, viewModel)
}

// ---------------------------------------------------------------- Посылки и промокоды

@Composable
private fun ParcelsSection(
    contentPadding: PaddingValues,
    header: @Composable (actions: @Composable RowScope.() -> Unit) -> Unit,
    hub: HouseHubViewModel,
) {
    val h by hub.state.collectAsStateWithLifecycle()
    // B3: списки секции — своими потоками; база h — только message/undo.
    val parcels by hub.parcelsState.collectAsStateWithLifecycle()
    val promocodes by hub.promocodesState.collectAsStateWithLifecycle()
    val links by hub.linksState.collectAsStateWithLifecycle()
    val parcelsActive = parcels.count { it.status != "забрано" && it.status != "получено" }
    val promoActive = promocodes.count { !it.used }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(h.message) { h.message?.let { snackbar.showSnackbar(it); hub.consumeMessage() } }
    // Undo (P1-5): «Удалено · Отменить» для ссылок/посылок.
    LaunchedEffect(h.undoMessage) {
        h.undoMessage?.let {
            val result = snackbar.showSnackbar(it, actionLabel = "Отменить")
            if (result == SnackbarResult.ActionPerformed) h.undoAction?.invoke()
            hub.consumeUndo()
        }
    }
    var addPromo by remember { mutableStateOf(false) }
    var addParcel by remember { mutableStateOf(false) }
    // Ф11: лист посылки по id — список живой, лист всегда показывает свежий объект.
    var sheetParcelId by remember { mutableStateOf<String?>(null) }
    var addLink by remember { mutableStateOf(false) }

    // 📦 QR, снятый плиткой «QR посылки»: забираем значение и создаём запись.
    val qrValue by app.duo.home.quick.ParcelQrBus.pending.collectAsStateWithLifecycle()
    LaunchedEffect(qrValue) { qrValue?.let { hub.addParcelFromQr(it); app.duo.home.quick.ParcelQrBus.consume() } }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                header {
                    TextButton(onClick = { addParcel = true }) { Text("+ Посылка") }
                    TextButton(onClick = { addPromo = true }) { Text("+ Промокод") }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Скелетон первого рендера (D1): пока грузится база (me), строки вместо пустоты.
                    if (h.loading) {
                        items(count = 6, key = { "skel_parcel_$it" }, contentType = { "skeleton" }) {
                            DuoSkeleton(Modifier.fillMaxWidth().height(64.dp))
                        }
                    }
                    if (!h.loading) {
                        item(key = "parcels_h", contentType = "header") {
                            DuoLabel("📦 Посылки · ${parcelsActive}", color = DuoTheme.style.accent)
                        }
                    }
                    if (parcels.isEmpty() && !h.loading) {
                        item(key = "parcels_empty", contentType = "empty") {
                            Text("Посылки приходят сами из СМС и уведомлений ПВЗ, добавляются QR-кодом плитки «QR посылки» или кнопкой «+ Посылка».", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (!h.loading) {
                        items(parcels, key = { it.id }, contentType = { "parcel" }) { p ->
                            // Свайп влево — удалить (undo-снекбар покажет ParcelsSection).
                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    if (value == SwipeToDismissBoxValue.EndToStart) {
                                        hub.deleteParcel(p)
                                        true
                                    } else false
                                },
                            )
                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = false,
                                backgroundContent = {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(MaterialTheme.colorScheme.errorContainer)
                                            .padding(horizontal = 16.dp),
                                        contentAlignment = Alignment.CenterEnd,
                                    ) {
                                        Text(stringResource(R.string.parcel_delete_short), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
                                    }
                                },
                            ) {
                            DuoCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { sheetParcelId = p.id },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // Превью QR-скриншота (кроп области кода) — тап открывает с зумом.
                                    // D1: декод через общий кэш на IO; пока декодируется — скелетон-квадрат.
                                    val qrBitmap = rememberBase64Bitmap(p.qrImageBase64Webp)
                                    var qrZoom by remember { mutableStateOf(false) }
                                    if (p.qrImageBase64Webp.isNotBlank()) {
                                        if (qrBitmap != null) {
                                            Image(
                                                bitmap = qrBitmap,
                                                contentDescription = "QR посылки",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(46.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { qrZoom = true },
                                            )
                                        } else {
                                            DuoSkeleton(Modifier.size(46.dp), shape = RoundedCornerShape(8.dp))
                                        }
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("${p.shop.ifBlank { "Посылка" }} · ${p.status}", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val sub = listOfNotNull(
                                            p.barcodeValue.takeIf { it.isNotBlank() },
                                            p.pickupCodeDigits.takeIf { it.isNotBlank() }?.let { "код $it" },
                                            p.pickupAddress.takeIf { it.isNotBlank() },
                                            p.storageDeadline?.let { "хранится до ${Dates.human(Dates.toIso(Dates.epochMillisToLocalDate(it)))}" },
                                            p.comment.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ")
                                        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    // Ф11: одна кнопка — цикл ожидается → забрано → получено → ожидается.
                                    TextButton(
                                        onClick = { hub.setParcelStatus(p, nextParcelStatus(p.status)) },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                    ) {
                                        Text(parcelStatusLabel(p.status))
                                    }
                                    if (qrZoom && qrBitmap != null) {
                                        ParcelQrZoomDialog(qrBitmap.asAndroidBitmap()) { qrZoom = false }
                                    }
                                }
                            }
                            }
                        }
                        if (!h.loading) {
                    }
                        item(key = "promo_h", contentType = "header") {
                            DuoLabel(
                                "🎟️ Промокоды · ${promoActive}",
                                modifier = Modifier.padding(top = 8.dp),
                                color = DuoTheme.style.accent,
                            )
                        }
                    }
                    if (promocodes.isEmpty() && !h.loading) {
                        item(key = "promo_empty", contentType = "empty") {
                            Text("Сохраняйте промокоды из рассылок — скопированный код Duo подхватит сам на «Главной». Или добавьте вручную кнопкой «+ Промокод».", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (!h.loading) {
                        items(promocodes, key = { it.id }, contentType = { "promo" }) { promo ->
                            val clipboard = LocalClipboardManager.current
                            DuoCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { clipboard.setText(AnnotatedString(promo.code)) },
                                contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                containerColor = if (promo.used) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${promo.shop} · ${promo.code}", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (promo.used) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                                        val sub = listOfNotNull(promo.discount.takeIf { it.isNotBlank() }, promo.expiresAt?.let { "до ${Dates.human(Dates.toIso(Dates.epochMillisToLocalDate(it)))}" }, "тап — скопировать").joinToString(" · ")
                                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    TextButton(onClick = { hub.setPromoUsed(promo, !promo.used) }) { Text(if (promo.used) "Вернуть" else "Использован") }
                                }
                            }
                        }
                    }
                    if (!h.loading) {
                        item(key = "links_h", contentType = "header") {
                            // Ф11 (§3.3): ручное добавление — «+» прямо в шапке «Ссылки».
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DuoLabel("🔗 Ссылки · ${links.size}", modifier = Modifier.weight(1f).padding(top = 8.dp), color = DuoTheme.style.accent)
                                TextButton(onClick = { addLink = true }) { Text("+ Ссылка") }
                            }
                        }
                    }
                    if (links.isEmpty() && !h.loading) {
                        item(key = "links_empty", contentType = "empty") {
                            Text("Ссылки приходят из «Поделиться → Duo» или добавляются кнопкой «+ Ссылка» — тап открывает их в браузере. Удалить можно крестиком.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        // «Сортировщик ссылок» убран по замечанию 23.12: дублировал «Дом»/«Вики»,
                        // ручного добавления не было — категории теперь не навязываются.
                        items(links, key = { it.id }, contentType = { "link" }) { l ->
                            val linkContext = LocalContext.current
                            DuoCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { runCatching { linkContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l.url))) } },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(l.title.ifBlank { l.url }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${l.category} · тап — открыть", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { hub.deleteLink(l.id) }) { Icon(DuoIcons.FilledClose, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                            }
                        }
                    }
                }
            }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }
    if (addPromo) {
        app.duo.home.ui.home.SavePromoDialog(initialCode = "", onDismiss = { addPromo = false }, onSave = { shop, code, discount, exp -> hub.savePromo(shop, code, discount, exp); addPromo = false })
    }
    if (addParcel) {
        AddParcelDialog(
            onDismiss = { addParcel = false },
            onSave = { shop, track, code, address ->
                hub.addParcelManual(shop, track, code, address)
                addParcel = false
            },
        )
    }
    // Ф11: лист посылки (скриншоты ≤3, статус одной кнопкой, прежние поля).
    // B1: список — lean без скриншотов; открытому листу догружаем полную запись по id.
    var sheetParcelFull by remember { mutableStateOf<Parcel?>(null) }
    LaunchedEffect(sheetParcelId) {
        sheetParcelFull = sheetParcelId?.let { hub.fetchParcelFull(it) }
    }
    val sheetParcel = sheetParcelFull?.takeIf { it.id == sheetParcelId }
        ?: sheetParcelId?.let { id -> parcels.firstOrNull { it.id == id } }
    if (sheetParcel != null) {
        ParcelSheet(
            parcel = sheetParcel,
            hub = hub,
            onClose = { sheetParcelId = null },
        )
    }
    if (addLink) {
        AddLinkDialog(
            onDismiss = { addLink = false },
            onSave = { url, title ->
                hub.addLink(url, title)
                addLink = false
            },
        )
    }
}

/** Ф11: цикл статусов посылки одной кнопкой. */
private fun nextParcelStatus(status: String): String = when (status) {
    "ожидается" -> "забрано"
    "забрано" -> "получено"
    else -> "ожидается"
}

/** Ф11: подпись кнопки статуса по текущему статусу. */
private fun parcelStatusLabel(status: String): String = when (status) {
    "ожидается" -> "Забрал ✓"
    "забрано" -> "Получено ✓"
    else -> "Вернуть"
}

/**
 * Ф11 (§3.2): лист посылки — галерея скриншотов (photo picker → WebP ≤1024, максимум 3,
 * без шифрования — как QR), смена статуса одной кнопкой и прежние поля (код, адрес, «хранится до»).
 */
@Composable
private fun ParcelSheet(parcel: Parcel, hub: HouseHubViewModel, onClose: () -> Unit) {
    var code by remember(parcel.id, parcel.pickupCodeDigits) { mutableStateOf(parcel.pickupCodeDigits) }
    var address by remember(parcel.id, parcel.pickupAddress) { mutableStateOf(parcel.pickupAddress) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) hub.addParcelScreenshot(parcel, uri)
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() },
        ) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .navigationBarsPadding(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "📦 ${parcel.shop.ifBlank { "Посылка" }}",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClose) { Icon(DuoIcons.FilledClose, contentDescription = "Закрыть") }
                }
                Text(
                    parcel.status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { hub.setParcelStatus(parcel, nextParcelStatus(parcel.status)) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(parcelStatusLabel(parcel.status))
                }

                Spacer(Modifier.height(12.dp))
                Text("Скриншоты · ${parcel.screenshotsBase64Webp.size}/3", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    parcel.screenshotsBase64Webp.forEachIndexed { index, b64 ->
                        val bmp = remember(b64) {
                            runCatching {
                                val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }.getOrNull()
                        }
                        if (bmp != null) {
                            Box {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Скриншот ${index + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(96.dp).clip(RoundedCornerShape(10.dp)),
                                )
                                IconButton(
                                    onClick = { hub.removeParcelScreenshot(parcel, index) },
                                    modifier = Modifier.align(Alignment.TopEnd).size(26.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(13.dp)),
                                ) {
                                    Icon(DuoIcons.FilledClose, contentDescription = "Удалить скриншот", tint = Color.White, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                    if (parcel.screenshotsBase64Webp.size < 3) {
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+ скрин", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.take(16) },
                    label = { Text("Код получения") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it.take(120) },
                    label = { Text("Адрес ПВЗ") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val deadline = parcel.storageDeadline?.let {
                    "Хранится до ${Dates.human(Dates.toIso(Dates.epochMillisToLocalDate(it)))}"
                }
                val details = listOfNotNull(
                    deadline,
                    parcel.barcodeValue.takeIf { it.isNotBlank() },
                    parcel.comment.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (details.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        hub.updateParcel(parcel.copy(pickupCodeDigits = code.trim(), pickupAddress = address.trim()))
                        onClose()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Сохранить")
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = { hub.deleteParcel(parcel); onClose() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.parcel_delete), color = MaterialTheme.colorScheme.error)
                }
                Text(
                    "Скриншоты хранятся в Firestore семьи, WebP ≤1024 px, шифрование не нужно.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** Ф11 (§3.3): ручное добавление ссылки; категорию сразу уточняет LinkSorter.refine. */
@Composable
private fun AddLinkDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новая ссылка") },
        text = {
            Column {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it.take(300) },
                    label = { Text("Ссылка") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Название (необязательно)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(url, title) }) { Text("Добавить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Полноэкранный просмотр QR-скриншота: щипок — масштаб, тап — закрыть. */
@Composable
private fun ParcelQrZoomDialog(bitmap: android.graphics.Bitmap, onClose: () -> Unit) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (scale <= 1.05f) Offset.Zero else offset + pan
                    }
                }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "QR посылки",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
            )
            Text(
                "Щипок — масштаб · тап — закрыть",
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
            )
        }
    }
}

/** Ручное добавление посылки: минимум одно из полей (трек, код или адрес). */
@Composable
private fun AddParcelDialog(onDismiss: () -> Unit, onSave: (String, String, String, String) -> Unit) {
    var shop by rememberSaveable { mutableStateOf("") }
    var track by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новая посылка") },
        text = {
            Column {
                OutlinedTextField(value = shop, onValueChange = { shop = it }, label = { Text("Магазин (необязательно)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = track, onValueChange = { track = it }, label = { Text("Трек-номер") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Код получения") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Адрес ПВЗ") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(shop, track, code, address) }) { Text("Добавить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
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
                leadingIcon = { Icon(DuoIcons.FilledSearch, contentDescription = null) },
                trailingIcon = { if (s.wikiQuery.isNotEmpty()) IconButton(onClick = { viewModel.setWikiQuery("") }) { Icon(DuoIcons.FilledClose, contentDescription = "Очистить") } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            // Разделы «Дом» и «Питомцы» убраны из вики (замечание 23.12) — живут в своих экранах.
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WikiCategories.all.filterNot { it == WikiCategories.HOME || it == WikiCategories.PETS }.forEach { c ->
                    val n = s.wikiCounts[c] ?: 0
                    FilterChip(
                        selected = s.wikiCategory == c,
                        onClick = { viewModel.setWikiCategory(c) },
                        label = { Text(if (n > 0) "${WikiCategories.emoji(c)} $c · $n" else "${WikiCategories.emoji(c)} $c", maxLines = 1) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            // Вкладки «кому относится» (замечание 23.12): общие / мои / партнёра.
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    WikiOwnerFilter.COMMON to "Общие",
                    WikiOwnerFilter.MINE to "Мои",
                    WikiOwnerFilter.PARTNER to "Партнёра",
                ).forEach { (f, label) ->
                    FilterChip(
                        selected = s.wikiOwner == f,
                        onClick = { viewModel.setWikiOwner(f) },
                        label = { Text(label, maxLines = 1) },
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
                        WikiCategories.starters.filterNot { it.second == WikiCategories.HOME || it.second == WikiCategories.PETS }.forEach { (title, cat) ->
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
            items(list, key = { it.id }, contentType = { "article" }) { a -> WikiRow(a, onClick = { viewModel.openWiki(a) }) }
        }
    }
}

@Composable
private fun WikiRow(a: WikiArticle, onClick: () -> Unit) {
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Text((if (a.secret) "🔒 " else "") + a.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (a.content.isNotBlank()) {
            Text(
                // Секретные статьи в списке не раскрываем — только намёк, что внутри что-то есть.
                if (a.secret) "•••••• · зашифровано" else a.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty(),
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
                items(list, key = { it.item.id }, contentType = { "maintenance" }) { row ->
                    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = { viewModel.openMaintenanceView(row.item) }, contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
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
            items(s.dates, key = { it.date.id }, contentType = { "date" }) { row ->
                val soon = (row.daysLeft ?: Long.MAX_VALUE) <= 7
                DuoCard(modifier = Modifier.fillMaxWidth(), onClick = { viewModel.openDateView(row.date) }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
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
