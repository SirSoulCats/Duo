package app.duo.home.core.theme

import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.duo.home.R

/**
 * Мир «Nothing OS»: AMOLED-чёрный, красный акцент #FF0000,
 * точечная dot-matrix типографика (Handjet) в заголовках.
 */

val DotMatrixFont: FontFamily = FontFamily(
    Font(R.font.handjet, FontWeight.Medium),
    Font(R.font.handjet, FontWeight.Bold),
)

val NothingColorScheme = darkColorScheme(
    primary = Color(0xFFFF2B2B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3A0808),
    onPrimaryContainer = Color(0xFFFF8A80),
    secondary = Color(0xFFB8B8B8),
    onSecondary = Color(0xFF0A0A0A),
    secondaryContainer = Color(0xFF232323),
    onSecondaryContainer = Color(0xFFD6D6D6),
    tertiary = Color(0xFFDDDDDD),
    onTertiary = Color(0xFF101010),
    tertiaryContainer = Color(0xFF2A2A2A),
    onTertiaryContainer = Color(0xFFE8E8E8),
    error = Color(0xFFFF5252),
    onError = Color.White,
    errorContainer = Color(0xFF4A0F0F),
    onErrorContainer = Color(0xFFFFB4AB),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF0D0D0D),
    onSurfaceVariant = Color(0xFFB4B4B4),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF060606),
    surfaceContainer = Color(0xFF0B0B0B),
    surfaceContainerHigh = Color(0xFF121212),
    surfaceContainerHighest = Color(0xFF1A1A1A),
    outline = Color(0xFF3C3C3C),
    outlineVariant = Color(0xFF232323),
    inverseSurface = Color(0xFFEDEDED),
    inverseOnSurface = Color(0xFF141414),
    inversePrimary = Color(0xFF9E1414),
    surfaceTint = Color(0xFFFF2B2B),
    scrim = Color.Black,
)

private val baseTypography = Typography()

/** Заголовки — dot-matrix с разрядкой, как на Nothing Phone. */
val NothingTypography: Typography = baseTypography.copy(
    displayLarge = baseTypography.displayLarge.copy(fontFamily = DotMatrixFont, letterSpacing = 2.sp),
    displayMedium = baseTypography.displayMedium.copy(fontFamily = DotMatrixFont, letterSpacing = 2.sp),
    displaySmall = baseTypography.displaySmall.copy(fontFamily = DotMatrixFont, letterSpacing = 1.5.sp),
    headlineLarge = baseTypography.headlineLarge.copy(fontFamily = DotMatrixFont, letterSpacing = 1.5.sp),
    headlineMedium = baseTypography.headlineMedium.copy(fontFamily = DotMatrixFont, letterSpacing = 1.sp),
    headlineSmall = baseTypography.headlineSmall.copy(fontFamily = DotMatrixFont, letterSpacing = 1.sp),
    titleLarge = baseTypography.titleLarge.copy(fontFamily = DotMatrixFont, letterSpacing = 1.sp),
    titleMedium = baseTypography.titleMedium.copy(fontFamily = DotMatrixFont, letterSpacing = 0.8.sp),
    titleSmall = baseTypography.titleSmall.copy(fontFamily = DotMatrixFont, letterSpacing = 0.6.sp),
)

/** Лёгкая разрядка для уютного стиля — текст «дышит». */
val CozyTypography: Typography = baseTypography.copy(
    titleLarge = baseTypography.titleLarge.copy(letterSpacing = 0.2.sp),
    titleMedium = baseTypography.titleMedium.copy(letterSpacing = 0.15.sp),
    bodyLarge = baseTypography.bodyLarge.copy(
        letterSpacing = 0.1.sp,
    ),
)
