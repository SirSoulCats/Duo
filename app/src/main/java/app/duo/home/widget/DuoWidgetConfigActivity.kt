package app.duo.home.widget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.theme.AppearanceSettings
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.preferences.AppearancePreferences
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import javax.inject.Inject

/**
 * Конструктор «Универсального виджета 2.0»: 4 скина + ползунок прозрачности фона 20…100 %.
 * Открывается из «Ещё → Настройка виджета».
 */
@AndroidEntryPoint
class DuoWidgetConfigActivity : ComponentActivity() {

    @Inject lateinit var appearance: AppearancePreferences
    private val viewModel: WidgetConfigViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var settings by remember { mutableStateOf<AppearanceSettings?>(null) }
            LaunchedEffect(Unit) { appearance.settings.collectLatest { settings = it } }
            val current = settings ?: return@setContent
            DuoTheme(settings = current) {
                WidgetConfigScreen(viewModel = viewModel, onBack = { finish() })
            }
        }
    }
}

@Composable
fun WidgetConfigScreen(viewModel: WidgetConfigViewModel, onBack: () -> Unit) {
    val config by viewModel.state.collectAsStateWithLifecycle()
    val accent = DuoTheme.style.accent

    DuoScreenContainer(kind = BackgroundKind.PLAIN) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                }
                DuoHeadline("Настройка виджета", style = MaterialTheme.typography.titleLarge, rows = 8)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Скин и прозрачность общие для всех виджетов Duo на рабочем столе.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            WidgetSkin.entries.forEach { skin ->
                val selected = config.skinId == skin.id
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .background(
                            color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(18.dp),
                        )
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(18.dp),
                        )
                        .clickable { viewModel.setSkin(skin) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkinSwatches(skin = skin)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(skin.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            skin.blurb,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (selected) {
                        Text("✓", style = MaterialTheme.typography.titleMedium, color = accent)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "Прозрачность фона: ${config.opacityPercent} %",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Slider(
                value = config.opacityPercent.toFloat(),
                onValueChange = { viewModel.setOpacity(it.toInt()) },
                valueRange = WidgetSkins.MIN_OPACITY.toFloat()..WidgetSkins.MAX_OPACITY.toFloat(),
                steps = WidgetSkins.MAX_OPACITY - WidgetSkins.MIN_OPACITY - 1,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Сквозь фон виджета будут просвечивать обои рабочего стола.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { viewModel.apply(); onBack() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Применить и закрыть")
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** Мини-превью палитры скина тремя кружками. */
@Composable
private fun SkinSwatches(skin: WidgetSkin) {
    val colors = WidgetSkins.colors(skin, dark = skin == WidgetSkin.NOTHING, opacityPercent = 100)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(colors.bg, colors.card, colors.accent).forEach { c ->
            Box(
                Modifier
                    .size(22.dp)
                    .background(Color(c.toInt()), RoundedCornerShape(11.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(11.dp)),
            )
        }
    }
}
