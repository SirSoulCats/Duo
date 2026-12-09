package com.sirsoulcats.duo.presentation.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ShoppingCart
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
import com.sirsoulcats.duo.R
import com.sirsoulcats.duo.presentation.theme.DuoBlack
import com.sirsoulcats.duo.presentation.theme.DuoMuted
import com.sirsoulcats.duo.presentation.theme.DuoRed
import com.sirsoulcats.duo.presentation.theme.DuoWhite

private data class BottomItem(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
)

private val items = listOf(
    BottomItem(DuoRoute.TODAY, R.string.bottom_today, Icons.Default.Home),
    BottomItem(DuoRoute.TASKS, R.string.bottom_tasks, Icons.Default.Check),
    BottomItem(DuoRoute.SHOPPING, R.string.bottom_shopping, Icons.Default.ShoppingCart),
    BottomItem(DuoRoute.RECIPES, R.string.bottom_recipes, Icons.Default.List),
    BottomItem(DuoRoute.MORE, R.string.bottom_more, Icons.Default.MoreVert),
)

@Composable
fun DuoBottomBar(currentRoute: String?, onNavigate: (String) -> Unit) {
    NavigationBar(
        containerColor = DuoBlack,
        contentColor = DuoWhite,
        tonalElevation = 0.dp,
    ) {
        items.forEach { item ->
            val selected = currentRoute == item.route
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(item.route) },
                icon = {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = stringResource(item.labelRes),
                    )
                },
                label = {
                    Text(
                        text = stringResource(item.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = DuoRed,
                    selectedTextColor = DuoWhite,
                    indicatorColor = DuoRed.copy(alpha = 0.14f),
                    unselectedIconColor = DuoMuted,
                    unselectedTextColor = DuoMuted,
                ),
            )
        }
    }
}
