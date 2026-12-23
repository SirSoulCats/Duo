package app.duo.home.ui.settings

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.R
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.ColorPickerDialog
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoSwitch
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.SectionTitle
import app.duo.home.core.designsystem.SettingRow
import app.duo.home.core.theme.AnimalTheme
import app.duo.home.core.theme.AppearanceSettings
import app.duo.home.core.theme.CozyPalette
import app.duo.home.core.theme.DuoIcon
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.theme.IconMode
import app.duo.home.core.theme.SchemeGenerator
import app.duo.home.core.theme.ThemeMode

/** Настройки внешнего вида: два мира, палитры, иконка, фоновые иллюстрации. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(onBack: () -> Unit, viewModel: AppearanceViewModel = hiltViewModel()) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    var showPicker by remember { mutableStateOf(false) }
    val style = DuoTheme.style

    DuoScreenContainer(kind = BackgroundKind.PLAIN) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                TopAppBar(
                    title = { DuoHeadline("Внешний вид", style = MaterialTheme.typography.titleLarge, rows = 8) },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 32.dp),
            ) {
                // ---- Nothing OS Mode ----
                DuoCard(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    SettingRow(
                        title = "Стиль Nothing OS (Дизайн любимой)",
                        subtitle = "Матовый чёрный, точечная типографика, красный акцент — интерфейс, виджет, иконка и уведомления",
                        trailing = { DuoSwitch(checked = s.nothingMode, onCheckedChange = viewModel::setNothingMode) },
                    )
                }

                SectionTitle("Тема")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = s.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = ThemeMode.entries.size),
                        ) {
                            Text(
                                when (mode) {
                                    ThemeMode.LIGHT -> "Светлая"
                                    ThemeMode.DARK -> "Тёмная"
                                    ThemeMode.SYSTEM -> "Системная"
                                },
                            )
                        }
                    }
                }
                SettingRow(
                    title = "AMOLED Black",
                    subtitle = "Чистый чёрный фон в тёмной теме — экономит батарею на OLED",
                    trailing = { DuoSwitch(checked = s.amoledBlack || s.nothingMode, enabled = !s.nothingMode, onCheckedChange = viewModel::setAmoled) },
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SettingRow(
                        title = "Material You",
                        subtitle = "Цвета из обоев рабочего стола",
                        trailing = { DuoSwitch(checked = s.dynamicColor && !s.nothingMode, enabled = !s.nothingMode, onCheckedChange = viewModel::setDynamicColor) },
                    )
                    // P3-15: контраст динамической палитры — только при включённом Material You и вне Nothing-режима.
                    if (s.dynamicColor && !s.nothingMode) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Text("Контраст Material You", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    0f to "Обычный",
                                    0.5f to "Повышенный",
                                    1f to "Высокий",
                                ).forEach { (level, label) ->
                                    FilterChip(
                                        selected = s.contrastLevel == level,
                                        onClick = { viewModel.setContrast(level) },
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }

                SectionTitle("Зверо-темы")
                Text(
                    "Пара зверят на иконке и в фоновом узоре + своя палитра. Выбор зверо-темы заменяет уютную палитру.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                AnimalThemeRow(selected = s.activeAnimalTheme, onSelect = viewModel::setAnimalTheme)

                SectionTitle("Уютная палитра")
                if (s.nothingMode) {
                    Text(
                        "Выбор палитры выключит стиль Nothing OS и вернёт уютный Material 3.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                PaletteGrid(
                    settings = s,
                    onSelect = viewModel::setPalette,
                    onCustom = { showPicker = true },
                )

                SectionTitle("Иконка приложения")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    SegmentedButton(
                        selected = s.iconMode == IconMode.AUTO,
                        onClick = { viewModel.setIconMode(IconMode.AUTO) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    ) { Text("Автоматически") }
                    SegmentedButton(
                        selected = s.iconMode == IconMode.MANUAL,
                        onClick = { viewModel.setIconMode(IconMode.MANUAL) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    ) { Text("Вручную") }
                }
                Text(
                    text = if (s.iconMode == IconMode.AUTO) "Иконка подстраивается под тему: Светлая / Тёмная / Nothing / зверо-тема. Системные тематические иконки Android 13+ тоже поддерживаются." else "Любая из ${DuoIcon.entries.size} — независимо от темы и телефона.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                IconChooser(selected = if (s.iconMode == IconMode.MANUAL) s.manualIcon else null, onSelect = viewModel::setManualIcon)
                Text(
                    "Новая иконка появится на рабочем столе, когда вы свернёте приложение — так Android не закроет его в момент смены.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )

                SectionTitle("Фоновые иллюстрации")
                SettingRow(
                    title = "Фоновые иллюстрации",
                    subtitle = "Лёгкие узоры под контентом: домик, травы, волны",
                    trailing = { DuoSwitch(checked = s.backgroundsEnabled, onCheckedChange = viewModel::setBackgroundsEnabled) },
                )
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("Прозрачность: ${s.backgroundOpacityPercent}%", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = s.backgroundOpacityPercent.toFloat(),
                        onValueChange = { viewModel.setBackgroundOpacity(it.toInt()) },
                        valueRange = 0f..AppearanceSettings.MAX_BACKGROUND_OPACITY.toFloat(),
                        steps = AppearanceSettings.MAX_BACKGROUND_OPACITY - 1,
                        enabled = s.backgroundsEnabled,
                    )
                    Text(
                        "В тёмной теме узор автоматически мягче (≈ на четверть). Сейчас на экране: ${"%.0f".format(style.backgroundAlpha * 100)}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showPicker) {
        ColorPickerDialog(
            title = "Свой цвет темы",
            initial = Color(s.customSeedArgb),
            onDismiss = { showPicker = false },
            onConfirm = { viewModel.setCustomSeed(it.toArgb()); showPicker = false },
        )
    }
}

@Composable
private fun PaletteGrid(settings: AppearanceSettings, onSelect: (CozyPalette) -> Unit, onCustom: () -> Unit) {
    val presets = CozyPalette.entries.filter { it != CozyPalette.CUSTOM }
    val selected = if (settings.nothingMode || settings.dynamicColor || settings.animalTheme != null) null else settings.palette
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.chunked(2).forEach { rowItems ->
            // Все ячейки сетки одной высоты — иначе карточки «пляшут» от длины названий.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { palette ->
                    PaletteChip(palette = palette, selected = selected == palette, onClick = { onSelect(palette) }, modifier = Modifier.weight(1f))
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        PaletteChip(
            palette = CozyPalette.CUSTOM,
            selected = selected == CozyPalette.CUSTOM,
            seedOverride = Color(settings.customSeedArgb),
            onClick = onCustom,
            modifier = Modifier.fillMaxWidth(),
            trailing = { Icon(Icons.Filled.Palette, contentDescription = "Открыть палитру", tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        )
    }
}

private val PaletteChipHeight = 84.dp

@Composable
private fun PaletteChip(
    palette: CozyPalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    seedOverride: Color? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val seed = seedOverride ?: palette.seed
    val mono = palette == CozyPalette.NOTHING_RED_MONO
    val light = remember(seed, mono) { SchemeGenerator.fromSeed(seed, dark = false, amoled = false, mono = mono) }
    val dark = remember(seed, mono) { SchemeGenerator.fromSeed(seed, dark = true, amoled = false, mono = mono) }
    val shape = RoundedCornerShape(DuoTheme.style.smallCorner + 2.dp)
    Row(
        modifier = modifier
            .height(PaletteChipHeight)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp)) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(light.primaryContainer))
            Box(Modifier.size(22.dp).align(Alignment.Center).clip(CircleShape).background(light.primary))
            Box(Modifier.size(12.dp).align(Alignment.BottomEnd).clip(CircleShape).background(dark.primary).border(1.dp, dark.surface, CircleShape))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                palette.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                palette.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/** Ресурс foreground для превью иконки в настройках. */
