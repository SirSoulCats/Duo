package app.duo.home.presentation.appearance

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.duo.home.R
import app.duo.home.core.design.BackgroundMotif
import app.duo.home.core.design.DuoCard
import app.duo.home.core.design.DuoChoiceChip
import app.duo.home.core.design.DuoScreenContainer
import app.duo.home.core.design.DuoSectionHeader
import app.duo.home.core.design.DuoSwitchRow
import app.duo.home.core.design.rememberDuoHaptics
import app.duo.home.core.theme.ColorMath
import app.duo.home.core.theme.DuoColorSchemeFactory
import app.duo.home.core.theme.DuoPalettes
import app.duo.home.core.theme.DuoTheme
import app.duo.home.domain.model.AppIconVariant
import app.duo.home.domain.model.AppearanceSettings
import app.duo.home.domain.model.IconPreference
import app.duo.home.domain.model.PaletteId
import app.duo.home.domain.model.ThemeMode
import app.duo.home.presentation.common.Labels

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    settings: AppearanceSettings,
    viewModel: AppearanceViewModel,
    onBack: () -> Unit
) {
    val haptics = rememberDuoHaptics()
    val dimens = DuoTheme.dimens

    DuoScreenContainer(
        motif = BackgroundMotif.DUO,
        topBar = {
            TopAppBar(
                title = { Text(text = "Внешний вид", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBack,
                            contentDescription = "Назад",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { padding: PaddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = dimens.screenPadding)
        ) {
            Spacer(Modifier.height(4.dp))

            // ---------------------------------------------------------- режим темы
            DuoSectionHeader(title = "Режим темы")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEach { mode ->
                    DuoChoiceChip(
                        text = Labels.themeMode(mode),
                        selected = settings.themeMode == mode,
                        onClick = {
                            haptics.tap()
                            viewModel.setThemeMode(mode)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // ------------------------------------------------------------- палитры
            DuoSectionHeader(title = "Палитра")
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(PaletteId.presets, key = { it.key }) { palette ->
                    PaletteSwatch(
                        paletteId = palette,
                        customSeed = settings.customSeedArgb,
                        selected = settings.paletteId == palette && !settings.nothingMode,
                        onClick = {
                            haptics.tap()
                            viewModel.setPalette(palette)
                        }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            CustomColorCard(
                settings = settings,
                onSeedChange = { argb -> viewModel.setCustomSeed(argb) }
            )

            Spacer(Modifier.height(20.dp))

            // ---------------------------------------------- Nothing OS и Material You
            DuoSectionHeader(title = "Особые режимы")
            Spacer(Modifier.height(10.dp))
            DuoCard {
                DuoSwitchRow(
                    title = "Стиль Nothing OS (дизайн любимой)",
                    subtitle = "Точечная типографика, чёрный фон, красные акценты — как на Nothing Phone",
                    checked = settings.nothingMode,
                    onCheckedChange = {
                        haptics.confirm()
                        viewModel.setNothingMode(it)
                    }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    DuoSwitchRow(
                        title = "Цвета из обоев (Material You)",
                        subtitle = "Доступно на Android 12 и новее",
                        checked = settings.dynamicColor && !settings.nothingMode,
                        enabled = !settings.nothingMode,
                        onCheckedChange = {
                            haptics.tap()
                            viewModel.setDynamicColor(it)
                        }
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // --------------------------------------------------------------- иконка
            DuoSectionHeader(title = "Иконка приложения")
            Spacer(Modifier.height(10.dp))
            DuoCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DuoChoiceChip(
                        text = "Автоматически",
                        selected = settings.iconPreference == IconPreference.AUTO,
                        onClick = {
                            haptics.tap()
                            viewModel.setIconPreference(IconPreference.AUTO)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    DuoChoiceChip(
                        text = "Вручную",
                        selected = settings.iconPreference == IconPreference.MANUAL,
                        onClick = {
                            haptics.tap()
                            viewModel.setIconPreference(IconPreference.MANUAL)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AppIconVariant.entries.forEach { variant ->
                        IconPreview(
                            variant = variant,
                            selected = settings.resolveIcon(isSystemDarkNow(settings)) == variant,
                            onClick = {
                                haptics.confirm()
                                viewModel.setManualIcon(variant)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Рабочий стол обновится через пару секунд. Если иконка не сменилась — сверните и разверните меню приложений.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(20.dp))

            // -------------------------------------------------------- фоновые узоры
            DuoSectionHeader(title = "Фоновые иллюстрации")
            Spacer(Modifier.height(10.dp))
            DuoCard {
                DuoSwitchRow(
                    title = "Уютные узоры под контентом",
                    subtitle = "Мягкие полупрозрачные рисунки — не мешают читать",
                    checked = settings.cozyBackgroundEnabled,
                    onCheckedChange = {
                        haptics.tap()
                        viewModel.setBackgroundEnabled(it)
                    }
                )
                if (settings.cozyBackgroundEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Прозрачность: ${(settings.cozyBackgroundAlpha * 100).toInt()} %",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = settings.cozyBackgroundAlpha,
                        onValueChange = { viewModel.setBackgroundAlpha(it) },
                        valueRange = 0f..0.20f
                    )
                    BackgroundPreview()
                }
            }

            Spacer(Modifier.height(20.dp))

            // ---------------------------------------------------------- предпросмотр
            DuoSectionHeader(title = "Предпросмотр")
            Spacer(Modifier.height(10.dp))
            DuoCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Так выглядит карточка",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Тема: ${Labels.themeMode(settings.themeMode)} · " +
                                if (settings.nothingMode) "Nothing OS" else Labels.palette(settings.paletteId),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DuoChoiceChip(text = "Основная кнопка", selected = true, onClick = {}, modifier = Modifier.weight(1f))
                    DuoChoiceChip(text = "Вторичная", selected = false, onClick = {}, modifier = Modifier.weight(1f))
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "Настройки темы хранятся только на этом телефоне: у каждого своя.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun PaletteSwatch(
    paletteId: PaletteId,
    customSeed: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val seed = remember(paletteId, customSeed) { DuoPalettes.seedOf(paletteId, customSeed) }
    val scheme = remember(seed) { DuoColorSchemeFactory.forSeed(seed, dark = false, amoled = false) }
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(seed))
                .border(if (selected) 3.dp else 1.dp, borderColor, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(scheme.primary.copy(alpha = 0.85f))
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = Labels.palette(paletteId),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            modifier = Modifier.width(74.dp)
        )
    }
}

@Composable
private fun CustomColorCard(
    settings: AppearanceSettings,
    onSeedChange: (Int) -> Unit
) {
    val hsl = remember(settings.customSeedArgb) { ColorMath.argbToHsl(settings.customSeedArgb) }
    var hue = hsl[0]
    var saturation = hsl[1]

    DuoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Свой цвет",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(settings.customSeedArgb))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Ползунки оттенка и насыщенности — схема соберётся сама",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
                            Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF),
                            Color(0xFFFF0000)
                        )
                    )
                )
        )
        Slider(
            value = hue,
            onValueChange = {
                hue = it
                onSeedChange(ColorMath.hslToArgb(it, saturation, 0.5f))
            },
            valueRange = 0f..360f
        )
        Text(
            text = "Насыщенность: ${(saturation * 100).toInt()} %",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = saturation,
            onValueChange = {
                saturation = it
                onSeedChange(ColorMath.hslToArgb(hue, it, 0.5f))
            },
            valueRange = 0.1f..1f
        )
    }
}

@Composable
private fun IconPreview(
    variant: AppIconVariant,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val backgroundRes = when (variant) {
        AppIconVariant.LIGHT -> R.drawable.ic_launcher_bg_light
        AppIconVariant.DARK -> R.drawable.ic_launcher_bg_dark
        AppIconVariant.NOTHING -> R.drawable.ic_launcher_bg_nothing
        AppIconVariant.COZY -> R.drawable.ic_launcher_bg_cozy
    }
    val foregroundRes = when (variant) {
        AppIconVariant.LIGHT -> R.drawable.ic_launcher_fg_light
        AppIconVariant.DARK -> R.drawable.ic_launcher_fg_dark
        AppIconVariant.NOTHING -> R.drawable.ic_launcher_fg_nothing
        AppIconVariant.COZY -> R.drawable.ic_launcher_fg_cozy
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(shape)
                .border(if (selected) 2.dp else 1.dp, borderColor, shape)
                .clickable(onClick = onClick)
        ) {
            Image(
                painter = painterResource(id = backgroundRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Image(
                painter = painterResource(id = foregroundRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = Labels.icon(variant),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BackgroundPreview() {
    val tint = MaterialTheme.colorScheme.onSurface
    val alpha = DuoTheme.style.appearance.cozyBackgroundAlpha
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Image(
            painter = painterResource(id = BackgroundMotif.HOME.drawableRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = ColorFilter.tint(tint.copy(alpha = alpha)),
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Для подписи «какая иконка сейчас активна» без доступа к системе. */
private fun isSystemDarkNow(settings: AppearanceSettings): Boolean =
    settings.themeMode == ThemeMode.DARK || settings.themeMode == ThemeMode.AMOLED
