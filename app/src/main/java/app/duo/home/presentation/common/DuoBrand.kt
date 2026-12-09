package app.duo.home.presentation.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.duo.home.R
import app.duo.home.core.design.NothingDot
import app.duo.home.core.theme.DuoTheme

/** Фирменный знак Duo: два переплетённых кольца — «мы вместе». */
@Composable
fun DuoBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    firstColor: Color = MaterialTheme.colorScheme.primary,
    secondColor: Color = MaterialTheme.colorScheme.tertiary
) {
    val isNothingStyle = DuoTheme.isNothing

    Canvas(modifier = modifier.size(size)) {
        val stroke = this.size.minDimension * 0.095f
        val radius = this.size.minDimension * 0.255f
        val left = Offset(this.size.width * 0.385f, this.size.height * 0.575f)
        val right = Offset(this.size.width * 0.615f, this.size.height * 0.455f)

        drawCircle(color = firstColor, radius = radius, center = left, style = Stroke(width = stroke))
        drawCircle(color = secondColor, radius = radius, center = right, style = Stroke(width = stroke))
        if (isNothingStyle) {
            drawCircle(color = Color(0xFFFF0000), radius = stroke * 0.42f, center = right)
        }
    }
}

/** Стартовый экран, пока DataStore и Firestore отдают первые данные. */
@Composable
fun DuoBootSplash(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            DuoBrandMark(size = 104.dp)
            Spacer(Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (DuoTheme.isNothing) {
                Spacer(Modifier.height(10.dp))
                NothingDot(size = 10.dp)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.state_loading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
