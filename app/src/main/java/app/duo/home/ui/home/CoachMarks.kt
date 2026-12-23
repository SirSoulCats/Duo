package app.duo.home.ui.home

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.preferences.LocalStatePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** P2-7: три шага точечного тура после сопряжения. */
private data class CoachStep(
    val title: String,
    val text: String,
    val dot: Alignment,
    val dotPadding: PaddingValues,
)

private val coachSteps = listOf(
    CoachStep(
        title = "Сегодня — ваш день",
        text = "События, задачи и статусы пары на одном экране. Быстрые кнопки — под шапкой.",
        dot = Alignment.TopCenter,
        dotPadding = PaddingValues(top = 180.dp),
    ),
    CoachStep(
        title = "Дом — вместе",
        text = "Совместные списки, запасы, рецепты и посылки. Всё, что дом делает вдвоём.",
        dot = Alignment.BottomStart,
        dotPadding = PaddingValues(start = 174.dp, bottom = 76.dp),
    ),
    CoachStep(
        title = "Ещё — настройки",
        text = "Тема и Nothing-режим, категории и теги, разрешения, бэкап и профиль.",
        dot = Alignment.BottomEnd,
        dotPadding = PaddingValues(end = 24.dp, bottom = 76.dp),
    ),
)

@HiltViewModel
class CoachMarksViewModel @Inject constructor(
    private val localState: LocalStatePreferences,
) : ViewModel() {
    val pending: StateFlow<Boolean> = localState.coachMarksPending
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun dismiss() {
        viewModelScope.launch { localState.setCoachMarksPending(false) }
    }
}

/**
 * Точечный тур (coach marks) после сопряжения: затемнение, пульсирующая точка-якорь
 * и карточка с подсказкой. Показывается поверх контента «Дома», закрывается кнопкой.
 */
@Composable
fun CoachMarksHost(viewModel: CoachMarksViewModel = hiltViewModel()) {
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    if (!pending) return

    var step by rememberSaveable { mutableIntStateOf(0) }
    val current = coachSteps[step.coerceIn(0, coachSteps.lastIndex)]

    // Мягкая пульсация точки — единственная анимация тура (P3-14: при Reduce motion — статичная).
    val reducedMotion = app.duo.home.core.effects.rememberReducedMotion()
    val pulse = rememberInfiniteTransition(label = "coachPulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "coachDot",
    )
    val dotScale = if (reducedMotion) 1f else pulseScale

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.Black.copy(alpha = 0.55f))
        }

        Box(
            Modifier
                .align(current.dot)
                .padding(current.dotPadding)
                .size(28.dp)
                .scale(dotScale)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        ) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(DuoTheme.style.accent),
            )
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp, vertical = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DuoCard(modifier = Modifier.fillMaxWidth()) {
                Text(current.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    current.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    coachSteps.indices.forEach { i ->
                        Box(
                            Modifier
                                .padding(horizontal = 4.dp)
                                .size(if (i == step) 9.dp else 7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (i == step) DuoTheme.style.accent
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                DuoPrimaryButton(
                    text = if (step == coachSteps.lastIndex) "Понятно" else "Дальше",
                    onClick = {
                        if (step == coachSteps.lastIndex) viewModel.dismiss() else step++
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

