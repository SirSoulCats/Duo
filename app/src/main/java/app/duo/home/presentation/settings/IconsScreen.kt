package app.duo.home.presentation.settings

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.duo.home.core.datastore.AppIconChoice
import app.duo.home.core.datastore.DuoPreferences
import app.duo.home.core.theme.NothingRed
import app.duo.home.presentation.components.CozySection
import app.duo.home.presentation.components.DuoScreenContainer
import kotlinx.coroutines.launch

@Composable
fun IconsScreen(
    prefs: DuoPreferences,
    onBack: () -> Unit,
    onIconChoiceChange: suspend (AppIconChoice) -> Unit
) {
    val scope = rememberCoroutineScope()

    DuoScreenContainer(section = CozySection.TASKS, prefs = prefs) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SettingsHeader(title = "Иконка приложения", onBack = onBack)

            SettingsGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            scope.launch { onIconChoiceChange(AppIconChoice.AUTO) }
                        }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = prefs.iconChoice == AppIconChoice.AUTO,
                        onClick = { scope.launch { onIconChoiceChange(AppIconChoice.AUTO) } }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Автоматически под тему", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = "Светлая тема → светлая, тёмная → тёмная, " +
                                "Nothing Mode → её иконка",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            SettingsGroup(title = "Или выбрать вручную") {
                IconChoiceRow(
                    choice = AppIconChoice.LIGHT,
                    title = "Светлая уютная",
                    subtitle = "Тёплые пастельные домики на кремовом фоне",
                    selected = prefs.iconChoice == AppIconChoice.LIGHT,
                    preview = { IconPreviewLight() },
                    onClick = { scope.launch { onIconChoiceChange(AppIconChoice.LIGHT) } }
                )
                IconChoiceRow(
                    choice = AppIconChoice.DARK,
                    title = "Тёмная уютная",
                    subtitle = "Свечение тёплых окон на глубоком синем",
                    selected = prefs.iconChoice == AppIconChoice.DARK,
                    preview = { IconPreviewDark() },
                    onClick = { scope.launch { onIconChoiceChange(AppIconChoice.DARK) } }
                )
                IconChoiceRow(
                    choice = AppIconChoice.NOTHING,
                    title = "Nothing OS",
                    subtitle = "Матовая чёрная, белая dot-matrix графика и красная точка",
                    selected = prefs.iconChoice == AppIconChoice.NOTHING,
                    preview = { IconPreviewNothing() },
                    onClick = { scope.launch { onIconChoiceChange(AppIconChoice.NOTHING) } }
                )
                IconChoiceRow(
                    choice = AppIconChoice.COZY,
                    title = "Символичная",
                    subtitle = "Сердце с домиком — про двоих",
                    selected = prefs.iconChoice == AppIconChoice.COZY,
                    preview = { IconPreviewCozy() },
                    onClick = { scope.launch { onIconChoiceChange(AppIconChoice.COZY) } }
                )
            }

            Text(
                text = "У каждой иконки есть слой <monochrome>: Android 13–16 и Nothing Icon Pack " +
                    "могут перекрашивать её под светлую или тёмную системную тему.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
            Text(
                text = "Если лаунчер не обновил иконку сразу — это нормально, " +
                    "он подхватит её в течение пары секунд. На некоторых прошивках помогает " +
                    "перезапуск лаунчера.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun IconChoiceRow(
    choice: AppIconChoice,
    title: String,
    subtitle: String,
    selected: Boolean,
    preview: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        preview()
        Spacer(Modifier.size(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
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
private fun IconFrame(brush: Brush, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(brush)
            .border(
                width = 1.dp,
                color = Color.Black.copy(alpha = 0.06f),
                shape = RoundedCornerShape(16.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun IconPreviewLight() {
    IconFrame(Brush.verticalGradient(listOf(Color(0xFFFDF6EC), Color(0xFFF6E7D3)))) {
        Row(horizontalArrangement = Arrangement.Center) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .background(Color(0xFF8FAE8B), RoundedCornerShape(4.dp))
            )
            Spacer(Modifier.size(2.dp))
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .background(Color(0xFFE8B79A), RoundedCornerShape(4.dp))
            )
        }
    }
}

@Composable
private fun IconPreviewDark() {
    IconFrame(Brush.verticalGradient(listOf(Color(0xFF0F1524), Color(0xFF131A2B)))) {
        Row(horizontalArrangement = Arrangement.Center) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .background(Color(0xFFE8A857), RoundedCornerShape(4.dp))
            )
            Spacer(Modifier.size(2.dp))
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .background(Color(0xFFA79BD4), RoundedCornerShape(4.dp))
            )
        }
    }
}

@Composable
private fun IconPreviewNothing() {
    IconFrame(Brush.verticalGradient(listOf(Color.Black, Color.Black))) {
        Box(contentAlignment = Alignment.Center) {
            Row {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .background(Color.White, CircleShape)
                    )
                    Spacer(Modifier.size(2.dp))
                }
            }
            Box(
                modifier = Modifier
                    .padding(start = 22.dp, top = 18.dp)
                    .size(5.dp)
                    .background(NothingRed, CircleShape)
            )
        }
    }
}

@Composable
private fun IconPreviewCozy() {
    IconFrame(Brush.verticalGradient(listOf(Color(0xFFE3B7B0), Color(0xFFD9A9A2)))) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(22.dp)
        )
    }
}
