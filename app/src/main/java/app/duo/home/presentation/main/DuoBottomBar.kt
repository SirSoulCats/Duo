package app.duo.home.presentation.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.duo.home.core.theme.NothingRed

private val tabs = listOf(
    BottomTab(DuoDestinations.TODAY, "Сегодня", Icons.Rounded.WbSunny),
    BottomTab(DuoDestinations.SETTINGS, "Настройки", Icons.Rounded.Settings)
)

@Composable
fun DuoBottomBar(
    currentRoute: String?,
    nothingMode: Boolean,
    onNavigate: (String) -> Unit
) {
    val accent = if (nothingMode) NothingRed else MaterialTheme.colorScheme.primary
    NavigationBar(
        containerColor = if (nothingMode) Color.Black else MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        tabs.forEach { tab ->
            val selected = currentRoute == tab.route
            val scale by animateFloatAsState(
                targetValue = if (selected) 1.08f else 1f,
                animationSpec = spring(dampingRatio = 0.6f),
                label = "tabScale"
            )
            val tint by animateColorAsState(
                targetValue = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "tabTint"
            )
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(tab.route) },
                icon = {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(24.dp).scale(scale)
                    )
                },
                label = { Text(tab.label) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = accent.copy(alpha = 0.14f)
                )
            )
        }
    }
}
