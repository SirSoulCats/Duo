package app.duo.home.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.zIndex
import app.duo.home.ui.theme.DuoTheme
import app.duo.home.ui.theme.DuoWorld
import app.duo.home.ui.theme.NothingColors

/**
 * Обёртка экрана Duo: цвет фона + уютный узор + контент сверху.
 *
 * Использование:
 * ```
 * DuoScreenContainer(pattern = DuoPattern.HOME) {
 *     LazyColumn { … }
 * }
 * ```
 *
 * Контенту ничего не нужно знать про тему: узор сам перекрашивается под палитру
 * и уважает ползунок прозрачности из настроек.
 */
@Composable
fun DuoScreenContainer(
    pattern: DuoPattern,
    modifier: Modifier = Modifier,
    opacity: Float? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val extended = DuoTheme.extended
    val background = when (extended.world) {
        DuoWorld.NOTHING -> NothingColors.black
        DuoWorld.COZY -> MaterialTheme.colorScheme.background
    }
    val effective = opacity ?: if (extended.world == DuoWorld.NOTHING) 0.04f else 0.08f

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (extended.world == DuoWorld.NOTHING) Modifier.statusBarsPadding() else Modifier
            ),
    ) {
        // Подложка — отдельным слоем, чтобы узор не «просвечивал» сквозь имя цвета.
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize().zIndex(0f)) {
            drawRect(background)
        }
        DuoBackgroundPattern(
            pattern = pattern,
            opacity = effective,
            modifier = Modifier.fillMaxSize().zIndex(0.1f),
        )
        Box(
            modifier = Modifier.fillMaxSize().zIndex(1f),
            content = content,
        )
    }
}

/** Вариант без узора — для экранов-«диалогов» и полноэкранного QR. */
@Composable
fun DuoPlainContainer(
    modifier: Modifier = Modifier,
    background: Color = MaterialTheme.colorScheme.background,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { drawRect(background) }
        content()
    }
}
