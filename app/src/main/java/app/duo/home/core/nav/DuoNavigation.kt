package app.duo.home.core.nav

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.duo.home.R
import app.duo.home.core.design.rememberDuoHaptics
import app.duo.home.core.theme.DuoTheme

/** Пять разделов внизу экрана. */
enum class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    /** Фаза ROADMAP, в которой раздел наполнится смыслом. */
    val phase: String
) {
    TODAY("today", R.string.nav_today, Icons.Rounded.Home, "1"),
    TASKS("tasks", R.string.nav_tasks, Icons.Rounded.TaskAlt, "2"),
    SHOPPING("shopping", R.string.nav_shopping, Icons.Rounded.ShoppingCart, "3"),
    RECIPES("recipes", R.string.nav_recipes, Icons.Rounded.Restaurant, "4"),
    FINANCE("finance", R.string.nav_finance, Icons.Rounded.Payments, "5")
}

object DuoRoutes {
    const val SETTINGS = "settings"
    const val APPEARANCE = "appearance"
    const val DEVICES = "devices"
}

@Composable
fun DuoBottomBar(
    currentRoute: String?,
    onSelect: (TopLevelDestination) -> Unit
) {
    val haptics = rememberDuoHaptics()
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp
    ) {
        TopLevelDestination.entries.forEach { destination ->
            NavigationBarItem(
                selected = currentRoute == destination.route,
                onClick = {
                    haptics.tap()
                    onSelect(destination)
                },
                icon = {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = stringResource(destination.labelRes)
                    )
                },
                label = {
                    val label = stringResource(destination.labelRes)
                    Text(
                        text = if (DuoTheme.isNothing) label.uppercase() else label,
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}