@androidx.annotation.DrawableRes
fun DuoIcon.foregroundRes(): Int = when (this) {
    DuoIcon.LIGHT -> R.drawable.ic_fg_light
    DuoIcon.DARK -> R.drawable.ic_fg_dark
    DuoIcon.NOTHING -> R.drawable.ic_fg_nothing
    DuoIcon.COZY -> R.drawable.ic_fg_cozy
    DuoIcon.CATS -> R.drawable.ic_fg_cats
    DuoIcon.DUCKS -> R.drawable.ic_fg_ducks
    DuoIcon.BEARS -> R.drawable.ic_fg_bears
    DuoIcon.FOXES -> R.drawable.ic_fg_foxes
    DuoIcon.PENGUINS -> R.drawable.ic_fg_penguins
    DuoIcon.BUNNIES -> R.drawable.ic_fg_bunnies
    DuoIcon.OTTERS -> R.drawable.ic_fg_otters
    DuoIcon.WHALES -> R.drawable.ic_fg_whales
    DuoIcon.BIRDS -> R.drawable.ic_fg_birds
    DuoIcon.HEDGEHOGS -> R.drawable.ic_fg_hedgehogs
    DuoIcon.COFFEE -> R.drawable.ic_fg_coffee
    DuoIcon.MOON -> R.drawable.ic_fg_moon
    DuoIcon.FROGS -> R.drawable.ic_fg_frogs
    DuoIcon.PANDAS -> R.drawable.ic_fg_pandas
    DuoIcon.KOALAS -> R.drawable.ic_fg_koalas
    DuoIcon.MICE -> R.drawable.ic_fg_mice
    DuoIcon.SHEEP -> R.drawable.ic_fg_sheep
    DuoIcon.OWLS -> R.drawable.ic_fg_owls
    DuoIcon.SNOWMEN -> R.drawable.ic_fg_snowmen
    DuoIcon.HEARTS -> R.drawable.ic_fg_hearts
    DuoIcon.CACTI -> R.drawable.ic_fg_cacti
    DuoIcon.DONUTS -> R.drawable.ic_fg_donuts
}

