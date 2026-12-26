package app.duo.home.core.designsystem

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import app.duo.home.core.theme.DuoTheme

/**
 * Скелетон — пульсирующий плейсхолдер в форме будущего контента.
 * P1-1 дизайн-предложения 22.12.2026: первый рендер вместо пустоты/спиннера
 * (−25 % воспринимаемого ожидания; источник: thirdrocktechkno 27.05.2026).
 */
@Composable
fun DuoSkeleton(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(10.dp),
) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    // D6: при Reduce motion пульс статичен — альфа не меняется.
    val reducedMotion = app.duo.home.core.effects.rememberReducedMotion()
    val alpha by transition.animateFloat(
        initialValue = if (reducedMotion) 0.85f else 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    if (DuoTheme.style.nothingMode) {
        // P3-17: Nothing-скелетон — точечная пульсация (dot-matrix) вместо сплошной заливки.
        val dotColor = MaterialTheme.colorScheme.surfaceVariant
        Box(
            modifier
                .clip(shape)
                .alpha(alpha)
                .drawBehind {
                    val step = 7.dp.toPx()
                    val r = 1.6.dp.toPx()
                    var y = r
                    while (y < size.height) {
                        var x = r
                        while (x < size.width) {
                            drawCircle(color = dotColor, radius = r, center = Offset(x, y))
                            x += step
                        }
                        y += step
                    }
                },
        )
    } else {
        Box(
            modifier
                .background(MaterialTheme.colorScheme.surfaceVariant, shape)
                .alpha(alpha),
        )
    }
}

/** Строка-скелетон: кружок «чекбокса» + две полоски текста. */
@Composable
fun SkeletonListRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DuoSkeleton(Modifier.height(22.dp).width(22.dp), shape = RoundedCornerShape(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DuoSkeleton(Modifier.fillMaxWidth(0.7f).height(14.dp))
            DuoSkeleton(Modifier.fillMaxWidth(0.4f).height(12.dp))
        }
    }
}

/** Скелетон главного экрана «Сегодня»: шапка + карточки. */
@Composable
fun DashboardSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        DuoSkeleton(Modifier.height(30.dp).width(190.dp))
        repeat(3) {
            DuoSkeleton(Modifier.fillMaxWidth().height(104.dp))
        }
        SkeletonListRow(Modifier.fillMaxWidth())
        SkeletonListRow(Modifier.fillMaxWidth())
    }
}

/** Скелетон «Дома»: bento-плитки + строки списка. */
@Composable
fun HouseSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        DuoSkeleton(Modifier.height(28.dp).width(160.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DuoSkeleton(Modifier.weight(1f).height(88.dp))
            DuoSkeleton(Modifier.weight(1f).height(88.dp))
        }
        repeat(3) {
            DuoSkeleton(Modifier.fillMaxWidth().height(72.dp))
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Сколько строк показывает скелетон списка по умолчанию (шапка отдельно — в композициях экранов). */
private const val SKELETON_ROWS = 5

/** Столбик строк-скелетонов (списки задач, финансов, документов): ведущий блок + две полоски текста. */
@Composable
fun DuoSkeletonRows(count: Int = SKELETON_ROWS, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(count) {
            SkeletonListRow(Modifier.fillMaxWidth())
        }
    }
}
