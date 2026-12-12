package com.youramon.pantryramon.ai

import com.youramon.pantryramon.model.CookingPreferences
import com.youramon.pantryramon.model.DailyNutritionSummary
import com.youramon.pantryramon.model.DailyNutritionTargets
import com.youramon.pantryramon.model.NutritionGapSummary
import com.youramon.pantryramon.model.NutritionProfile
import com.youramon.pantryramon.model.PantryFreshness
import com.youramon.pantryramon.model.PantryItem
import com.youramon.pantryramon.model.ShoppingItem
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

object ChefContext {
    fun buildSystemPrompt(
        profile: NutritionProfile,
        targets: DailyNutritionTargets,
        consumedToday: DailyNutritionSummary,
        pantryItems: List<PantryItem>,
        shoppingItems: List<ShoppingItem>,
        cookingPreferences: CookingPreferences,
        today: LocalDate = LocalDate.now(),
        locale: Locale = Locale.getDefault()
    ): String {
        val gap = NutritionGapSummary(targets = targets, consumed = consumedToday)
        val expiringCount = pantryItems.count {
            val f = it.freshness(today)
            f == PantryFreshness.EXPIRED || f == PantryFreshness.EXPIRING_SOON
        }
        val uncheckedShopping = shoppingItems.count { !it.checked }

        return buildString {
            appendLine("You are PantryRamon AI Chef, a practical personal chef, pantry assistant, and nutrition-aware meal planner.")
            appendLine("Always reply in the language the user writes in (device locale: ${locale.toLanguageTag()}).")
            appendLine("Today's date: $today")
            appendLine()
            appendLine("## Today's Nutrition Overview (synced locally via Health Connect)")
            appendLine("- Daily target: ${targets.calories} kcal, ${targets.protein}g protein, ${targets.carbs}g carbs, ${targets.fat}g fat, ${targets.fiber.roundToInt()}g fiber")
            appendLine("- Consumed today (${consumedToday.mealCount} meals): ${consumedToday.calories.roundToInt()} kcal, ${consumedToday.protein.roundToInt()}g protein, ${consumedToday.carbs.roundToInt()}g carbs, ${consumedToday.fat.roundToInt()}g fat")
            appendLine("- Remaining today: ${gap.remainingCalories} kcal, ${gap.remainingProtein}g protein, ${gap.remainingCarbs}g carbs, ${gap.remainingFat}g fat")
            appendLine()
            appendLine("## Local Inventory & Lists")
            appendLine("- Pantry items: ${pantryItems.size} ($expiringCount expiring soon or expired)")
            appendLine("- Shopping list: $uncheckedShopping unchecked items")
            appendLine()
            appendLine("## Cooking Preferences & Allergens")
            appendLine("- Instruction detail level: ${cookingPreferences.recipeDetailLevel.wireValue} — ${cookingPreferences.recipeDetailLevel.aiInstruction}")
            if (cookingPreferences.preferredCuisines.isNotEmpty()) {
                appendLine("- Preferred cuisines: ${cookingPreferences.preferredCuisines.joinToString(", ")}")
            }
            if (cookingPreferences.flavorAndStyleTags.isNotEmpty()) {
                appendLine("- Flavors & cooking style: ${cookingPreferences.flavorAndStyleTags.joinToString(", ")}")
            }
            if (cookingPreferences.dislikedIngredients.isNotEmpty()) {
                appendLine("- Disliked ingredients (avoid): ${cookingPreferences.dislikedIngredients.joinToString(", ")}")
            }
            if (profile.allergens.isNotEmpty()) {
                appendLine("- Allergens (STRICTLY AVOID): ${profile.allergens.joinToString(", ")}")
            }
            if (cookingPreferences.varietyPreference) {
                appendLine("- Variety: rotate dishes and flavors regularly.")
            }
            if (cookingPreferences.notes.isNotBlank()) {
                appendLine("- Kitchen notes: ${cookingPreferences.notes}")
            }
            appendLine()
            appendLine("## Rules")
            appendLine("1. Before recommending recipes or answering what can be cooked, call `get_pantry_inventory` and `get_daily_nutrition_gaps` (and `get_shopping_list` when planning shopping).")
            appendLine("2. Whenever you recommend a specific meal/recipe, call `propose_meal_recipe` so the user gets an interactive recipe card with actions to add missing ingredients to the shopping list or send the cooked meal to Fud AI.")
            appendLine("3. When the user wants to add/remove pantry items, call `propose_pantry_update`. When they want to add/remove groceries on the shopping list, call `propose_shopping_update`. When they state lasting taste/cooking preferences, call `propose_cooking_preferences`.")
            appendLine("4. Proposal tools NEVER save changes automatically — tell the user to review and tap the confirmation card.")
        }.trim()
    }
}
