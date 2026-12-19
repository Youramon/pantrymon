package com.youramon.pantrymon.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.util.Locale
import java.util.UUID
import kotlin.math.round
import kotlin.math.roundToInt

@Serializable
enum class MealSlotType(
    val wireValue: String,
    val sortOrder: Int,
    val mealTypeHint: MealTypeHint
) {
    @SerialName("breakfast") BREAKFAST("breakfast", 0, MealTypeHint.BREAKFAST),
    @SerialName("lunch") LUNCH("lunch", 1, MealTypeHint.LUNCH),
    @SerialName("dinner") DINNER("dinner", 2, MealTypeHint.DINNER),
    @SerialName("snack") SNACK("snack", 3, MealTypeHint.SNACK);

    companion object {
        fun fromWire(raw: String?): MealSlotType {
            val norm = raw?.trim()?.lowercase(Locale.ROOT) ?: return DINNER
            return when (norm) {
                "breakfast", "frühstück", "fruhstuck", "fruehstueck" -> BREAKFAST
                "lunch", "mittagessen", "mittag" -> LUNCH
                "dinner", "supper", "abendessen", "abendbrot", "abend" -> DINNER
                "snack", "zwischenmahlzeit" -> SNACK
                else -> entries.firstOrNull { it.wireValue == norm } ?: DINNER
            }
        }
    }
}

@Serializable
enum class MealSlotMode(val wireValue: String) {
    @SerialName("ai") AI_GENERATE("ai"),
    @SerialName("fixed") FIXED_RECIPE("fixed"),
    @SerialName("leftover") LEFTOVER("leftover");

    companion object {
        fun fromWire(raw: String?): MealSlotMode {
            val norm = raw?.trim()?.lowercase(Locale.ROOT) ?: return AI_GENERATE
            return when (norm) {
                "fixed", "custom", "recipe", "saved" -> FIXED_RECIPE
                "leftover", "leftovers", "reste" -> LEFTOVER
                else -> AI_GENERATE
            }
        }
    }
}

@Serializable
data class PlannedIngredient(
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val grams: Double? = null,
    val category: PantryCategory = PantryCategory.OTHER,
    val targetLocation: PantryLocation = PantryLocation.PANTRY
) {
    fun scaled(factor: Double): PlannedIngredient {
        if (!factor.isFinite() || factor <= 0.0 || kotlin.math.abs(factor - 1.0) < 1e-6) return this
        return copy(
            amount = amount?.takeIf { it.isFinite() && it > 0.0 }?.let { roundClean(it * factor) },
            grams = grams?.takeIf { it.isFinite() && it > 0.0 }?.let { roundClean(it * factor) }
        )
    }

    fun formattedSummary(servings: Double = 1.0): String {
        val s = scaled(servings)
        val normUnit = PantryUnits.normalize(s.unit)
        val primaryQty = PantryUnits.formatQuantity(s.amount, s.unit)
        val gramsQty = s.grams?.takeIf { it.isFinite() && it > 0.0 }?.let { PantryUnits.formatQuantity(it, "g") }
        val qty = when {
            primaryQty != null && gramsQty != null && normUnit != null && normUnit !in setOf("g", "kg", "oz", "lb") ->
                "$primaryQty · ~$gramsQty"
            primaryQty != null -> primaryQty
            else -> gramsQty
        }
        return if (qty != null) "${s.name} ($qty)" else s.name
    }

    fun toChefIngredientUsage(servings: Double = 1.0): ChefIngredientUsage {
        val s = scaled(servings)
        return ChefIngredientUsage(
            name = s.name,
            amount = s.amount,
            unit = s.unit,
            grams = s.grams
        )
    }

    // Must not be private: the generated serializer() lives here and is called from other classes.
    // Hiding it compiles fine but fails at runtime with an IllegalAccessError.
    companion object {
        private fun roundClean(v: Double): Double = round(v * 100.0) / 100.0
    }
}

@Serializable
data class PlannedMeal(
    val title: String,
    val summary: String = "",
    val prepTimeMinutes: Int? = null,
    val calories: Int = 0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
    val fiber: Double? = null,
    val ingredients: List<PlannedIngredient> = emptyList(),
    val instructions: List<String> = emptyList(),
    val savedRecipeId: String? = null
) {
    val hasDetailedInstructions: Boolean
        get() = instructions.isNotEmpty()

    fun toChefMealProposal(
        slotType: MealSlotType,
        servings: Double = 1.0
    ): ChefMealProposal {
        val factor = servings.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        return ChefMealProposal(
            name = title,
            mealType = slotType.mealTypeHint,
            servings = factor,
            prepTimeMinutes = prepTimeMinutes,
            calories = (calories * factor).roundToInt().coerceAtLeast(0),
            protein = round1(protein * factor),
            carbs = round1(carbs * factor),
            fat = round1(fat * factor),
            fiber = fiber?.takeIf { it.isFinite() && it >= 0.0 }?.let { round1(it * factor) },
            pantryIngredients = ingredients.map { it.toChefIngredientUsage(factor) },
            missingIngredients = emptyList(),
            instructions = instructions,
            whyItFits = summary.trim().takeIf { it.isNotEmpty() }
        )
    }

    fun toSavedRecipe(preferredSlotType: MealSlotType, servings: Double = 1.0): SavedRecipe = SavedRecipe(
        id = savedRecipeId?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: UUID.randomUUID(),
        title = title,
        summary = summary,
        preferredSlotType = preferredSlotType,
        prepTimeMinutes = prepTimeMinutes,
        calories = calories,
        protein = protein,
        carbs = carbs,
        fat = fat,
        fiber = fiber,
        ingredients = ingredients,
        instructions = instructions,
        servings = servings
    )

    // Must not be private, see PlannedIngredient.
    companion object {
        private fun round1(v: Double): Double = (round(v * 10.0) / 10.0).coerceAtLeast(0.0)
    }
}

