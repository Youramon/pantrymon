package com.youramon.pantryramon.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.UUID

@Serializable
enum class ProposalStatus {
    PENDING,
    APPLIED,
    DISMISSED
}

@Serializable
enum class MealTypeHint(val wireValue: String) {
    @SerialName("breakfast") BREAKFAST("breakfast"),
    @SerialName("lunch") LUNCH("lunch"),
    @SerialName("dinner") DINNER("dinner"),
    @SerialName("snack") SNACK("snack"),
    @SerialName("other") OTHER("other");

    companion object {
        fun fromWire(raw: String?): MealTypeHint =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: OTHER
    }
}

@Serializable
data class ChefIngredientUsage(
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val grams: Double? = null,
    val pantryItemId: String? = null,
    val calories: Int = 0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0
) {
    fun formattedSummary(): String {
        val qty = PantryUnits.formatQuantity(amount, unit)
            ?: grams?.takeIf { it.isFinite() && it > 0.0 }?.let { PantryUnits.formatQuantity(it, "g") }
        return if (qty != null) "$name ($qty)" else name
    }

    fun resolvedGrams(): Double? = grams?.takeIf { it.isFinite() && it > 0.0 }
        ?: when (PantryUnits.normalize(unit)) {
            "g" -> amount?.takeIf { it.isFinite() && it > 0.0 }
            "kg" -> amount?.takeIf { it.isFinite() && it > 0.0 }?.let { it * 1_000.0 }
            "oz" -> amount?.takeIf { it.isFinite() && it > 0.0 }?.let { it * 28.3495 }
            "lb" -> amount?.takeIf { it.isFinite() && it > 0.0 }?.let { it * 453.592 }
            else -> null
        }
}

@Serializable
data class ChefMealProposal(
    val id: String = UUID.randomUUID().toString(),
    val status: ProposalStatus = ProposalStatus.PENDING,
    val name: String,
    val mealType: MealTypeHint = MealTypeHint.OTHER,
    val servings: Double = 1.0,
    val prepTimeMinutes: Int? = null,
    val calories: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fiber: Double? = null,
    val sugar: Double? = null,
    val addedSugar: Double? = null,
    val saturatedFat: Double? = null,
    val sodium: Double? = null,
    val potassium: Double? = null,
    val calcium: Double? = null,
    val iron: Double? = null,
    val magnesium: Double? = null,
    val zinc: Double? = null,
    val vitaminA: Double? = null,
    val vitaminC: Double? = null,
    val vitaminD: Double? = null,
    val vitaminB12: Double? = null,
    val folate: Double? = null,
    val omega3: Double? = null,
    val pantryIngredients: List<ChefIngredientUsage> = emptyList(),
    val missingIngredients: List<ChefIngredientUsage> = emptyList(),
    val instructions: List<String> = emptyList(),
    val whyItFits: String? = null,
    val deductedFromPantry: Boolean = false,
    val sentToFudAi: Boolean = false,
    val missingAddedToShopping: Boolean = false
) {
    fun suggestsSameChange(other: ChefMealProposal): Boolean =
        name.trim().equals(other.name.trim(), ignoreCase = true) &&
            calories == other.calories &&
            mealType == other.mealType

    val contextLine: String
        get() {
            val outcome = when (status) {
                ProposalStatus.PENDING -> "waiting for user action"
                ProposalStatus.APPLIED -> buildList {
                    if (deductedFromPantry) add("pantry deducted")
                    if (sentToFudAi) add("sent to Fud AI")
                    if (isEmpty()) add("cooked")
                }.joinToString(", ")
                ProposalStatus.DISMISSED -> "dismissed by user"
            }
            return "[Chef proposed meal \"$name\" ($calories kcal, ${protein.toInt()}g P / ${carbs.toInt()}g C / ${fat.toInt()}g F): $outcome]"
        }
}

@Serializable
data class ChefPantryProposalItem(
    val name: String,
    val quantity: Double? = null,
    val unit: String? = null,
    val location: PantryLocation = PantryLocation.PANTRY,
    val category: PantryCategory = PantryCategory.OTHER,
    val expiresOn: String? = null,
    val notes: String? = null
) {
    fun toPantryDraft(): PantryItemDraft = PantryItemDraft(
        name = name,
        quantity = quantity,
        unit = unit,
        location = location,
        category = category,
        expiresOn = expiresOn,
        notes = notes
    )

    fun toShoppingDraft(sourceRecipeTitle: String? = null): ShoppingItemDraft = ShoppingItemDraft(
        name = name,
        quantity = quantity,
        unit = unit,
        category = category,
        targetLocation = location,
        sourceRecipeTitle = sourceRecipeTitle,
        notes = notes
    )
}