/** Превью adaptive-иконки: фон + foreground, видимая область ≈ 66/108. */
@Composable
fun AppIconPreview(icon: DuoIcon, size: androidx.compose.ui.unit.Dp, selected: Boolean, modifier: Modifier = Modifier) {
    val corner = size * 0.28f
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(Color(icon.bgArgb))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(corner),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(painter = painterResource(icon.foregroundRes()), contentDescription = icon.title, modifier = Modifier.size(size * 1.5f))
    }
}

@Composable
private fun AnimalThemeRow(selected: AnimalTheme?, onSelect: (AnimalTheme?) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimalTheme.entries.forEach { theme ->
            val isSelected = selected == theme
            val light = remember(theme) { SchemeGenerator.fromSeed(theme.seed, dark = false, amoled = false) }
            val shape = RoundedCornerShape(DuoTheme.style.cardCorner)
            Column(
                Modifier
                    .width(124.dp)
                    .clip(shape)
                    .background(light.primaryContainer)
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = shape,
                    )
                    .clickable { onSelect(theme) }
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AppIconPreview(icon = theme.icon, size = 64.dp, selected = false)
                Spacer(Modifier.height(8.dp))
                Text(theme.title, style = MaterialTheme.typography.titleSmall, color = light.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Text(theme.description, style = MaterialTheme.typography.bodySmall, color = light.onPrimaryContainer.copy(alpha = 0.75f), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(light.primary, light.secondary, light.tertiary).forEach { c ->
                        Box(Modifier.size(12.dp).clip(CircleShape).background(c))
                    }
                }
            }
        }
    }
    if (selected != null) {
        FilledTonalButton(onClick = { onSelect(null) }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Без зверят — обычная палитра")
        }
    }
}

@Composable
private fun IconChooser(selected: DuoIcon?, onSelect: (DuoIcon) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DuoIcon.entries.chunked(4).forEach { rowIcons ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowIcons.forEach { icon ->
                    val isSelected = selected == icon
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelect(icon) }
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AppIconPreview(icon = icon, size = 60.dp, selected = isSelected)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            icon.title,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(4 - rowIcons.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
