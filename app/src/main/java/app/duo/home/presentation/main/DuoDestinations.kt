package app.duo.home.presentation.main

import androidx.compose.ui.graphics.vector.ImageVector

object DuoDestinations {
    const val TODAY = "today"
    const val SETTINGS = "settings"
    const val APPEARANCE = "settings/appearance"
    const val ICONS = "settings/icons"
    const val DEVICES = "settings/devices"
    const val PERMISSIONS = "settings/permissions"
}

data class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)
