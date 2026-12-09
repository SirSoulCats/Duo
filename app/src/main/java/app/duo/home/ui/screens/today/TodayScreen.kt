package app.duo.home.ui.screens.today

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.data.settings.AppearanceSettings
import app.duo.home.ui.AppViewModel
import app.duo.home.ui.components.DuoCard
import app.duo.home.ui.components.DuoDot
import app.duo.home.ui.components.DuoPill
import app.duo.home.ui.components.DuoScreenContainer
import app.duo.home.ui.components.DuoPattern
import app.duo.home.ui.theme.DuoWorld
import app.duo.home.util.FirebaseStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * «Сегодня» — сердце Duo.
 *
 * В Фазе 0 экран показывает то, что реально уже работает: приветствие по времени суток,
 * текущий «мир» оформления, состояние облака и честный список того, что появится дальше.
 * В Фазе 1 сюда встанут карточки статуса, задач, ужина, посылок и финансов.
 */
@Composable
fun TodayScreen(
    appViewModel: AppViewModel,
    onOpenSettings: () -> Unit,
) {
    val appearance by appViewModel.appearance.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val extended = app.duo.home.ui.theme.DuoTheme.extended

    val greeting = when (java.time.LocalTime.now().hour) {
        in 5..11 -> "Доброе утро"
        in 12..17 -> "Добрый день"
        in 18..22 -> "Добрый вечер"
        else -> "Тихой ночи"
    }
    val dateText = remember {
        LocalDate.now().format(
            DateTimeFormatter.ofPattern("d MMMM, EEEE", Locale("ru"))
        )
    }

    DuoScreenContainer(
        pattern = DuoPattern.HOME,
        opacity = if (extended.world == DuoWorld.NOTHING) 0.04f
        else appearance.effectivePatternAlpha(extended.isAmoled),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(top = 28.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // --- Приветствие ------------------------------------------------
            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = dateText.replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // --- Плашка «облако» --------------------------------------------
            val cloudReady = FirebaseStatus.isConfigured(context)
            DuoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (cloudReady) "Облако на связи" else "Пока живём офлайн",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            if (cloudReady) {
                                "Статусы и списки долетят до второго телефона за секунду."
                            } else {
                                "Темы, настройки и иконки уже работают. Добавьте google-services.json — включится синхронизация."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // --- Текущий мир ------------------------------------------------
            DuoCard(onClick = onOpenSettings) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (extended.world == DuoWorld.NOTHING) "✦" else "🏡",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (extended.world == DuoWorld.NOTHING) "Мир Nothing"
                            else "Уютный мир Duo",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            if (extended.world == DuoWorld.NOTHING) {
                                "Чёрный AMOLED, точки, красные акценты, Handjet."
                            } else {
                                "${appearance.palette?.title ?: "Свой цвет"} · ${appearance.themeMode.title}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        Icons.Rounded.Palette,
                        contentDescription = "Оформление",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // --- Что появится дальше ---------------------------------------
            DuoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = extended.heart,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Что уже готово к работе", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    DuoDot()
                }
                Spacer(Modifier.height(10.dp))
                FeatureLine("Две темы и переключатель «её дизайн»", true)
                FeatureLine("Четыре иконки и автоматическая смена", true)
                FeatureLine("Уютные фоны с ползунком прозрачности", true)
                FeatureLine("Мульти-девайс: основной телефон со мной", true)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Дальше: задачи, покупки, рецепты, финансы, статусы, виджет, плитки и Essential Key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // --- Подпись Duo ------------------------------------------------
            Column(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Сделано для двоих",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(2.dp))
                DuoPill("Duo · v0.1.0")
            }
        }
    }
}

@Composable
private fun FeatureLine(text: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Text(
            text = if (done) "✓" else "•",
            color = if (done) app.duo.home.ui.theme.DuoTheme.extended.heart else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
