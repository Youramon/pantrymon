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
import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.PantryDeductionResult
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.SavedRecipe
import com.youramon.pantrymon.model.UnmatchedPantryDeduction
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class RecipesUiState(
    val loaded: Boolean = false,
    val recipes: List<SavedRecipe> = emptyList(),
    val pantry: List<PantryItem> = emptyList(),
    val loadingInstructions: Boolean = false,
    val message: String? = null,
    val estimatePieceWeights: Boolean = true,
    val pendingManualDeductions: List<UnmatchedPantryDeduction> = emptyList()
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
            pantryItems = pantry,
            estimatePieceWeights = estimatePieceWeights
        ).filterNot { it.fullyCoveredByPantry }
}

class RecipesViewModel(private val container: AppContainer) : ViewModel() {
    private val loadingInstructions = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)
    private val pendingManualDeductionsState = MutableStateFlow<List<UnmatchedPantryDeduction>>(emptyList())

    private val errorHandler = CoroutineExceptionHandler { _, e ->
        Log.e("PantrymonRecipes", "Recipe action failed", e)
        message.value = AiError.messageFor(e, container.localizedContext)
    }

    val ui: StateFlow<RecipesUiState> = combine(
        container.savedRecipeRepository.recipes,
        container.pantryRepository.items,
        loadingInstructions,
        message,
        container.settingsStore.cookingPreferences,
        pendingManualDeductionsState
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val recipes = arr[0] as List<SavedRecipe>
        @Suppress("UNCHECKED_CAST")
        val pantry = arr[1] as List<PantryItem>
        val loading = arr[2] as Boolean
        val msg = arr[3] as String?
        val prefs = arr[4] as CookingPreferences
        @Suppress("UNCHECKED_CAST")
        val pending = arr[5] as List<UnmatchedPantryDeduction>
        RecipesUiState(
            loaded = true,
            recipes = recipes,
            pantry = pantry,
            loadingInstructions = loading,
            message = msg,
            estimatePieceWeights = prefs.estimatePieceWeights,
            pendingManualDeductions = pending
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecipesUiState())

    fun consumeMessage() {
        message.value = null
    }

    fun cook(context: Context, recipe: SavedRecipe, servings: Double, deductPantry: Boolean, sendToFudAi: Boolean) {
        viewModelScope.launch(errorHandler) {
            val proposal = recipe.toChefMealProposal(servings)
            val result = if (deductPantry) {
                val estimate = container.settingsStore.currentCookingPreferences().estimatePieceWeights
                container.pantryRepository.deductIngredientsDetailed(
                    usages = proposal.pantryIngredients,
                    estimatePieceWeights = estimate
                )
            } else {
                PantryDeductionResult(0)
            }
            if (result.skippedUnitMismatches.isNotEmpty()) {
                pendingManualDeductionsState.value = result.skippedUnitMismatches
            }
            container.savedRecipeRepository.recordCooked(recipe.title, recipe.id.toString())
            message.value = when {
                result.estimatedConversions.isNotEmpty() -> container.localizedContext.getString(
                    R.string.recipes_cooked_deducted_estimated,
                    result.estimatedConversions.joinToString(", ")
                )
                result.anyModified -> container.localizedContext.getString(R.string.recipes_cooked_deducted)
                else -> container.localizedContext.getString(R.string.recipes_cooked)
            }
            if (sendToFudAi) FudAiHandoff.launchInFudAi(context, proposal)
        }
    }

    fun applyManualDeductions(selections: Map<UUID, Double>) {
        pendingManualDeductionsState.value = emptyList()
        if (selections.isEmpty()) return
        viewModelScope.launch(errorHandler) {
            val updated = container.pantryRepository.applyManualDeductions(selections)
            if (updated > 0) {
                message.value = container.localizedContext.getString(R.string.chef_pantry_removed_snackbar, updated)
            }
        }
    }

    fun dismissManualDeductions() {
        pendingManualDeductionsState.value = emptyList()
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
