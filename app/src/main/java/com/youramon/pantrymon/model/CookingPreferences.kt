package com.youramon.pantrymon.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.Locale

@Serializable
enum class RecipeDetailLevel(val wireValue: String) {
    @SerialName("brief") BRIEF("brief"),
    @SerialName("standard") STANDARD("standard"),
    @SerialName("detailed") DETAILED("detailed");

    val aiInstruction: String
        get() = when (this) {
            BRIEF -> "Keep recipe instructions concise (3-5 short steps focusing on essentials and timing)."
            STANDARD -> "Give clear, balanced recipe steps (5-7 steps with key temperatures, times, and seasoning tips)."
            DETAILED -> "Give thorough, step-by-step cooking instructions (6-10 detailed steps including prep, exact temperatures/heat levels, timing, visual doneness cues, and seasoning/plating tips)."
        }

    companion object {
        fun fromWire(raw: String?): RecipeDetailLevel {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT) ?: return STANDARD
            return when (normalized) {
                "brief", "short", "minimal", "kurz", "knapp" -> BRIEF
                "detailed", "step_by_step", "verbose", "full", "detailliert", "ausführlich", "ausfuhrlich" -> DETAILED
                else -> STANDARD
            }
        }
    }
}

@Serializable
enum class StoveType(val wireValue: String) {
    @SerialName("unspecified") UNSPECIFIED("unspecified"),
    @SerialName("induction") INDUCTION("induction"),
    @SerialName("ceramic") CERAMIC("ceramic"),
    @SerialName("electric") ELECTRIC("electric"),
    @SerialName("gas") GAS("gas");

    val promptLabel: String
        get() = when (this) {
            UNSPECIFIED -> ""
            INDUCTION -> "induction"
            CERAMIC -> "ceramic/glass-top electric"
            ELECTRIC -> "classic electric"
            GAS -> "gas"
        }
}

@Serializable
enum class StoveHeatScale(val wireValue: String) {
    @SerialName("unspecified") UNSPECIFIED("unspecified"),
    @SerialName("1_to_3") ONE_TO_THREE("1_to_3"),
    @SerialName("1_to_6") ONE_TO_SIX("1_to_6"),
    @SerialName("1_to_9") ONE_TO_NINE("1_to_9"),
    @SerialName("1_to_9_half") ONE_TO_NINE_HALF("1_to_9_half"),
    @SerialName("1_to_12") ONE_TO_TWELVE("1_to_12"),
    @SerialName("stepless") STEPLESS("stepless"),
    @SerialName("custom") CUSTOM("custom");

    fun promptDescription(customText: String): String? = when (this) {
        UNSPECIFIED -> null
        ONE_TO_THREE -> "levels 1–3"
        ONE_TO_SIX -> "levels 1–6"
        ONE_TO_NINE -> "levels 1–9"
        ONE_TO_NINE_HALF -> "levels 1–9 with half-steps (e.g. 4.5, 6.5)"
        ONE_TO_TWELVE -> "levels 1–12"
        STEPLESS -> "stepless (low / medium / high)"
        CUSTOM -> customText.trim().takeIf { it.isNotEmpty() }
    }
}

