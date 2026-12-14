package com.youramon.pantrymon.ui.recipes

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.ai.AiError
import com.youramon.pantrymon.data.MealPlanShoppingConsolidator
import com.youramon.pantrymon.integration.FudAiHandoff
import com.youramon.pantrymon.model.ConsolidatedShoppingEntry
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.SavedRecipe
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RecipesUiState(
    val loaded: Boolean = false,
    val recipes: List<SavedRecipe> = emptyList(),
    val pantry: List<PantryItem> = emptyList(),
    val loadingInstructions: Boolean = false,
    val message: String? = null
) {
    fun matching(query: String): List<SavedRecipe> {
        val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return recipes.filter { recipe ->
            words.all { word ->
                recipe.title.contains(word, ignoreCase = true) ||
                    recipe.ingredients.any { it.name.contains(word, ignoreCase = true) }
            }
        }
    }

    /** What the pantry does not cover, judged the same way as for the weekly shopping list. */
    fun missingFor(recipe: SavedRecipe, servings: Double): List<ConsolidatedShoppingEntry> =
        MealPlanShoppingConsolidator.consolidate(
            slots = listOf(
                MealPlanSlot(
                    id = recipe.id.toString(),
                    dateIso = "",
                    slotType = recipe.preferredSlotType,
                    servings = servings,
                    meal = recipe.toPlannedMeal()
                )
            ),
            pantryItems = pantry
        ).filterNot { it.fullyCoveredByPantry }
}

class RecipesViewModel(private val container: AppContainer) : ViewModel() {
    private val loadingInstructions = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)

    private val errorHandler = CoroutineExceptionHandler { _, e ->
        Log.e("PantrymonRecipes", "Recipe action failed", e)
        message.value = AiError.messageFor(e, container.localizedContext)
    }

    val ui: StateFlow<RecipesUiState> = combine(
        container.savedRecipeRepository.recipes,
        container.pantryRepository.items,
        loadingInstructions,
        message
    ) { recipes, pantry, loading, message ->
        RecipesUiState(true, recipes, pantry, loading, message)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecipesUiState())

    fun consumeMessage() {
        message.value = null
    }

    fun cook(context: Context, recipe: SavedRecipe, servings: Double, deductPantry: Boolean, sendToFudAi: Boolean) {
        viewModelScope.launch(errorHandler) {
            val proposal = recipe.toChefMealProposal(servings)
            val deducted = deductPantry && container.pantryRepository.deductIngredients(proposal.pantryIngredients) > 0
            container.savedRecipeRepository.recordCooked(recipe.title, recipe.id.toString())
            message.value = container.localizedContext.getString(
                if (deducted) R.string.recipes_cooked_deducted else R.string.recipes_cooked
            )
            if (sendToFudAi) FudAiHandoff.launchInFudAi(context, proposal)
        }
    }

    fun addMissingToShopping(recipe: SavedRecipe, missing: List<ConsolidatedShoppingEntry>) {
        viewModelScope.launch(errorHandler) {
            container.shoppingRepository.addItems(
                missing.map { it.toShoppingItemDraft().copy(sourceRecipeTitle = recipe.title, selected = true) }
            )
            message.value = container.localizedContext.getString(R.string.planner_shopping_added_snackbar, missing.size)
        }
    }

    fun generateInstructions(recipe: SavedRecipe) {
        if (loadingInstructions.value) return
        viewModelScope.launch(errorHandler) {
            loadingInstructions.value = true
            try {
                container.mealPlanAiService.generateInstructions(recipe)
            } finally {
                loadingInstructions.value = false
            }
        }
    }

    fun delete(recipe: SavedRecipe) {
        viewModelScope.launch(errorHandler) { container.savedRecipeRepository.delete(recipe.id) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = RecipesViewModel(container) as T
    }
}
