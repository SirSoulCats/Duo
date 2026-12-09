package app.duo.home.presentation.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.duo.home.core.datastore.DuoPreferences
import app.duo.home.core.theme.CozyPreset
import app.duo.home.core.theme.NothingRed
import app.duo.home.core.theme.ThemeMode
import app.duo.home.presentation.components.CozySection
import app.duo.home.presentation.components.DuoScreenContainer
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(
    prefs: DuoPreferences,
    onBack: () -> Unit,
    onThemeModeChange: suspend (ThemeMode) -> Unit,
    onPresetChange: suspend (CozyPreset) -> Unit,
    onCustomSeedChange: suspend (Int?) -> Unit,
    onNothingModeChange: suspend (Boolean) -> Unit,
    onDynamicColorChange: suspend (Boolean) -> Unit,
    onBackgroundsEnabledChange: suspend (Boolean) -> Unit,
    onBackgroundOpacityChange: suspend (Float) -> Unit
) {
    val scope = rememberCoroutineScope()

    DuoScreenContainer(section = CozySection.DASHBOARD, prefs = prefs) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SettingsHeader(title = "Внешний вид", onBack = onBack)

            SettingsGroup(title = "Ничего-стиль") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color.Black, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(NothingRed, CircleShape)
                        )
                    }
                    Spacer(Modifier.size(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Стиль Nothing OS",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Дизайн любимой: AMOLED, точечная типографика, " +
                                "красный акцент, её иконка и уведомления",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.nothingOsMode,
                        onCheckedChange = { scope.launch { onNothingModeChange(it) } }
                    )
                }
            }

            SettingsGroup(title = "Цвета системы") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Material You (Dynamic Color)", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = "Подхватить палитру обоев и системной темы. " +
                                "Доступно на Android 12+",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.useDynamicColor,
                        enabled = !prefs.nothingOsMode,
                        onCheckedChange = { scope.launch { onDynamicColorChange(it) } }
                    )
                }
            }

            SettingsGroup(title = "Тема") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        ThemeOptionRow(
                            label = mode.label(),
                            selected = prefs.themeMode == mode,
                            enabled = !prefs.nothingOsMode,
                            onClick = { scope.launch { onThemeModeChange(mode) } }
                        )
                    }
                }
            }

            SettingsGroup(title = "Уютная палитра") {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = if (prefs.nothingOsMode) {
                            "Пока включён стиль Nothing OS — палитра и свой цвет временно неактивны. " +
                                "Выключите Nothing Mode, чтобы вернуть уютные цвета."
                        } else {
                            "Выберите настроение — цвета подстроятся под светлую и тёмную тему"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CozyPreset.entries.forEach { preset ->
                            PresetChip(
                                preset = preset,
                                selected = prefs.preset == preset,
                                enabled = !prefs.nothingOsMode,
                                onClick = {
                                    scope.launch {
                                        onPresetChange(preset)
                                        onCustomSeedChange(null)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            SettingsGroup(title = "Свой цвет") {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Любой цвет станет акцентом приложения",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    CustomColorRow(
                        selectedArgb = prefs.customSeedArgb,
                        enabled = !prefs.nothingOsMode,
                        onPick = { argb -> scope.launch { onCustomSeedChange(argb) } }
                    )
                }
            }

            SettingsGroup(title = "Фоны") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Фоновые иллюстрации", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = "Лёгкие узоры под контентом разделов",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.backgroundsEnabled,
                        onCheckedChange = { scope.launch { onBackgroundsEnabledChange(it) } }
                    )
                }
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Прозрачность",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "${(prefs.backgroundOpacity * 100).toInt()}%",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.backgroundOpacity,
                        onValueChange = { scope.launch { onBackgroundOpacityChange(it) } },
                        valueRange = 0f..0.20f,
                        enabled = prefs.backgroundsEnabled
                    )
                    Text(
                        text = "По умолчанию 5–8% в тёмной теме и 6–10% в светлой — " +
                            "текст остаётся максимально читаемым",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ThemeOptionRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(if (selected) 1.02f else 1f, label = "themeScale")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun PresetChip(
    preset: CozyPreset,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val color by animateColorAsState(preset.seed, label = "presetColor")
    FilterChip(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        label = { Text(preset.label) },
        leadingIcon = {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .background(color, CircleShape)
            )
        }
    )
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun CustomColorRow(
    selectedArgb: Int?,
    enabled: Boolean,
    onPick: (Int) -> Unit
) {
    val swatches = listOf(
        0xFF7A5C3E, 0xFF4F7A56, 0xFF6C5B8F, 0xFF3D6E9E,
        0xFFA85A62, 0xFFB07C2E, 0xFF2E7D74, 0xFF555555
    ).map { it.toInt() }
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        swatches.forEach { argb ->
            val selected = selectedArgb == argb
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (selected) 3.dp else 0.dp,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                        shape = CircleShape
                    )
                    .clickable(enabled = enabled) { onPick(argb) },
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White
                    )
                }
            }
        }
    }
}

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "Как в системе"
    ThemeMode.LIGHT -> "Светлая"
    ThemeMode.DARK -> "Тёмная"
    ThemeMode.AMOLED -> "AMOLED Black"
}