@Serializable
data class KitchenEquipment(
    val hasStove: Boolean = false,
    val stoveType: StoveType = StoveType.UNSPECIFIED,
    val stoveHeatScale: StoveHeatScale = StoveHeatScale.UNSPECIFIED,
    val stoveCustomHeatScale: String = "",
    val stoveLargeBurners: Int = 0,
    val stoveMediumBurners: Int = 0,
    val stoveSmallBurners: Int = 0,
    val hasOven: Boolean = false,
    val ovenHasConvection: Boolean = false,
    val ovenHasGrill: Boolean = false,
    val hasMicrowave: Boolean = false,
    val hasAirfryer: Boolean = false,
    val otherAppliances: List<String> = emptyList(),
    val notes: String = ""
) {
    val totalBurners: Int
        get() = stoveLargeBurners + stoveMediumBurners + stoveSmallBurners

    val hasAnyCoreAppliance: Boolean
        get() = hasStove || hasOven || hasMicrowave || hasAirfryer

    val isConfigured: Boolean
        get() = hasAnyCoreAppliance || otherAppliances.isNotEmpty() || notes.isNotBlank()

    fun sanitized(): KitchenEquipment = copy(
        stoveLargeBurners = stoveLargeBurners.coerceIn(0, 6),
        stoveMediumBurners = stoveMediumBurners.coerceIn(0, 6),
        stoveSmallBurners = stoveSmallBurners.coerceIn(0, 6),
        stoveCustomHeatScale = stoveCustomHeatScale.trim().take(60),
        otherAppliances = CookingPreferences.cleanTags(otherAppliances),
        notes = notes.trim().take(500)
    )

    fun promptSummary(): String? {
        val clean = sanitized()
        if (!clean.isConfigured) return null

        val available = buildList {
            if (clean.hasStove) {
                val stoveDetails = buildList {
                    if (clean.stoveType.promptLabel.isNotEmpty()) add(clean.stoveType.promptLabel)
                    clean.stoveHeatScale.promptDescription(clean.stoveCustomHeatScale)?.let { desc ->
                        add("heat scale: $desc")
                    }
                    if (clean.totalBurners > 0) {
                        val burnerParts = buildList {
                            if (clean.stoveLargeBurners > 0) add("${clean.stoveLargeBurners} large")
                            if (clean.stoveMediumBurners > 0) add("${clean.stoveMediumBurners} medium")
                            if (clean.stoveSmallBurners > 0) add("${clean.stoveSmallBurners} small")
                        }
                        add("${burnerParts.joinToString(", ")} burners (${clean.totalBurners} total)")
                    }
                }
                add(
                    if (stoveDetails.isEmpty()) "Stove"
                    else "Stove (${stoveDetails.joinToString("; ")})"
                )
            }
            if (clean.hasOven) {
                val ovenDetails = buildList {
                    if (clean.ovenHasConvection) add("convection")
                    if (clean.ovenHasGrill) add("grill/broiler")
                }
                add(
                    if (ovenDetails.isEmpty()) "Oven"
                    else "Oven (${ovenDetails.joinToString(", ")})"
                )
            }
            if (clean.hasAirfryer) add("Airfryer")
            if (clean.hasMicrowave) add("Microwave")
            clean.otherAppliances.forEach { add(promptNameForExtraAppliance(it)) }
        }

        val scaleDesc = if (clean.hasStove) {
            clean.stoveHeatScale.promptDescription(clean.stoveCustomHeatScale)
        } else {
            null
        }

        return buildString {
            if (available.isNotEmpty()) {
                appendLine("- Available appliances: ${available.joinToString(", ")}")
            }
            if (clean.hasAnyCoreAppliance) {
                val missing = buildList {
                    if (!clean.hasStove) add("Stove")
                    if (!clean.hasOven) add("Oven")
                    if (!clean.hasAirfryer) add("Airfryer")
                    if (!clean.hasMicrowave) add("Microwave")
                }
                if (missing.isNotEmpty()) {
                    appendLine("- Not available (do NOT require): ${missing.joinToString(", ")}")
                }
            }
            if (clean.notes.isNotBlank()) {
                appendLine("- Equipment notes: ${clean.notes}")
            }
            if (clean.hasAnyCoreAppliance) {
                val guidance = buildString {
                    append("Tailor dishes, cooking methods, and step-by-step instructions strictly to the available appliances")
                    if (clean.hasStove && clean.totalBurners > 0) {
                        append(" and burner capacity (at most ${clean.totalBurners} concurrent burners)")
                    }
                    append(".")
                    if (scaleDesc != null) {
                        append(" For stove steps, specify exact heat levels on the user's scale ($scaleDesc)")
                        if (clean.totalBurners > 0) {
                            append(" and appropriate burner size where helpful")
                        }
                        append(".")
                    }
                }
                appendLine("- Equipment guidance: $guidance")
            }
        }.trimEnd()
    }

    companion object {
        val PresetExtraAppliances = listOf(
            "blender",
            "immersion_blender",
            "rice_cooker",
            "kettle",
            "toaster",
            "contact_grill",
            "pressure_cooker",
            "slow_cooker",
            "steamer",
            "food_processor",
            "hand_mixer"
        )

        fun promptNameForExtraAppliance(key: String): String = when (key) {
            "blender" -> "Blender"
            "immersion_blender" -> "Immersion blender"
            "rice_cooker" -> "Rice cooker"
            "kettle" -> "Electric kettle"
            "toaster" -> "Toaster"
            "contact_grill" -> "Contact grill"
            "pressure_cooker" -> "Pressure cooker / Instant Pot"
            "slow_cooker" -> "Slow cooker"
            "steamer" -> "Steamer"
            "food_processor" -> "Food processor"
            "hand_mixer" -> "Hand mixer"
            else -> key
        }
    }
}

