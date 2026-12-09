package app.duo.home.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.duo.home.R
import app.duo.home.data.settings.AppearanceSettings
import app.duo.home.domain.model.DuoThemeMode

/** Семейство шрифтов Duo. Оба набора содержат полную кириллицу. */
object DuoFonts {
    val Rounded = FontFamily(
        Font(R.font.rounded_mp_regular, FontWeight.Normal),
        Font(R.font.rounded_mp_bold, FontWeight.Bold),
    )

    /** Dot-matrix для заголовков Nothing OS. Handjet — вариативный пиксельный шрифт. */
    val DotMatrix = FontFamily(
        Font(R.font.handjet, FontWeight.Normal),
        Font(R.font.handjet, FontWeight.Bold),
    )
}

/** Дополнительные токены, которых нет в MaterialTheme. */
@Immutable
data class DuoExtendedColors(
    val world: DuoWorld,
    val palette: DuoPalette,
    /** Цвет фонового узора. */
    val backgroundPattern: Color,
    /** Подложка карточек: в Nothing — #0F0F0F, в Cozy — surfaceContainer. */
    val cardSurface: Color,
    /** Цвет «живой» точки-индикатора: красный в Nothing, primary в Cozy. */
    val indicator: Color,
    /** Тёплый акцент сердечек. */
    val heart: Color,
    val isAmoled: Boolean,
)

val LocalDuoColors: ProvidableCompositionLocal<DuoExtendedColors> =
    staticCompositionLocalOf {
        DuoExtendedColors(
            world = DuoWorld.COZY,
            palette = DuoPalette.WARM_LATTE,
            backgroundPattern = Color(0xFF9A6B4A),
            cardSurface = Color(0xFFFDF7F0),
            indicator = Color(0xFF8A5A3B),
            heart = Color(0xFFE2734F),
            isAmoled = false,
        )
    }

object DuoTheme {
    val extended: DuoExtendedColors
        @Composable @ReadOnlyComposable get() = LocalDuoColors.current
}

/**
 * Формы и типографика «двух миров».
 * Cozy: мягкие радиусы 16–24dp. Nothing: прямые углы 2–8dp и точечные заголовки.
 */
