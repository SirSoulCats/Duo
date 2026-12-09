package app.duo.home.core.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Размеры и радиусы интерфейса: отдельный набор для уюта и для Nothing OS. */
@Immutable
data class DuoDimens(
    val screenPadding: Dp = 20.dp,
    val cardCorner: Dp = 22.dp,
    val cardElevation: Dp = 2.dp,
    val cardBorderWidth: Dp = 0.dp,
    val sectionSpacing: Dp = 22.dp,
    val itemSpacing: Dp = 12.dp,
    val chipCorner: Dp = 14.dp,
    val isNothingStyle: Boolean = false
) {
    fun shapes(): Shapes = Shapes(
        extraSmall = RoundedCornerShape(if (isNothingStyle) 2.dp else 8.dp),
        small = RoundedCornerShape(if (isNothingStyle) 4.dp else 12.dp),
        medium = RoundedCornerShape(cardCorner),
        large = RoundedCornerShape(if (isNothingStyle) 8.dp else 26.dp),
        extraLarge = RoundedCornerShape(if (isNothingStyle) 10.dp else 32.dp)
    )

    companion object {
        val Cozy = DuoDimens()

        /** Строгая геометрия Nothing: почти прямые углы и тонкая обводка вместо тени. */
        val Nothing = DuoDimens(
            screenPadding = 18.dp,
            cardCorner = 6.dp,
            cardElevation = 0.dp,
            cardBorderWidth = 1.dp,
            sectionSpacing = 18.dp,
            itemSpacing = 10.dp,
            chipCorner = 4.dp,
            isNothingStyle = true
        )
    }
}
