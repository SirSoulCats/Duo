package app.duo.home.core.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ContrastLevel
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.duo.home.core.theme.SchemeGenerator.withAmoledSurfaces

/** Параметры «мира» оформления, доступные любому composable через [DuoTheme.style]. */
@Immutable
data class DuoStyle(
    val nothingMode: Boolean,
    val isDark: Boolean,
    val amoled: Boolean,
    val backgroundsEnabled: Boolean,
    /** Итоговая альфа фоновых иллюстраций 0f..0.2f (в тёмной теме автоматически мягче). */
    val backgroundAlpha: Float,
    val seedColor: Color,
    /** Активная зверо-тема (null — обычные фоновые узоры разделов). */
    val animalTheme: AnimalTheme? = null,
) {
    /**
     * Акцент интерфейса. В Nothing OS мир почти ахроматический: выделения, прогресс, выбранные вкладки —
     * белым/чёрным (onSurface), а не красным. В уютных темах — primary палитры.
     */
    val accent: Color @Composable get() = if (nothingMode) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary

    /**
     * «Сигнальный» цвет — единственное место, где у Nothing появляется красный: точка статуса, просрочка,
     * срочный «тык». Использовать точечно (одно пятно на экран), не для заливок и не для декора.
     */
    val signal: Color @Composable get() = if (nothingMode) NothingRed else MaterialTheme.colorScheme.primary

    /** Радиус карточек: строгая геометрия Nothing против уютных скруглений. */
    val cardCorner get() = if (nothingMode) 14.dp else 20.dp
    val smallCorner get() = if (nothingMode) 8.dp else 12.dp

    companion object {
        /** Фирменный красный Nothing (brand red #D71921). */
        val NothingRed = Color(0xFFD71921)
    }
}

val LocalDuoStyle = staticCompositionLocalOf {
    DuoStyle(
        nothingMode = false,
        isDark = false,
        amoled = false,
        backgroundsEnabled = true,
        backgroundAlpha = 0.08f,
        seedColor = CozyPalette.WARM_LATTE.seed,
    )
}

object DuoTheme {
    val style: DuoStyle
        @Composable @ReadOnlyComposable get() = LocalDuoStyle.current
}

@Composable
fun resolveIsDark(settings: AppearanceSettings): Boolean = when (settings.themeMode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun DuoTheme(
    settings: AppearanceSettings,
    content: @Composable () -> Unit,
) {
    val isDark = resolveIsDark(settings)
    val context = LocalContext.current

    val colorScheme: ColorScheme = when {
        settings.nothingMode -> SchemeGenerator.nothing(isDark)
        settings.animalTheme != null -> SchemeGenerator.fromSeed(
            seed = settings.animalTheme.seed,
            dark = isDark,
            amoled = settings.amoledBlack,
        )
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val contrast = settings.contrastLevel.toContrastLevel()
            val dyn = if (isDark) dynamicDarkColorScheme(context, contrastLevel = contrast) else dynamicLightColorScheme(context, contrastLevel = contrast)
            if (isDark && settings.amoledBlack) dyn.withAmoledSurfaces() else dyn
        }
        else -> SchemeGenerator.fromSeed(
            seed = settings.seedColor,
            dark = isDark,
            amoled = settings.amoledBlack,
            mono = settings.palette == CozyPalette.NOTHING_RED_MONO,
        )
    }

    val baseAlpha = settings.backgroundOpacityPercent / 100f
    val style = DuoStyle(
        nothingMode = settings.nothingMode,
        isDark = isDark,
        amoled = isDark && settings.amoledBlack && !settings.nothingMode,
        backgroundsEnabled = settings.backgroundsEnabled,
        backgroundAlpha = if (settings.backgroundsEnabled) (if (isDark) baseAlpha * 0.75f else baseAlpha) else 0f,
        seedColor = settings.seedColor,
        animalTheme = settings.activeAnimalTheme,
    )

    CompositionLocalProvider(LocalDuoStyle provides style) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = if (settings.nothingMode) NothingTypography else CozyTypography,
            shapes = if (settings.nothingMode) NothingShapes else CozyShapes,
            content = content,
        )
    }
}

// ---- Типографика -------------------------------------------------------------

/** Уютный режим: sizes/weights Material 3, текст — Geist (основной шрифт Duo, Nothing OS 5). */
val CozyTypography = Typography(
    displayLarge = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.SemiBold, fontSize = 48.sp, lineHeight = 56.sp),
    headlineLarge = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 38.sp),
    headlineMedium = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    titleSmall = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.3.sp),
    bodyMedium = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.25.sp),
    bodySmall = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
    labelLarge = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
)

/**
 * Nothing (1 в 1 с Nothing OS 5): заголовки экранов и текст — **Geist** (в OS 5 он
 * системный), точки **Handjet** — только крупные акценты ≥30sp (секции, поздравления,
 * бренд-моменты), подписи/капс — JetBrains Mono.
 */
val NothingTypography = Typography(
    displayLarge = TextStyle(fontFamily = DuoFonts.NothingDot, fontWeight = FontWeight.Bold, fontSize = 52.sp, lineHeight = 56.sp),
    displayMedium = TextStyle(fontFamily = DuoFonts.NothingDot, fontWeight = FontWeight.Bold, fontSize = 42.sp, lineHeight = 46.sp),
    headlineLarge = TextStyle(fontFamily = DuoFonts.NothingDot, fontWeight = FontWeight.SemiBold, fontSize = 36.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = DuoFonts.NothingDot, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 30.sp),
    titleMedium = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    titleSmall = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = DuoFonts.NothingMono, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 20.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontFamily = DuoFonts.NothingMono, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontFamily = DuoFonts.NothingMono, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 0.5.sp),
)

// ---- Формы --------------------------------------------------------------------

val CozyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val NothingShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp),
)