@Serializable
data class ChefPantryProposal(
    val id: String = UUID.randomUUID().toString(),
    val action: Action = Action.ADD,
    val status: ProposalStatus = ProposalStatus.PENDING,
    val items: List<ChefPantryProposalItem>
) {
    @Serializable
    enum class Action {
        @SerialName("add") ADD,
        @SerialName("remove") REMOVE
    }

    fun suggestsSameChange(other: ChefPantryProposal): Boolean =
        action == other.action &&
            items.map { it.name.trim().lowercase() to it.quantity } ==
            other.items.map { it.name.trim().lowercase() to it.quantity }

    val contextLine: String
        get() {
            val outcome = when (status) {
                ProposalStatus.PENDING -> "waiting for user confirmation"
                ProposalStatus.APPLIED -> if (action == Action.ADD) "added to pantry" else "removed from pantry"
                ProposalStatus.DISMISSED -> "dismissed"
            }
            return "[Chef proposed pantry ${action.name.lowercase()} (${items.joinToString { it.name }}): $outcome]"
        }
}

@Serializable
data class ChefShoppingProposal(
    val id: String = UUID.randomUUID().toString(),
    val action: Action = Action.ADD,
    val status: ProposalStatus = ProposalStatus.PENDING,
    val sourceRecipeTitle: String? = null,
    val items: List<ChefPantryProposalItem>
) {
    @Serializable
    enum class Action {
        @SerialName("add") ADD,
        @SerialName("remove") REMOVE
    }

    fun suggestsSameChange(other: ChefShoppingProposal): Boolean =
        action == other.action &&
            items.map { it.name.trim().lowercase() to it.quantity } ==
            other.items.map { it.name.trim().lowercase() to it.quantity }

    val contextLine: String
        get() {
            val outcome = when (status) {
                ProposalStatus.PENDING -> "waiting for user confirmation"
                ProposalStatus.APPLIED -> if (action == Action.ADD) "added to shopping list" else "removed from shopping list"
                ProposalStatus.DISMISSED -> "dismissed"
            }
            return "[Chef proposed shopping list ${action.name.lowercase()} (${items.joinToString { it.name }}): $outcome]"
        }
}

@Serializable
data class ChefPreferenceProposal(
    val id: String = UUID.randomUUID().toString(),
    val status: ProposalStatus = ProposalStatus.PENDING,
    val addCuisines: List<String> = emptyList(),
    val addStyles: List<String> = emptyList(),
    val addDislikes: List<String> = emptyList(),
    val removeDislikes: List<String> = emptyList(),
    val recipeDetailLevel: RecipeDetailLevel? = null,
    val notes: String? = null
) {
    fun suggestsSameChange(other: ChefPreferenceProposal): Boolean =
        addCuisines == other.addCuisines &&
            addStyles == other.addStyles &&
            addDislikes == other.addDislikes &&
            removeDislikes == other.removeDislikes &&
            recipeDetailLevel == other.recipeDetailLevel &&
            notes == other.notes

    val contextLine: String
        get() {
            val outcome = when (status) {
                ProposalStatus.PENDING -> "waiting for user to save"
                ProposalStatus.APPLIED -> "saved to cooking preferences"
                ProposalStatus.DISMISSED -> "dismissed"
            }
            return "[Chef proposed updating cooking preferences: $outcome]"
        }
}

@Serializable
data class ChefMessage(
    @Serializable(with = UuidSerializer::class)
    val id: UUID = UUID.randomUUID(),
    val isUser: Boolean,
    val content: String,
    @Serializable(with = InstantSerializer::class)
    val createdAt: Instant = Instant.now(),
    val mealProposals: List<ChefMealProposal> = emptyList(),
    val pantryProposals: List<ChefPantryProposal> = emptyList(),
    val shoppingProposals: List<ChefShoppingProposal> = emptyList(),
    val preferenceProposals: List<ChefPreferenceProposal> = emptyList()
)
