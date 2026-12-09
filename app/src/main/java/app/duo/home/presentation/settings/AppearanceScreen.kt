package app.duo.home.presentation.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.theme.LocalDuoSettings
import app.duo.home.core.ui.BackgroundSection
import app.duo.home.core.ui.DuoCard
import app.duo.home.core.ui.DuoScreenContainer
import app.duo.home.core.ui.SectionTitle
import app.duo.home.core.ui.rememberDuoHaptics
import app.duo.home.domain.model.PalettePreset
import app.duo.home.domain.model.ThemeMode

/** Конструктор внешнего вида: темы, палитры, Nothing OS стиль и уютные фоны. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val haptics = rememberDuoHaptics()
    var showColorPicker by remember { mutableStateOf(false) }

    DuoScreenContainer(section = BackgroundSection.NEUTRAL) {
        Column(Modifier.fillMaxWidth()) {
            TopAppBar(
                title = { Text("Внешний вид") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Переключатель «Перейти на её дизайн»
                DuoCard(
                    containerColor = if (settings.nothingMode) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Стиль Nothing OS (Дизайн любимой)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Точечная типографика, чёрный фон и красный акцент — как на её Nothing Phone",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.nothingMode,
                            onCheckedChange = {
                                haptics.nothingPulse()
                                viewModel.setNothingMode(it)
                            },
                        )
                    }
                }

                SectionTitle("Тема оформления")
                DuoCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.mode == mode,
                                onClick = {
                                    haptics.tap()
                                    viewModel.setMode(mode)
                                },
                                label = {
                                    Text(
                                        when (mode) {
                                            ThemeMode.LIGHT -> "Светлая"
                                            ThemeMode.DARK -> "Тёмная"
                                            ThemeMode.SYSTEM -> "Системная"
                                            ThemeMode.AMOLED -> "AMOLED"
                                        },
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Material You (динамические цвета)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Палитра из обоев системы (Android 12+)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.dynamicColor,
                            onCheckedChange = {
                                haptics.tap()
                                viewModel.setDynamicColor(it)
                            },
                        )
                    }
                }

                SectionTitle("Уютная палитра")
                DuoCard {
                    PaletteGrid(
                        selectedId = settings.paletteId,
                        onSelect = {
                            haptics.tap()
                            viewModel.setPalette(it)
                        },
                        onCustomClick = { showColorPicker = true },
                        customColor = settings.customColorArgb,
                    )
                }

                SectionTitle("Фоновые иллюстрации")
                DuoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Уютные узоры под контентом", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Лёгкие иллюстрации на экранах — не мешают чтению",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.backgroundIllustrations,
                            onCheckedChange = {
                                haptics.tap()
                                viewModel.setBackgroundIllustrations(it)
                            },
                        )
                    }
                    if (settings.backgroundIllustrations) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Прозрачность фона: ${settings.backgroundOpacity}%",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Slider(
                            value = settings.backgroundOpacity.toFloat(),
                            onValueChange = { viewModel.setBackgroundOpacity(it.toInt()) },
                            valueRange = 0f..20f,
                            steps = 19,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showColorPicker) {
        ColorPickerDialog(
            initial = settings.customColorArgb?.let { Color(it.toInt()) } ?: Color(PalettePreset.LATTE.seed.toInt()),
            onDismiss = { showColorPicker = false },
            onApply = { color ->
                haptics.confirm()
                viewModel.setCustomColor(color.toArgb().toLong() and 0xFFFFFFFFL)
                showColorPicker = false
            },
        )
    }
}

@Composable
private fun PaletteGrid(
    selectedId: String,
    onSelect: (String) -> Unit,
    onCustomClick: () -> Unit,
    customColor: Long?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PalettePreset.entries.chunked(4).forEach { rowPresets ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowPresets.forEach { preset ->
                    val selected = selectedId == preset.id
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelect(preset.id) },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .background(Color(preset.seed.toInt()), CircleShape)
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            width = 3.dp,
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = CircleShape,
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            presetLabel(preset),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                        )
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(
                        customColor?.let { Color(it.toInt()) } ?: MaterialTheme.colorScheme.surfaceVariant,
                        CircleShape,
                    )
                    .border(
                        width = if (selectedId == PalettePreset.CUSTOM_ID) 3.dp else 0.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                    ),
            )
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = onCustomClick) {
                Text("Свой цвет → соберём гармоничную схему")
            }
        }
    }
}

private fun presetLabel(preset: PalettePreset): String = when (preset) {
    PalettePreset.LATTE -> "Тёплый латте"
    PalettePreset.SAGE -> "Шалфей и лес"
    PalettePreset.LAVENDER -> "Лавандовый вечер"
    PalettePreset.SEA -> "Морской бриз"
    PalettePreset.NOTHING_MONO -> "Nothing Red/Mono"
    PalettePreset.PEACH -> "Персиковый рассвет"
    PalettePreset.MINT -> "Мятный шёпот"
    PalettePreset.GRAPHITE -> "Графитовый уют"
}

/** Простой и дружелюбный Color Picker: оттенок + насыщенность/яркость. */
@Composable
fun ColorPickerDialog(
    initial: Color,
    onDismiss: () -> Unit,
    onApply: (Color) -> Unit,
) {
    var hue by remember { mutableStateOf(colorToHue(initial)) }
    var saturation by remember { mutableStateOf(0.7f) }
    var value by remember { mutableStateOf(0.85f) }

    val preview = Color.hsv(hue, saturation, value)

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        DuoCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text("Выбери свой цвет", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .background(preview, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Так будет выглядеть акцент",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }

            Spacer(Modifier.height(14.dp))
            Text("Оттенок: ${hue.toInt()}°")
            Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)

            Text("Насыщенность")
            Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..1f)

            Text("Яркость")
            Slider(value = value, onValueChange = { value = it }, valueRange = 0.2f..1f)

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss) { Text("Отмена") }
                Button(onClick = { onApply(preview) }) { Text("Готово") }
            }
        }
    }
}

private fun colorToHue(color: Color): Float {
    val out = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), out)
    return out[0]
}