private fun duoShapes(world: DuoWorld) = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(if (world == DuoWorld.NOTHING) 2.dp else 10.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(if (world == DuoWorld.NOTHING) 4.dp else 14.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(if (world == DuoWorld.NOTHING) 6.dp else 18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(if (world == DuoWorld.NOTHING) 8.dp else 22.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(if (world == DuoWorld.NOTHING) 10.dp else 28.dp),
)

private fun duoTypography(world: DuoWorld): Typography {
    val base = Typography()
    if (world != DuoWorld.NOTHING) {
        // Cozy: тёплый скруглённый шрифт во всех крупных стилях.
        fun TextStyle.cozy(weight: FontWeight? = null, spacing: Float = 0f) =
            copy(fontFamily = DuoFonts.Rounded, fontWeight = weight ?: fontWeight, letterSpacing = spacing.sp)
        return Typography(
            displayLarge = base.displayLarge.copy(fontFamily = DuoFonts.Rounded, fontWeight = FontWeight.Bold),
            displayMedium = base.displayMedium.copy(fontFamily = DuoFonts.Rounded, fontWeight = FontWeight.Bold),
            displaySmall = base.displaySmall.copy(fontFamily = DuoFonts.Rounded, fontWeight = FontWeight.Bold),
            headlineLarge = base.headlineLarge.copy(fontFamily = DuoFonts.Rounded, fontWeight = FontWeight.Bold),
            headlineMedium = base.headlineMedium.copy(fontFamily = DuoFonts.Rounded, fontWeight = FontWeight.Bold),
            headlineSmall = base.headlineSmall.copy(fontFamily = DuoFonts.Rounded, fontWeight = FontWeight.Bold),
            titleLarge = base.titleLarge.cozy(FontWeight.Bold),
            titleMedium = base.titleMedium.cozy(FontWeight.Bold),
            titleSmall = base.titleSmall.cozy(FontWeight.Bold),
            bodyLarge = base.bodyLarge.cozy(),
            bodyMedium = base.bodyMedium.cozy(),
            bodySmall = base.bodySmall.cozy(),
            labelLarge = base.labelLarge.cozy(FontWeight.Bold, 0.2f),
            labelMedium = base.labelMedium.cozy(FontWeight.Bold, 0.3f),
            labelSmall = base.labelSmall.cozy(FontWeight.Bold, 0.4f),
        )
    }
    // Nothing: dot-matrix в заголовках и лейблах, строгий трекинг.
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = DuoFonts.DotMatrix, fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
        displayMedium = base.displayMedium.copy(fontFamily = DuoFonts.DotMatrix, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp),
        displaySmall = base.displaySmall.copy(fontFamily = DuoFonts.DotMatrix, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
        headlineLarge = base.headlineLarge.copy(fontFamily = DuoFonts.DotMatrix, fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
        headlineMedium = base.headlineMedium.copy(fontFamily = DuoFonts.DotMatrix, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
        headlineSmall = base.headlineSmall.copy(fontFamily = DuoFonts.DotMatrix, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
        titleLarge = base.titleLarge.copy(fontFamily = DuoFonts.DotMatrix, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
        titleMedium = base.titleMedium.copy(fontFamily = DuoFonts.DotMatrix, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
        titleSmall = base.titleSmall.copy(fontFamily = DuoFonts.DotMatrix, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
        bodyLarge = base.bodyLarge.copy(letterSpacing = 0.2.sp),
        bodyMedium = base.bodyMedium.copy(letterSpacing = 0.2.sp),
        bodySmall = base.bodySmall.copy(letterSpacing = 0.2.sp),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
        labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
        labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp),
    )
}

/**
 * Корневая тема Duo: решает, в каком «мире» мы находимся, и собирает
 * Material 3 [androidx.compose.material3.MaterialTheme] + локальные токены.
 */
@Composable
fun DuoTheme(
    appearance: AppearanceSettings,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val world = if (appearance.nothingMode) DuoWorld.NOTHING else DuoWorld.COZY
    val isDark = when (appearance.themeMode) {
        DuoThemeMode.LIGHT -> false
        DuoThemeMode.DARK -> true
        DuoThemeMode.SYSTEM -> systemDark
        DuoThemeMode.AMOLED -> true
    }
    val amoled = appearance.themeMode == DuoThemeMode.AMOLED || world == DuoWorld.NOTHING

    // Приоритет источников цвета: Nothing → свой цвет → Material You → пресет → латте.
    val customSeed = appearance.customSeed
    val scheme = when {
        world == DuoWorld.NOTHING -> nowtilessScheme()
        customSeed != null -> ThemePaletteFactory.fromSeed(customSeed, isDark, amoled)
        appearance.useDynamicColor -> dynamicScheme(isDark, amoled)
        appearance.palette != null ->
            ThemePaletteFactory.fromPalette(appearance.palette, isDark, amoled)
        else -> ThemePaletteFactory.fromSeed(DuoPalette.WARM_LATTE.seed, isDark, amoled)
    }

    val patternTint = when (world) {
        DuoWorld.NOTHING -> NothingColors.dotGrid
        DuoWorld.COZY -> {
            val p = appearance.palette ?: DuoPalette.WARM_LATTE
            if (isDark) p.backgroundTintDark else p.backgroundTintLight
        }
    }

    val extended = DuoExtendedColors(
        world = world,
        palette = appearance.palette ?: DuoPalette.NOTHING_MONO.takeIf { world == DuoWorld.NOTHING } ?: DuoPalette.WARM_LATTE,
        backgroundPattern = patternTint,
        cardSurface = when (world) {
            DuoWorld.NOTHING -> NothingColors.card
            DuoWorld.COZY -> scheme.surfaceContainerLow
        },
        indicator = when (world) {
            DuoWorld.NOTHING -> NothingColors.red
            DuoWorld.COZY -> scheme.primary
        },
        heart = when (world) {
            DuoWorld.NOTHING -> NothingColors.white
            DuoWorld.COZY -> Color(0xFFE2734F)
        },
        isAmoled = amoled,
    )

    CompositionLocalProvider(LocalDuoColors provides extended) {
        MaterialTheme(
            colorScheme = scheme,
            typography = duoTypography(world),
            shapes = duoShapes(world),
            content = content,
        )
    }
}

/** Чистый AMOLED-мир Nothing: чёрный, белый, красный. Никаких «уютных» градиентов. */
private fun nowtilessScheme() = darkColorScheme(
    primary = NothingColors.white,
    onPrimary = NothingColors.black,
    primaryContainer = Color(0xFF1A1A1A),
    onPrimaryContainer = NothingColors.white,
    inversePrimary = NothingColors.black,
    secondary = NothingColors.red,
    onSecondary = NothingColors.white,
    secondaryContainer = Color(0xFF1F0000),
    onSecondaryContainer = Color(0xFFFFB4B4),
    tertiary = NothingColors.onSurfaceVariant,
    onTertiary = NothingColors.black,
    tertiaryContainer = Color(0xFF161616),
    onTertiaryContainer = NothingColors.onSurface,
    background = NothingColors.black,
    onBackground = NothingColors.onSurface,
    surface = NothingColors.black,
    onSurface = NothingColors.onSurface,
    surfaceVariant = Color(0xFF141414),
    onSurfaceVariant = NothingColors.onSurfaceVariant,
    surfaceTint = NothingColors.white,
    surfaceBright = Color(0xFF141414),
    surfaceDim = NothingColors.black,
    surfaceContainerLowest = NothingColors.black,
    surfaceContainerLow = Color(0xFF080808),
    surfaceContainer = NothingColors.card,
    surfaceContainerHigh = Color(0xFF141414),
    surfaceContainerHighest = Color(0xFF1C1C1C),
    inverseSurface = Color(0xFFEDEDED),
    inverseOnSurface = NothingColors.black,
    error = Color(0xFFFF5252),
    onError = NothingColors.black,
    errorContainer = Color(0xFF3A0000),
    onErrorContainer = Color(0xFFFFB4B4),
    outline = NothingColors.outlineStrong,
    outlineVariant = NothingColors.outline,
    scrim = NothingColors.black,
)

/** Material You: системный Dynamic Color (Android 12+), иначе — тёплый латте. */
@Composable
private fun dynamicScheme(isDark: Boolean, amoled: Boolean): androidx.compose.material3.ColorScheme {
    val context = androidx.compose.ui.platform.LocalContext.current
    val supports = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    if (!supports) {
        return ThemePaletteFactory.fromPalette(DuoPalette.WARM_LATTE, isDark, amoled)
    }
    val scheme = if (isDark) {
        androidx.compose.material3.dynamicDarkColorScheme(context)
    } else {
        androidx.compose.material3.dynamicLightColorScheme(context)
    }
    return if (amoled) {
        scheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF101010),
            surfaceContainerHigh = Color(0xFF161616),
            surfaceContainerHighest = Color(0xFF1D1D1D),
        )
    } else {
        scheme
    }
}

/** Совместимость со старым кодом: тема без настроек (превью/тесты). */
@Composable
fun DuoThemePreview(content: @Composable () -> Unit) {
    DuoTheme(appearance = AppearanceSettings.Default) { content() }
}

/** Светлая схема по умолчанию — для скриншотов Compose Preview. */
val DuoLightPreviewScheme = lightColorScheme()
