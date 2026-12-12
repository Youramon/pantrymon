package com.youramon.pantryramon.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.youramon.pantryramon.AppContainer
import com.youramon.pantryramon.R
import com.youramon.pantryramon.ui.chef.ChefScreen
import com.youramon.pantryramon.ui.pantry.PantryScreen
import com.youramon.pantryramon.ui.planner.PlannerScreen
import com.youramon.pantryramon.ui.settings.AiSettingsScreen
import com.youramon.pantryramon.ui.settings.CookingPreferencesScreen
import com.youramon.pantryramon.ui.settings.NutritionProfileScreen
import com.youramon.pantryramon.ui.settings.SettingsScreen
import com.youramon.pantryramon.ui.shopping.ShoppingScreen

object Routes {
    const val PANTRY = "pantry"
    const val SHOPPING = "shopping"
    const val PLANNER = "planner"
    const val CHEF = "chef"
    const val SETTINGS = "settings"
    const val SETTINGS_NUTRITION = "settings/nutrition"
    const val SETTINGS_COOKING = "settings/cooking"
    const val SETTINGS_AI = "settings/ai"
}

private enum class TopTab(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector
) {
    PANTRY(Routes.PANTRY, R.string.nav_pantry, Icons.Filled.Kitchen),
    SHOPPING(Routes.SHOPPING, R.string.nav_shopping, Icons.Filled.ShoppingCart),
    PLANNER(Routes.PLANNER, R.string.nav_planner, Icons.Filled.CalendarMonth),
    CHEF(Routes.CHEF, R.string.nav_chef, Icons.Filled.AutoAwesome),
    SETTINGS(Routes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings)
}

@Composable
fun PantryRamonAppShell(container: AppContainer) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    var pendingChefPrompt by remember { mutableStateOf<String?>(null) }

    val selectedTabRoute = when {
        currentRoute == null -> Routes.PANTRY
        currentRoute.startsWith(Routes.SETTINGS) -> Routes.SETTINGS
        else -> currentRoute
    }

    val navigateToChefWithPrompt: (String) -> Unit = { prompt ->
        pendingChefPrompt = prompt
        navController.navigate(Routes.CHEF) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (currentRoute in TopTab.entries.map { it.route }) {
                NavigationBar {
                    TopTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = selectedTabRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = {
                                Text(
                                    text = stringResource(tab.labelRes),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.PANTRY
            ) {
                composable(Routes.PANTRY) {
                    PantryScreen(
                        container = container,
                        onAskChef = navigateToChefWithPrompt
                    )
                }
                composable(Routes.SHOPPING) {
                    ShoppingScreen(container = container)
                }
                composable(Routes.PLANNER) {
                    PlannerScreen(
                        container = container,
                        onAskChef = navigateToChefWithPrompt
                    )
                }
                composable(Routes.CHEF) {
                    ChefScreen(
                        container = container,
                        initialPrompt = pendingChefPrompt,
                        onConsumeInitialPrompt = { pendingChefPrompt = null }
                    )
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        container = container,
                        onOpenNutritionProfile = { navController.navigate(Routes.SETTINGS_NUTRITION) },
                        onOpenCookingPreferences = { navController.navigate(Routes.SETTINGS_COOKING) },
                        onOpenAiSettings = { navController.navigate(Routes.SETTINGS_AI) }
                    )
                }
                composable(Routes.SETTINGS_NUTRITION) {
                    NutritionProfileScreen(
                        container = container,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.SETTINGS_COOKING) {
                    CookingPreferencesScreen(
                        container = container,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.SETTINGS_AI) {
                    AiSettingsScreen(
                        container = container,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
