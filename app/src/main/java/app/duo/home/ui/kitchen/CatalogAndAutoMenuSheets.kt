package app.duo.home.ui.kitchen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import app.duo.home.data.model.RecipeTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.model.MealType
import app.duo.home.data.model.RecipeCatalog
import app.duo.home.domain.usecase.AutoMenuOptions
import app.duo.home.domain.usecase.AutoMenuPlanner
import app.duo.home.core.designsystem.DuoSwitch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------------------------------------------------------- Каталог рецептов

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun RecipeCatalogSheet(s: RecipesUiState, viewModel: RecipesViewModel) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sectionIndex by rememberSaveable { mutableStateOf(0) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var cuisine by rememberSaveable { mutableStateOf<String?>(null) }
    val sections = RecipeCatalog.sections
    val section = sections.getOrNull(sectionIndex) ?: sections.first()
    val added = s.catalogAdded
    // Поиск по всему каталогу (название + теги + ингредиенты) и фильтр по кухне — в фоне, с debounce 150 мс.
    var found by remember { mutableStateOf<List<RecipeCatalog.CatalogRecipe>?>(null) }
    LaunchedEffect(Unit) {
        snapshotFlow { query.trim().lowercase() to cuisine }
            .debounce(150L)
            .distinctUntilChanged()
            .collect { (q, c) ->
                found = if (q.isBlank() && c == null) null else withContext(Dispatchers.Default) {
                    RecipeCatalog.all.filter { cr ->
                        val r = cr.recipe
                        (c == null || RecipeTags.cuisineOf(r.tags) == c) &&
                            (q.isBlank() || r.title.lowercase().contains(q) || r.tags.any { it.lowercase().contains(q) } || r.ingredients.any { it.name.lowercase().contains(q) })
                    }
                }
            }
    }
    val searching = found != null
    val shownRecipes = found ?: section.recipes
    // «Назад» из поиска/фильтра по кухне — к разделам каталога, а не закрытие листа.
    BackHandler(enabled = query.isNotBlank() || cuisine != null) { query = ""; cuisine = null }
    val newInSection = shownRecipes.filter { it.id !in added }

    ModalBottomSheet(onDismissRequest = viewModel::closeCatalog, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 16.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Каталог рецептов", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${RecipeCatalog.all.size} проверенных домашних блюд · ${added.size} уже у вас",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = viewModel::closeCatalog) { Text("Закрыть") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(60) },
                placeholder = { Text("Поиск: название, тег, ингредиент") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Очистить") } },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("🌍", modifier = Modifier.padding(top = 10.dp))
                RecipeTags.CUISINE_FILTERS.map { it.first }.forEach { c ->
                    FilterChip(selected = cuisine == c, onClick = { cuisine = if (cuisine == c) null else c }, label = { Text(c) })
                }
            }
            if (!searching) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sections.forEachIndexed { i, sec ->
                        val left = sec.recipes.count { it.id !in added }
                        FilterChip(
                            selected = i == sectionIndex,
                            onClick = { sectionIndex = i },
                            label = { Text("${sec.emoji} ${sec.title}" + if (left == 0) " ✓" else "") },
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (searching) "🔍 Нашли ${shownRecipes.size}" else "${section.emoji} ${section.title} · ${section.recipes.size}",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                if (newInSection.isNotEmpty()) {
                    val allPicked = newInSection.all { it.id in selected }
                    TextButton(onClick = { selected = if (allPicked) selected - newInSection.map { it.id }.toSet() else selected + newInSection.map { it.id } }) {
                        Text(if (allPicked) "Снять выбор" else if (searching) "Выбрать найденное" else "Выбрать раздел")
                    }
                }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (searching && shownRecipes.isEmpty()) {
                    item(key = "none", contentType = "empty") { Text("Ничего не нашлось — попробуйте другое слово или снимите фильтр кухни.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
                }
                items(shownRecipes, key = { it.id }, contentType = { "catalog" }) { c ->
                    val r = c.recipe
                    val isAdded = c.id in added
                    val checked = c.id in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .clickable(enabled = !isAdded) { selected = if (checked) selected - c.id else selected + c.id }
                            .padding(vertical = 6.dp),
                    ) {
                        RecipeThumb(r, size = 56.dp, corner = 12.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val meta = buildList {
                                RecipesViewModel.timeLabel(r.totalMinutes).takeIf { it.isNotBlank() }?.let { add("⏱ $it") }
                                add("${r.portions} ${KitchenViewModel.plural(r.portions, "порция", "порции", "порций")}")
                                add("${r.ingredients.size} ингр.")
                            }
                            Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            val cuisineTag = RecipeTags.cuisineOf(r.tags)
                            Text(
                                (listOfNotNull(cuisineTag?.let { "🌍 $it" }) + r.tags.filter { it != cuisineTag }.take(3).map { "#$it" }).joinToString("  "),
                                style = MaterialTheme.typography.labelSmall, color = DuoTheme.style.accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isAdded) {
                            Text("✓ есть", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Checkbox(checked = checked, onCheckedChange = { on -> selected = if (on) selected + c.id else selected - c.id })
                        }
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
            val picked = selected.filter { it !in added }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                OutlinedButton(
                    onClick = { viewModel.addFromCatalog(RecipeCatalog.all.map { it.id }) },
                    enabled = !s.catalogAdding && added.size < RecipeCatalog.all.size,
                    modifier = Modifier.weight(1f),
                ) { Text("Добавить всё", maxLines = 1) }
                DuoPrimaryButton(
                    text = if (picked.isEmpty()) "Выберите блюда" else "Добавить ${picked.size}",
                    onClick = { viewModel.addFromCatalog(picked); selected = emptySet() },
                    enabled = picked.isNotEmpty() && !s.catalogAdding,
                    loading = s.catalogAdding,
                    modifier = Modifier.weight(1.4f),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Автоменю

private val startFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru"))

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutoMenuSheet(s: RecipesUiState, viewModel: RecipesViewModel) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = remember { LocalDate.now() }
    var days by rememberSaveable { mutableStateOf(3) }
    var people by rememberSaveable { mutableStateOf(2) }
    var batchDays by rememberSaveable { mutableStateOf(3) }
    var breakfast by rememberSaveable { mutableStateOf(false) }
    var lunch by rememberSaveable { mutableStateOf(true) }
    var dinner by rememberSaveable { mutableStateOf(true) }
    var overwrite by rememberSaveable { mutableStateOf(false) }
    val meals = buildSet { if (breakfast) add(MealType.BREAKFAST); if (lunch) add(MealType.LUNCH); if (dinner) add(MealType.DINNER) }
    val end = today.plusDays((days - 1).toLong())

    ModalBottomSheet(onDismissRequest = viewModel::closeAutoMenu, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Text("✨ Меню автоматически", style = MaterialTheme.typography.titleLarge)
            Text(
                "Начнём с сегодня — ${today.format(startFormatter)}. Прошедшие дни недели не трогаем.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            DuoLabel("На сколько дней · $days ${KitchenViewModel.plural(days, "день", "дня", "дней")}" + if (days > 1) " (до ${end.dayOfMonth} ${end.format(DateTimeFormatter.ofPattern("MMMM", Locale("ru")))})" else "")
            Slider(value = days.toFloat(), onValueChange = { days = it.toInt().coerceIn(1, 14) }, valueRange = 1f..14f, steps = 12)

            DuoLabel("Приёмы пищи")
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = breakfast, onClick = { breakfast = !breakfast }, label = { Text("🍳 Завтрак") })
                FilterChip(selected = lunch, onClick = { lunch = !lunch }, label = { Text("🍲 Обед") })
                FilterChip(selected = dinner, onClick = { dinner = !dinner }, label = { Text("🍝 Ужин") })
            }
            Spacer(Modifier.height(12.dp))

            DuoLabel("Одно блюдо на несколько дней")
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1 to "Каждый день новое", 2 to "На 2 дня", 3 to "На 3 дня").forEach { (n, label) ->
                    FilterChip(selected = batchDays == n, onClick = { batchDays = n }, label = { Text(label, maxLines = 1) })
                }
            }
            Text(
                if (batchDays > 1) "Обед и ужин готовим раз в $batchDays ${KitchenViewModel.plural(batchDays, "день", "дня", "дней")}, в остальные дни — разогреваем. Завтраки — всегда свежие." else "Каждый день готовим новое блюдо.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    DuoLabel("Едоков")
                    Text(
                        "Порции считаем с запасом ×${AutoMenuPlanner.MARGIN}: например, на $people на ${batchDays} ${KitchenViewModel.plural(batchDays, "день", "дня", "дней")} — ${AutoMenuPlanner.portionsFor(people, batchDays)} ${KitchenViewModel.plural(AutoMenuPlanner.portionsFor(people, batchDays), "порция", "порции", "порций")}.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { people = (people - 1).coerceAtLeast(1) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("−") }
                Text("$people", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 12.dp))
                OutlinedButton(onClick = { people = (people + 1).coerceAtMost(8) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("+") }
            }
            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { overwrite = !overwrite }) {
                Column(Modifier.weight(1f)) {
                    Text("Заменить уже запланированное", style = MaterialTheme.typography.bodyLarge)
                    Text(if (overwrite) "Все ячейки за эти дни перепишем" else "Заполним только пустые ячейки", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DuoSwitch(checked = overwrite, onCheckedChange = { overwrite = it })
            }
            Spacer(Modifier.height(16.dp))

            if (s.recipes.isEmpty()) {
                Text("Рецептов пока нет — сначала добавьте блюда из каталога во вкладке «Рецепты».", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
            }
            DuoPrimaryButton(
                text = "Составить меню",
                onClick = { viewModel.autoPlan(AutoMenuOptions(start = today, days = days, meals = meals, people = people, batchDays = batchDays, overwrite = overwrite)) },
                enabled = meals.isNotEmpty() && s.recipes.isNotEmpty() && !s.autoPlanning,
                loading = s.autoPlanning,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Любимые блюда выпадают чаще, недавно приготовленные — реже, супы и блюда «на 2–3 дня» — в обед. Потом всё можно поменять вручную.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
            )
        }
    }
}
