package app.duo.home.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import app.duo.home.core.theme.LocalDuoSettings

/**
 * Контейнер экрана Duo: рисует уютный полупрозрачный фоновый узор
 * под контентом с учётом выбранной палитры и ползунка прозрачности (0–20%).
 */
@Composable
fun DuoScreenContainer(
    section: BackgroundSection,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val settings = LocalDuoSettings.current
    val enabled = settings.backgroundIllustrations && settings.backgroundOpacity > 0
    val opacity = settings.backgroundOpacity / 100f
    val patternColor = MaterialTheme.colorScheme.onBackground

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                if (enabled) {
                    drawCozyBackground(section, patternColor, opacity)
                }
            },
        content = content,
    )
}
