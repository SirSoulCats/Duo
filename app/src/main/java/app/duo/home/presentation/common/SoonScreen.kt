package app.duo.home.presentation.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.duo.home.core.design.BackgroundMotif
import app.duo.home.core.design.DuoCard
import app.duo.home.core.design.DuoPrimaryButton
import app.duo.home.core.design.DuoScreenContainer
import app.duo.home.core.design.DuoTitle

/**
 * Честная заглушка для разделов, которые появятся в следующих фазах:
 * человек видит, что именно и в какой фазе появится.
 */
@Composable
fun SoonScreen(
    title: String,
    phase: String,
    description: String,
    motif: BackgroundMotif,
    bottomBar: @Composable () -> Unit = {},
    onBack: () -> Unit
) {
    DuoScreenContainer(
        motif = motif,
        bottomBar = bottomBar,
        topBar = {}
    ) { padding: PaddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 22.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            DuoTitle(text = title)
            Spacer(Modifier.height(20.dp))
            DuoCard {
                Text(
                    text = "Этот уголок ещё обустраивается",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Фаза $phase по плану разработки",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(18.dp))
                DuoPrimaryButton(text = "Вернуться на главную", onClick = onBack)
            }
        }
    }
}
