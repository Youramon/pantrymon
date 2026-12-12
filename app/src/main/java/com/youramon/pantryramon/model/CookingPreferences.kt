package com.youramon.pantryramon.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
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
data class CookingPreferences(
    val preferredCuisines: List<String> = emptyList(),
    val flavorAndStyleTags: List<String> = emptyList(),
    val dislikedIngredients: List<String> = emptyList(),
    val recipeDetailLevel: RecipeDetailLevel = RecipeDetailLevel.STANDARD,
    val varietyPreference: Boolean = true,
    val notes: String = ""
) {
    val isConfigured: Boolean
        get() = preferredCuisines.isNotEmpty() ||
            flavorAndStyleTags.isNotEmpty() ||
            dislikedIngredients.isNotEmpty() ||
            recipeDetailLevel != RecipeDetailLevel.STANDARD ||
            !varietyPreference ||
            notes.isNotBlank()

    fun sanitized(): CookingPreferences = copy(
        preferredCuisines = cleanTags(preferredCuisines),
        flavorAndStyleTags = cleanTags(flavorAndStyleTags),
        dislikedIngredients = cleanTags(dislikedIngredients),
        notes = notes.trim().take(1_000)
    )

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
