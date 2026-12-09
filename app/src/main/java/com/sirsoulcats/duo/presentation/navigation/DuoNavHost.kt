package com.sirsoulcats.duo.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.sirsoulcats.duo.presentation.core.DuoSection
import com.sirsoulcats.duo.presentation.login.LoginScreen
import com.sirsoulcats.duo.presentation.more.MoreScreen
import com.sirsoulcats.duo.presentation.section.SectionStubScreen
import com.sirsoulcats.duo.presentation.settings.SettingsScreen
import com.sirsoulcats.duo.presentation.splash.SplashScreen

@Composable
fun DuoNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = DuoRoute.SPLASH,
        modifier = modifier,
    ) {
        composable(DuoRoute.SPLASH) {
            SplashScreen(
                onNavigateHome = {
                    navController.navigate(DuoRoute.TODAY) {
                        popUpTo(DuoRoute.SPLASH) { inclusive = true }
                    }
                },
                onNavigateLogin = {
                    navController.navigate(DuoRoute.LOGIN) {
                        popUpTo(DuoRoute.SPLASH) { inclusive = true }
                    }
                },
            )
        }

        composable(DuoRoute.LOGIN) {
            LoginScreen(
                onSignedIn = {
                    navController.navigate(DuoRoute.TODAY) {
                        popUpTo(DuoRoute.LOGIN) { inclusive = true }
                    }
                },
            )
        }

        composable(DuoRoute.TODAY) {
            SectionStubScreen(section = DuoSection.TODAY)
        }
        composable(DuoRoute.TASKS) {
            SectionStubScreen(section = DuoSection.TASKS)
        }
        composable(DuoRoute.SHOPPING) {
            SectionStubScreen(section = DuoSection.SHOPPING)
        }
        composable(DuoRoute.RECIPES) {
            SectionStubScreen(section = DuoSection.RECIPES)
        }

        composable(DuoRoute.MORE) {
            MoreScreen(
                onOpenSection = { section -> navController.navigate(DuoRoute.section(section.id)) },
                onOpenSettings = { navController.navigate(DuoRoute.SETTINGS) },
            )
        }

        composable(
            route = DuoRoute.SECTION_PATTERN,
            arguments = listOf(
                navArgument(DuoRoute.ARG_SECTION_ID) { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val section = DuoSection.fromId(
                backStackEntry.arguments?.getString(DuoRoute.ARG_SECTION_ID),
            )
            SectionStubScreen(
                section = section,
                onBack = { navController.popBackStack() },
            )
        }

        composable(DuoRoute.SETTINGS) {
            SettingsScreen(
                onSignedOut = {
                    navController.navigate(DuoRoute.LOGIN) {
                        popUpTo(DuoRoute.TODAY) { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }
    }
}
