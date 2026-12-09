package app.duo.home.presentation.settings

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.R
import app.duo.home.core.ui.BackgroundSection
import app.duo.home.core.ui.DuoCard
import app.duo.home.core.ui.DuoScreenContainer
import app.duo.home.core.ui.rememberDuoHaptics
import app.duo.home.domain.model.IconMode
import app.duo.home.domain.model.IconVariant

/**
 * Экран иконки: «Автоматически под тему» или любой из 4 вариантов вручную.
 * Каждая иконка — adaptive-icon с векторным слоем monochrome для Android 13+.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppIconScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val haptics = rememberDuoHaptics()

    DuoScreenContainer(section = BackgroundSection.NEUTRAL) {
        Column(Modifier.fillMaxWidth()) {
            TopAppBar(
                title = { Text("Иконка приложения") },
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
                DuoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = settings.iconMode == IconMode.AUTO,
                            onClick = {
                                haptics.tap()
                                viewModel.setIconMode(IconMode.AUTO)
                                viewModel.syncIcon()
                            },
                        )
                        Column {
                            Text("Автоматически под выбранную тему", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Светлая → Light, Тёмная → Dark, Nothing → Nothing",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = settings.iconMode == IconMode.MANUAL,
                            onClick = {
                                haptics.tap()
                                viewModel.setIconMode(IconMode.MANUAL)
                                viewModel.syncIcon()
                            },
                        )
                        Text("Выбрать вручную любую из 4 иконок", style = MaterialTheme.typography.titleSmall)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconVariant.entries.take(2).forEach { variant ->
                        IconVariantCard(
                            variant = variant,
                            selected = settings.manualIcon == variant && settings.iconMode == IconMode.MANUAL,
                            onClick = {
                                haptics.confirm()
                                viewModel.setManualIcon(variant)
                                viewModel.syncIcon()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconVariant.entries.drop(2).forEach { variant ->
                        IconVariantCard(
                            variant = variant,
                            selected = settings.manualIcon == variant && settings.iconMode == IconMode.MANUAL,
                            onClick = {
                                haptics.confirm()
                                viewModel.setManualIcon(variant)
                                viewModel.syncIcon()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Text(
                    "Иконка на рабочем столе обновится сразу. Все варианты поддерживают системные тематические иконки (слой monochrome).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun IconVariantCard(
    variant: IconVariant,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (bgRes, fgRes, title) = when (variant) {
        IconVariant.LIGHT -> Triple(R.drawable.ic_duo_light_bg, R.drawable.ic_duo_light_fg, "Светлая уютная")
        IconVariant.DARK -> Triple(R.drawable.ic_duo_dark_bg, R.drawable.ic_duo_dark_fg, "Тёмная уютная")
        IconVariant.NOTHING -> Triple(R.drawable.ic_duo_nothing_bg, R.drawable.ic_duo_nothing_fg, "Nothing (dot-matrix)")
        IconVariant.COZY -> Triple(R.drawable.ic_duo_cozy_bg, R.drawable.ic_duo_cozy_fg, "Символичная")
    }

    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                IconPreview(bgRes = bgRes, fgRes = fgRes, size = 88.dp)
                if (selected) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "Выбрано",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

/** Превью адаптивной иконки: фоновый слой + foreground из VectorDrawable. */
@Composable
fun IconPreview(bgRes: Int, fgRes: Int, size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.24f))
            .background(Color.Transparent),
    ) {
        Image(
            painter = painterResource(bgRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Image(
            painter = painterResource(fgRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (size >= 64.dp) {
            Box(
                Modifier
                    .fillMaxSize()
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(size * 0.24f),
                    ),
            )
        }
    }
}
