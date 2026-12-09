package com.sirsoulcats.duo.presentation.app

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sirsoulcats.duo.presentation.navigation.DuoBottomBar
import com.sirsoulcats.duo.presentation.navigation.DuoNavHost
import com.sirsoulcats.duo.presentation.navigation.DuoRoute
import com.sirsoulcats.duo.presentation.theme.DuoBlack

@Composable
fun DuoApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute != null && currentRoute in DuoRoute.bottomDestinations

    Scaffold(
        containerColor = DuoBlack,
        bottomBar = {
            if (showBottomBar) {
                DuoBottomBar(currentRoute = currentRoute) { route ->
                    navController.navigate(route) {
                        popUpTo(DuoRoute.TODAY) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        },
    ) { padding ->
        DuoNavHost(
            navController = navController,
            modifier = Modifier.padding(padding),
        )
    }
}