@Serializable
data class CookingPreferences(
    val preferredCuisines: List<String> = emptyList(),
    val flavorAndStyleTags: List<String> = emptyList(),
    val dislikedIngredients: List<String> = emptyList(),
    val recipeDetailLevel: RecipeDetailLevel = RecipeDetailLevel.STANDARD,
    val varietyPreference: Boolean = true,
    val defaultServings: Int = 1,
    val includeEatingOut: Boolean = false,
    val pantryOnlyMode: Boolean = false,
    val maxPantryItemsForAi: Int? = null,
    val estimatePieceWeights: Boolean = true,
    val notes: String = "",
    val kitchenEquipment: KitchenEquipment = KitchenEquipment()
) {
    val isConfigured: Boolean
        get() = preferredCuisines.isNotEmpty() ||
            flavorAndStyleTags.isNotEmpty() ||
            dislikedIngredients.isNotEmpty() ||
            recipeDetailLevel != RecipeDetailLevel.STANDARD ||
            !varietyPreference ||
            defaultServings != 1 ||
            includeEatingOut ||
            pantryOnlyMode ||
            maxPantryItemsForAi != null ||
            !estimatePieceWeights ||
            notes.isNotBlank() ||
            kitchenEquipment.isConfigured

    fun sanitized(): CookingPreferences = copy(
        defaultServings = defaultServings.coerceIn(1, 10),
        maxPantryItemsForAi = maxPantryItemsForAi?.coerceIn(MIN_PANTRY_ITEMS_LIMIT, MAX_PANTRY_ITEMS_LIMIT),
        preferredCuisines = cleanTags(preferredCuisines),
        flavorAndStyleTags = cleanTags(flavorAndStyleTags),
        dislikedIngredients = cleanTags(dislikedIngredients),
        notes = notes.trim().take(1_000),
        kitchenEquipment = kitchenEquipment.sanitized()
    )

    fun selectPantryItemsForAi(
        items: List<PantryItem>,
        today: LocalDate = LocalDate.now()
    ): List<PantryItem> {
        val sorted = items.sortedWith(
            compareBy<PantryItem> { it.daysUntilExpiry(today) ?: Long.MAX_VALUE }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
        val limit = sanitized().maxPantryItemsForAi
        return if (limit != null) sorted.take(limit) else sorted
    }

    fun mergedWith(
        addCuisines: List<String> = emptyList(),
        addStyles: List<String> = emptyList(),
        addDislikes: List<String> = emptyList(),
        removeDislikes: List<String> = emptyList(),
        recipeDetailLevel: RecipeDetailLevel? = null,
        notes: String? = null
    ): CookingPreferences {
        val removedSet = removeDislikes.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        val nextDislikes = cleanTags(dislikedIngredients + addDislikes)
            .filterNot { it.lowercase(Locale.ROOT) in removedSet }
        val nextNotes = when {
            notes == null -> this.notes
            notes.isBlank() -> this.notes
            this.notes.isBlank() -> notes.trim()
            this.notes.contains(notes.trim(), ignoreCase = true) -> this.notes
            else -> "${this.notes}\n${notes.trim()}"
        }
        return copy(
            preferredCuisines = cleanTags(preferredCuisines + addCuisines),
            flavorAndStyleTags = cleanTags(flavorAndStyleTags + addStyles),
            dislikedIngredients = nextDislikes,
            recipeDetailLevel = recipeDetailLevel ?: this.recipeDetailLevel,
            notes = nextNotes
        ).sanitized()
    }

    companion object {
        const val MIN_PANTRY_ITEMS_LIMIT = 5
        const val MAX_PANTRY_ITEMS_LIMIT = 200
        const val DEFAULT_PANTRY_ITEMS_LIMIT = 20
        val PresetPantryItemLimits = listOf(15, 20, 30, 50)

        val PresetCuisines = listOf(
            "Mediterranean",
            "Argentinian",
            "Mexican",
            "Asian",
            "Indian",
            "Italian",
            "Middle Eastern",
            "German"
        )

        val PresetFlavorStyles = listOf(
            "Spicy",
            "Well-seasoned",
            "Whole-food / Healthy",
            "Exotic",
            "High-protein",
            "Quick (<20 min)",
            "Budget-friendly",
            "Meal-prep friendly",
            "One-pot / Pan"
        )

        fun cleanTags(tags: List<String>): List<String> {
            val seen = mutableSetOf<String>()
            val result = mutableListOf<String>()
            for (tag in tags) {
                val trimmed = tag.trim()
                if (trimmed.isEmpty()) continue
                val key = trimmed.lowercase(Locale.ROOT)
                if (seen.add(key)) {
                    result += trimmed.take(60)
                }
            }
            return result
        }
    }
}
