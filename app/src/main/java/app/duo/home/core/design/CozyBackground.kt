package app.duo.home.core.design

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import app.duo.home.R
import app.duo.home.core.theme.DuoTheme

/** Узор-«водяной знак» для каждого раздела. */
enum class BackgroundMotif(@DrawableRes val drawableRes: Int) {
    HOME(R.drawable.bg_home),
    KITCHEN(R.drawable.bg_kitchen),
    TASKS(R.drawable.bg_tasks),
    FINANCE(R.drawable.bg_finance),
    DUO(R.drawable.bg_duo)
}

/**
 * Каркас экрана: мягкий градиент + полупрозрачный уютный узор под контентом.
 * Прозрачность берётся из настроек (0–20 %), узор окрашивается в цвет текущей темы.
 */
@Composable
fun DuoScreenContainer(
    motif: BackgroundMotif,
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    val style = DuoTheme.style
    val appearance = style.appearance
    val colors = MaterialTheme.colorScheme
    val backgroundBrush = Brush.verticalGradient(
        colors = listOf(colors.surface, colors.surfaceContainerLow, colors.surface)
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundBrush)
    ) {
        if (appearance.cozyBackgroundEnabled && appearance.cozyBackgroundAlpha > 0.001f) {
            CozyWatermark(
                motif = motif,
                alpha = appearance.cozyBackgroundAlpha,
                tint = if (style.isNothing) Color.White else colors.onSurface
            )
        }

        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.onBackground,
            topBar = topBar,
            bottomBar = bottomBar,
            floatingActionButton = floatingActionButton,
            snackbarHost = snackbarHost,
            content = content
        )
    }
}

@Composable
private fun CozyWatermark(
    motif: BackgroundMotif,
    alpha: Float,
    tint: Color
) {
    Image(
        painter = painterResource(id = motif.drawableRes),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        colorFilter = ColorFilter.tint(tint.copy(alpha = alpha)),
        modifier = Modifier.fillMaxSize()
    )
}
