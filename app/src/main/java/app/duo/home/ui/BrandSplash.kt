package app.duo.home.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.duo.home.core.theme.DuoIcon
import app.duo.home.core.theme.DuoTheme
import app.duo.home.ui.settings.AppIconPreview
import kotlinx.coroutines.delay

/**
 * Брендовая заставка после системного сплэша: иконка приложения и название «Duo» в типографике текущей темы
 * (Cozy — мягкая, Nothing — точечная). Показывается ~0,7 с при холодном старте и растворяется;
 * при повороте экрана не повторяется.
 */
@Composable
fun BrandSplash(icon: DuoIcon, modifier: Modifier = Modifier) {
    var visible by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (visible) {
            // 23.12: 1000 → 700 мс — после чистки системного сплэша заставка не должна задерживать приложение.
            delay(700)
            visible = false
        }
    }
    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(tween(450)) + scaleOut(targetScale = 1.04f, animationSpec = tween(450)),
        modifier = modifier.zIndex(10f),
    ) {
        val nothing = DuoTheme.style.nothingMode
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                AppIconPreview(icon = icon, size = 104.dp, selected = false)
                Spacer(Modifier.height(20.dp))
                Text(
                    text = if (nothing) "DUO" else "Duo",
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    letterSpacing = if (nothing) 6.sp else 0.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (nothing) "ДОМ ДЛЯ ДВОИХ" else "дом для двоих",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
