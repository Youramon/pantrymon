package com.youramon.pantrymon.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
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
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.ui.chef.ChefScreen
import com.youramon.pantrymon.ui.pantry.PantryScreen
import com.youramon.pantrymon.ui.planner.PlannerScreen
import com.youramon.pantrymon.ui.recipes.RecipeDetailScreen
import com.youramon.pantrymon.ui.recipes.RecipesScreen
import com.youramon.pantrymon.ui.settings.AiSettingsScreen
import com.youramon.pantrymon.ui.settings.CookingPreferencesScreen
import com.youramon.pantrymon.ui.settings.KitchenEquipmentScreen
import com.youramon.pantrymon.ui.settings.SyncSettingsScreen
import com.youramon.pantrymon.ui.settings.NutritionProfileScreen
import com.youramon.pantrymon.ui.settings.SettingsScreen
import com.youramon.pantrymon.ui.shopping.ShoppingScreen
import java.util.UUID

object Routes {
    const val PANTRY = "pantry"
    const val SHOPPING = "shopping"
    const val PLANNER = "planner"
    const val CHEF = "chef"
    const val SETTINGS = "settings"
    const val SETTINGS_NUTRITION = "settings/nutrition"
    const val SETTINGS_COOKING = "settings/cooking"
    const val SETTINGS_KITCHEN = "settings/kitchen"
    const val SETTINGS_SYNC = "settings/sync"
    const val SETTINGS_AI = "settings/ai"
    const val RECIPES = "recipes"
    const val RECIPE_ID = "recipeId"
    const val RECIPE_DETAIL = "recipes/{$RECIPE_ID}"
    fun recipe(id: UUID) = "recipes/$id"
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
fun PantrymonAppShell(container: AppContainer) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    var pendingChefPrompt by remember { mutableStateOf<String?>(null) }
    var pendingChefContext by remember { mutableStateOf<com.youramon.pantrymon.model.ChefRecipeContext?>(null) }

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

    val navigateToChefWithContext: (com.youramon.pantrymon.model.ChefRecipeContext) -> Unit = { ctx ->
        pendingChefContext = ctx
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
                .consumeWindowInsets(innerPadding)
                .imePadding()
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
                        onOpenRecipes = { navController.navigate(Routes.RECIPES) },
                        onAskChef = navigateToChefWithPrompt,
                        onAskChefWithContext = navigateToChefWithContext
                    )
                }
                composable(Routes.CHEF) {
                    ChefScreen(
                        container = container,
                        initialPrompt = pendingChefPrompt,
                        onConsumeInitialPrompt = { pendingChefPrompt = null },
                        initialContext = pendingChefContext,
                        onConsumeInitialContext = { pendingChefContext = null },
                        onOpenRecipes = { navController.navigate(Routes.RECIPES) },
                        onOpenRecipe = { id -> navController.navigate(Routes.recipe(id)) }
                    )
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        container = container,
                        onOpenNutritionProfile = { navController.navigate(Routes.SETTINGS_NUTRITION) },
                        onOpenCookingPreferences = { navController.navigate(Routes.SETTINGS_COOKING) },
                        onOpenKitchenEquipment = { navController.navigate(Routes.SETTINGS_KITCHEN) },
                        onOpenSync = { navController.navigate(Routes.SETTINGS_SYNC) },
                        onOpenAiSettings = { navController.navigate(Routes.SETTINGS_AI) },
                        onOpenRecipes = { navController.navigate(Routes.RECIPES) }
                    )
                }
                composable(Routes.RECIPES) {
                    RecipesScreen(
                        container = container,
                        onOpenRecipe = { id -> navController.navigate(Routes.recipe(id)) { launchSingleTop = true } },
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.RECIPE_DETAIL) { entry ->
                    RecipeDetailScreen(
                        container = container,
                        recipeId = entry.arguments?.getString(Routes.RECIPE_ID).orEmpty(),
                        onAskChefWithContext = navigateToChefWithContext,
                        onBack = { navController.popBackStack() }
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
                composable(Routes.SETTINGS_KITCHEN) {
                    KitchenEquipmentScreen(
                        container = container,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.SETTINGS_SYNC) {
                    SyncSettingsScreen(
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
