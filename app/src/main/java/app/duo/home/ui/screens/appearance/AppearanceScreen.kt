package app.duo.home.ui.screens.appearance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.R
import app.duo.home.domain.model.DuoAppIcon
import app.duo.home.domain.model.DuoThemeMode
import app.duo.home.ui.AppViewModel
import app.duo.home.ui.components.DuoCard
import app.duo.home.ui.components.DuoPill
import app.duo.home.ui.components.DuoScreenContainer
import app.duo.home.ui.components.DuoPattern
import app.duo.home.ui.components.DuoSectionHeader
import app.duo.home.ui.components.DuoSettingsRow
import app.duo.home.ui.theme.DuoPalette
import app.duo.home.ui.theme.DuoTheme
import app.duo.home.ui.theme.DuoWorld
import app.duo.home.ui.theme.NothingColors

/**
 * Настройки внешнего вида: тема, палитра, «её дизайн», иконка, фоны.
 *
 * Экран показывает изменения сразу — тема применяется к самому экрану настроек,
 * а превью иконки рисуется из тех же drawable-файлов, что уходят в лаунчер.
 */
@Composable
fun AppearanceScreen(
    appViewModel: AppViewModel,
    onBack: () -> Unit,
) {
    val appearance by appViewModel.appearance.collectAsStateWithLifecycle()
    val extended = DuoTheme.extended
    var showColorPicker by remember { mutableStateOf(false) }

    DuoScreenContainer(
        pattern = DuoPattern.HOME,
        opacity = if (extended.world == DuoWorld.NOTHING) 0.03f
        else appearance.effectivePatternAlpha(extended.isAmoled),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 18.dp, end = 18.dp, top = 12.dp, bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { AppearanceTopBar(onBack) }

            // ------------------------------------------------ Её дизайн
            item {
                DuoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("✦", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Стиль Nothing OS", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Дизайн любимой: чёрный AMOLED, точки, красная искра",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = appearance.nothingMode,
                            onCheckedChange = appViewModel::setNothingMode,
                        )
                    }
                    if (appearance.nothingMode) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Всё приложение — как её телефон: шрифт Handjet в заголовках, прямые углы, красные индикаторы. Переключается назад одной кнопкой.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (!appearance.nothingMode) {
                // -------------------------------------------- Режим светлоты
                item {
                    DuoSectionHeader("Режим темы", Modifier.padding(top = 8.dp))
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DuoThemeMode.entries.toList()) { mode ->
                            val icon = when (mode) {
                                DuoThemeMode.LIGHT -> Icons.Rounded.LightMode
                                DuoThemeMode.DARK -> Icons.Rounded.DarkMode
                                DuoThemeMode.SYSTEM -> Icons.Rounded.SettingsBrightness
                                DuoThemeMode.AMOLED -> Icons.Rounded.PhoneAndroid
                            }
                            FilterChip(
                                selected = appearance.themeMode == mode,
                                onClick = { appViewModel.setThemeMode(mode) },
                                label = { Text(mode.title) },
                                leadingIcon = {
                                    Icon(icon, contentDescription = null, Modifier.size(18.dp))
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                ),
                            )
                        }
                    }
                }

                // -------------------------------------------- Палитры
                item {
                    DuoSectionHeader("Уютная палитра", Modifier.padding(top = 8.dp))
                }
                item {
                    PaletteGrid(
                        selected = appearance.palette,
                        customSeed = appearance.customSeed,
                        onSelect = { appViewModel.setPalette(it) },
                        onOpenPicker = { showColorPicker = !showColorPicker },
                    )
                }

                item {
                    DuoCard {
                        DuoSettingsRow(
                            icon = Icons.Rounded.Palette,
                            title = "Свой цвет",
                            subtitle = if (appearance.customSeed != null) {
                                "Выбран оттенок #%06X".format(0xFFFFFF and appearance.customSeed!!.toArgb())
                            } else {
                                "Выбрать любой цвет и собрать из него гармоничную тему"
                            },
                            trailing = {
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(
                                            appearance.customSeed
                                                ?: MaterialTheme.colorScheme.primaryContainer
                                        )
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                )
                            },
                            onClick = { showColorPicker = !showColorPicker },
                        )
                        if (showColorPicker) {
                            ColorPickerRow(
                                onPick = {
                                    appViewModel.setCustomSeed(it)
                                    showColorPicker = false
                                },
                            )
                        }
                    }
                }

                item {
                    DuoCard {
                        DuoSettingsRow(
                            icon = Icons.Rounded.TextFields,
                            title = "Цвета системы (Material You)",
                            subtitle = "Взять палитру с обоев — Android 12+",
                            trailing = {
                                Switch(
                                    checked = appearance.useDynamicColor,
                                    onCheckedChange = appViewModel::setDynamicColor,
                                    enabled = appearance.customSeed == null,
                                )
                            },
                        )
                    }
                }
            }

            // ------------------------------------------------ Иконка
            item {
                DuoSectionHeader("Иконка приложения", Modifier.padding(top = 8.dp))
            }
            item {
                DuoCard {
                    Text(
                        "Работает без переустановки: ярлык на рабочем столе меняется мгновенно.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    DuoAppIcon.entries.forEach { icon ->
                        IconOptionRow(
                            icon = icon,
                            selected = appearance.appIcon == icon,
                            autoPreview = appearance.resolvedIcon(extended.isAmoled),
                            onClick = { appViewModel.setAppIcon(icon) },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Монохромный слой внутри каждой иконки включает системные тематические иконки (Android 13+) и Nothing Icon Pack — они перекрасятся сами.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ------------------------------------------------ Фоны
            item {
                DuoSectionHeader("Фоновые иллюстрации", Modifier.padding(top = 8.dp))
            }
            item {
                DuoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Уютный фон", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Тонкие узоры под контентом: дом, травы, волны, линии",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = appearance.patternEnabled,
                            onCheckedChange = appViewModel::setPatternEnabled,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Прозрачность",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        DuoPill("${appearance.patternOpacity}%")
                    }
                    Slider(
                        value = appearance.patternOpacity.toFloat(),
                        onValueChange = { appViewModel.setPatternOpacity(it.toInt()) },
                        valueRange = 0f..20f,
                        steps = 19,
                        enabled = appearance.patternEnabled,
                    )
                    Text(
                        "0 % — узор выключен, 20 % — заметный, но текст остаётся читаемым.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppearanceTopBar(onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
        }
        Spacer(Modifier.width(4.dp))
        Text("Оформление", style = MaterialTheme.typography.headlineSmall)
    }
}

/** Восемь пресетов + «свой цвет». Кружки — реальные цвета схемы, не картинки. */
@Composable
private fun PaletteGrid(
    selected: DuoPalette?,
    customSeed: Color?,
    onSelect: (DuoPalette) -> Unit,
    onOpenPicker: () -> Unit,
) {
    val rows = DuoPalette.entries.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { palette ->
                    PaletteTile(
                        palette = palette,
                        selected = selected == palette && customSeed == null,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(palette) },
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PaletteTile(
    palette: DuoPalette,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val isNothingTile = palette == DuoPalette.NOTHING_MONO
    Surface(
        modifier = modifier.clickable { onClick() },
        shape = MaterialTheme.shapes.large,
        color = if (isNothingTile) Color(0xFF0A0A0A) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (selected) {
            androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(palette.seed, palette.secondary))
                        )
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(palette.tertiary)
                )
                Spacer(Modifier.weight(1f))
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "Выбрано",
                        tint = if (isNothingTile) NothingColors.red else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                palette.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (isNothingTile) Color(0xFFEDEDED) else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                palette.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (isNothingTile) Color(0xFF9E9E9E) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Простой выбор своего цвета: 12 тёплых оттенков вместо сторонней библиотеки. */
@Composable
private fun ColorPickerRow(onPick: (Color) -> Unit) {
    val swatches = remember {
        listOf(
            Color(0xFFE2734F), Color(0xFFC4503A), Color(0xFFE0A64A), Color(0xFFB98A3C),
            Color(0xFF7E9B72), Color(0xFF4F6B4A), Color(0xFF69A5AE), Color(0xFF2F6E7E),
            Color(0xFFA98BD6), Color(0xFF6C4FA0), Color(0xFFE08AA8), Color(0xFFB4466B),
        )
    }
    Column {
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(swatches) { color ->
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(color)
                        .clickable { onPick(color) }
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Любой оттенок превращается в полноценную Material 3-схему для светлой и тёмной темы.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Строка выбора иконки: живое превью + название + подсказка. */
@Composable
private fun IconOptionRow(
    icon: DuoAppIcon,
    selected: Boolean,
    autoPreview: DuoAppIcon,
    onClick: () -> Unit,
) {
    val previewIcon = if (icon == DuoAppIcon.AUTO) autoPreview else icon
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { onClick() }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LauncherIconPreview(previewIcon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                icon.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            )
            Text(
                icon.hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = "Выбрано",
                tint = DuoTheme.extended.indicator,
            )
        }
    }
}

/**
 * Превью иконки из тех же drawable, что уходят в лаунчер:
 * background-градиент + foreground-вектор, обрезанные в сквиркл.
 */
@Composable
fun LauncherIconPreview(icon: DuoAppIcon, size: Int = 54) {
    val backgroundRes = when (icon) {
        DuoAppIcon.LIGHT, DuoAppIcon.AUTO -> R.drawable.ic_launcher_background_light
        DuoAppIcon.DARK -> R.drawable.ic_launcher_background_dark
        DuoAppIcon.NOTHING -> R.drawable.ic_launcher_background_nothing
        DuoAppIcon.COAZY -> R.drawable.ic_launcher_background_cozy
    }
    val foregroundRes = when (icon) {
        DuoAppIcon.LIGHT, DuoAppIcon.AUTO -> R.drawable.ic_launcher_foreground_light
        DuoAppIcon.DARK -> R.drawable.ic_launcher_foreground_dark
        DuoAppIcon.NOTHING -> R.drawable.ic_launcher_foreground_nothing
        DuoAppIcon.COAZY -> R.drawable.ic_launcher_foreground_cozy
    }
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(percent = 30)),
    ) {
        androidx.compose.foundation.Image(
            painter = painterResource(backgroundRes),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        )
        androidx.compose.foundation.Image(
            painter = painterResource(foregroundRes),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        )
    }
}
