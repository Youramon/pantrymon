package com.youramon.pantrymon.integration

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.ui.components.markdownToPlainText
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Base64
import kotlin.math.roundToInt

/**
 * Local handoff from Pantrymon into Fud AI via `fudai://add-meal?d=<base64url>`
 * (byte-compatible with Fud AI's `MealShare.meals(uri)` schema) plus rich text copy fallback.
 */
object FudAiHandoff {
    const val SCHEME = "fudai"
    const val HOST = "add-meal"
    private const val PAYLOAD_VERSION = 1

    fun buildPayloadJson(proposal: ChefMealProposal): JsonObject {
        val mealObj = buildJsonObject {
            put("name", proposal.name.trim().ifEmpty { "Meal" })
            put("calories", proposal.calories.coerceAtLeast(0))
            put("protein", proposal.protein.coerceAtLeast(0.0))
            put("carbs", proposal.carbs.coerceAtLeast(0.0))
            put("fat", proposal.fat.coerceAtLeast(0.0))
            put("mealType", proposal.mealType.wireValue)

            fun putOptionalDouble(key: String, value: Double?) {
                if (value != null && value.isFinite() && value >= 0.0) {
                    put(key, value)
                }
            }

            putOptionalDouble("fiber", proposal.fiber)
            putOptionalDouble("sugar", proposal.sugar)
            putOptionalDouble("addedSugar", proposal.addedSugar)
            putOptionalDouble("saturatedFat", proposal.saturatedFat)
            putOptionalDouble("sodium", proposal.sodium)
            putOptionalDouble("potassium", proposal.potassium)
            putOptionalDouble("calcium", proposal.calcium)
            putOptionalDouble("iron", proposal.iron)
            putOptionalDouble("magnesium", proposal.magnesium)
            putOptionalDouble("zinc", proposal.zinc)
            putOptionalDouble("vitaminA", proposal.vitaminA)
            putOptionalDouble("vitaminC", proposal.vitaminC)
            putOptionalDouble("vitaminD", proposal.vitaminD)
            putOptionalDouble("vitaminB12", proposal.vitaminB12)
            putOptionalDouble("folate", proposal.folate)
            putOptionalDouble("omega3", proposal.omega3)

            val ingredients = (proposal.pantryIngredients + proposal.missingIngredients).mapNotNull { usage ->
                val ingredientName = usage.name.trim()
                val grams = usage.resolvedGrams()
                if (ingredientName.isEmpty() || grams == null || grams <= 0.0) null
                else usage to grams
            }

            val totalGrams = ingredients.sumOf { it.second }.takeIf { it > 0.0 }
            if (totalGrams != null) {
                put("servingSizeGrams", totalGrams)
            }
            val servings = proposal.servings.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            put("selectedServingQuantity", servings)
            if (totalGrams == null) {
                put("selectedServingUnit", "serving")
            }

            val noteParts = buildList {
                proposal.whyItFits?.trim()?.takeIf { it.isNotEmpty() }?.let { add(markdownToPlainText(it)) }
                if (proposal.instructions.isNotEmpty()) {
                    add(proposal.instructions.mapIndexed { idx, step -> "${idx + 1}. ${markdownToPlainText(step)}" }.joinToString(" "))
                }
            }
            if (noteParts.isNotEmpty()) {
                put("customNote", noteParts.joinToString("\n").take(1500))
            }

            if (ingredients.isNotEmpty()) {
                put("ingredients", buildJsonArray {
                    ingredients.forEach { (usage, grams) ->
                        add(buildJsonObject {
                            put("name", usage.name.trim())
                            put("grams", grams)
                            put("calories", usage.calories.coerceAtLeast(0))
                            put("protein", usage.protein.coerceAtLeast(0.0))
                            put("carbs", usage.carbs.coerceAtLeast(0.0))
                            put("fat", usage.fat.coerceAtLeast(0.0))
                        })
                    }
                })
            }
        }

        return buildJsonObject {
            put("v", PAYLOAD_VERSION)
            put("meals", buildJsonArray { add(mealObj) })
        }
    }

    fun buildDeepLink(proposal: ChefMealProposal): String {
        val jsonText = buildPayloadJson(proposal).toString()
        val encoded = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(jsonText.toByteArray(Charsets.UTF_8))
        return "$SCHEME://$HOST?d=$encoded"
    }

    fun createLaunchIntent(proposal: ChefMealProposal): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(buildDeepLink(proposal))).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun isInstalled(context: Context): Boolean =
        Intent(Intent.ACTION_VIEW, Uri.parse("$SCHEME://$HOST")).resolveActivity(context.packageManager) != null

    fun launchInFudAi(context: Context, proposal: ChefMealProposal): Boolean = try {
        context.startActivity(createLaunchIntent(proposal))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    fun formatDetailedRecipeText(proposal: ChefMealProposal, german: Boolean): String = buildString {
        appendLine(proposal.name.trim())
        val meta = buildList<String> {
            add("${proposal.calories} kcal")
            add("${proposal.protein.roundToInt()}g P")
            add("${proposal.carbs.roundToInt()}g C")
            add("${proposal.fat.roundToInt()}g F")
            proposal.fiber?.takeIf { it > 0.0 }?.let {
                add(if (german) "${it.roundToInt()}g Ballaststoffe" else "${it.roundToInt()}g Fiber")
            }
        }
        appendLine(meta.joinToString(" · "))

        val timing = buildList {
            proposal.prepTimeMinutes?.let {
                add(if (german) "$it Min." else "$it min")
            }
            val servStr = if (proposal.servings % 1.0 == 0.0) proposal.servings.toInt().toString() else proposal.servings.toString()
            add(if (german) "$servStr Portionen" else "$servStr servings")
        }
        if (timing.isNotEmpty()) appendLine(timing.joinToString(" · "))

        proposal.whyItFits?.trim()?.takeIf { it.isNotEmpty() }?.let {
            appendLine()
            appendLine(markdownToPlainText(it))
        }

        val allIngredients = proposal.pantryIngredients + proposal.missingIngredients
        if (allIngredients.isNotEmpty()) {
            appendLine()
            appendLine(if (german) "Zutaten:" else "Ingredients:")
            allIngredients.forEach { usage ->
                appendLine("- ${usage.formattedSummary()}")
            }
        }

        if (proposal.instructions.isNotEmpty()) {
            appendLine()
            appendLine(if (german) "Zubereitung:" else "Instructions:")
            proposal.instructions.forEachIndexed { idx, step ->
                appendLine("${idx + 1}. ${markdownToPlainText(step)}")
            }
        }
    }.trim()
}