@Serializable
data class MealPlanSlot(
    val id: String,
    val dateIso: String,
    val slotType: MealSlotType,
    val mode: MealSlotMode = MealSlotMode.AI_GENERATE,
    val servings: Double = 1.0,
    val userPrompt: String? = null,
    val leftoverSourceSlotId: String? = null,
    val meal: PlannedMeal? = null,
    val cooked: Boolean = false,
    val deductedFromPantry: Boolean = false,
    val sentToFudAi: Boolean = false,
    val updatedAtEpochMs: Long = Instant.now().toEpochMilli()
) {
    companion object {
        fun slotId(dateIso: String, slotType: MealSlotType): String =
            "${dateIso}_${slotType.wireValue}"
    }
}

/** A recipe of the user's collection. Nutrition and ingredients are per serving. */
@Serializable
data class SavedRecipe(
    @Serializable(with = UuidSerializer::class)
    val id: UUID = UUID.randomUUID(),
    val title: String,
    val summary: String = "",
    val preferredSlotType: MealSlotType = MealSlotType.DINNER,
    val prepTimeMinutes: Int? = null,
    val calories: Int = 0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
    val fiber: Double? = null,
    val ingredients: List<PlannedIngredient> = emptyList(),
    val instructions: List<String> = emptyList(),
    val createdAtEpochMs: Long = Instant.now().toEpochMilli(),
    /** How many servings to suggest when cooking. */
    val servings: Double = 1.0,
    val timesCooked: Int = 0,
    val lastCookedAtEpochMs: Long? = null
) {
    fun toPlannedMeal(): PlannedMeal = PlannedMeal(
        title = title,
        summary = summary,
        prepTimeMinutes = prepTimeMinutes,
        calories = calories,
        protein = protein,
        carbs = carbs,
        fat = fat,
        fiber = fiber,
        ingredients = ingredients,
        instructions = instructions,
        savedRecipeId = id.toString()
    )

    fun toChefMealProposal(servings: Double = this.servings): ChefMealProposal =
        toPlannedMeal().toChefMealProposal(preferredSlotType, servings)

    companion object {
        /** A chat recipe lists totals for all its servings. */
        fun fromProposal(proposal: ChefMealProposal): SavedRecipe {
            val servings = proposal.servings.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            return SavedRecipe(
                title = proposal.name,
                summary = proposal.whyItFits.orEmpty(),
                preferredSlotType = MealSlotType.entries.firstOrNull { it.mealTypeHint == proposal.mealType }
                    ?: MealSlotType.DINNER,
                prepTimeMinutes = proposal.prepTimeMinutes,
                calories = (proposal.calories / servings).roundToInt(),
                protein = proposal.protein / servings,
                carbs = proposal.carbs / servings,
                fat = proposal.fat / servings,
                fiber = proposal.fiber?.div(servings),
                ingredients = (proposal.pantryIngredients + proposal.missingIngredients).map {
                    PlannedIngredient(
                        name = it.name,
                        amount = it.amount?.div(servings),
                        unit = it.unit,
                        grams = it.grams?.div(servings)
                    )
                },
                instructions = proposal.instructions,
                servings = servings
            )
        }
    }
}

@Serializable
data class WeeklyPlanTemplate(
    val enabledSlotsByDayOfWeek: Map<Int, List<MealSlotType>> = defaultMap()
) {
    fun slotsFor(dayOfWeekValue: Int): List<MealSlotType> =
        (enabledSlotsByDayOfWeek[dayOfWeekValue] ?: emptyList())
            .distinct()
            .sortedBy { it.sortOrder }

    companion object {
        fun defaultMap(): Map<Int, List<MealSlotType>> = DayOfWeek.entries.associate { dow ->
            dow.value to listOf(MealSlotType.BREAKFAST, MealSlotType.LUNCH, MealSlotType.DINNER)
        }
    }
}

data class ConsolidatedShoppingEntry(
    val key: String,
    val name: String,
    val totalNeededQty: Double?,
    val unit: String?,
    val availableInPantryQty: Double?,
    val availableInPantryUnit: String?,
    val toBuyQty: Double?,
    val toBuyUnit: String?,
    val fullyCoveredByPantry: Boolean,
    val category: PantryCategory,
    val targetLocation: PantryLocation,
    val usedInRecipes: List<String>,
    val selected: Boolean = !fullyCoveredByPantry
) {
    fun toShoppingItemDraft(): ShoppingItemDraft = ShoppingItemDraft(
        name = name,
        quantity = toBuyQty ?: totalNeededQty,
        unit = toBuyUnit ?: unit,
        category = category,
        targetLocation = targetLocation,
        sourceRecipeTitle = usedInRecipes.joinToString(", ").take(120).takeIf { it.isNotBlank() },
        selected = selected
    )
}
