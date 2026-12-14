package com.youramon.pantrymon.integration

import com.youramon.pantrymon.model.ChefIngredientUsage
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.model.MealTypeHint
import com.youramon.pantrymon.model.PantryUnits
import com.youramon.pantrymon.ui.components.markdownToPlainText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Recipes as schema.org/Recipe JSON. Any recipe app that reads JSON-LD can import this; the additional
 * `openCook*` fields keep quantity, unit, and name apart so that OpenCook can scale ingredients exactly.
 */
object OpenCookExport {
    private const val SOURCE_URL = "https://github.com/Youramon/pantrymon"
    private val prettyJson = Json { prettyPrint = true }

    /** One recipe becomes an object, several become an array. OpenCook imports both. */
    fun toJson(recipes: List<ChefMealProposal>, german: Boolean): String {
        val items = recipes.map { toRecipe(it, german) }
        return prettyJson.encodeToString(
            kotlinx.serialization.json.JsonElement.serializer(),
            items.singleOrNull() ?: JsonArray(items)
        )
    }

    /** A minimal web page with the recipe embedded the way recipe sites do it. */
    fun toHtmlPage(recipe: ChefMealProposal, german: Boolean): String {
        // OpenCook remembers the page address as the source, so name a lasting one.
        val json = JsonObject(toRecipe(recipe, german) + ("url" to JsonPrimitive(SOURCE_URL)))
            .toString()
            .replace("</", "<\\/")
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<script type=\"application/ld+json\">$json</script></head><body></body></html>"
    }

    fun fileName(recipes: List<ChefMealProposal>): String {
        val base = recipes.singleOrNull()?.name
            ?.replace(Regex("[^\\p{L}\\p{N}]+"), "-")
            ?.trim('-')
            ?.take(60)
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }
        return "${base ?: "pantrymon-recipes"}.json"
    }

    private fun toRecipe(recipe: ChefMealProposal, german: Boolean): JsonObject = buildJsonObject {
        // Ingredients and nutrition are totals for the whole batch; OpenCook expects whole servings.
        val servings = recipe.servings.takeIf { it.isFinite() }?.roundToInt()?.coerceAtLeast(1) ?: 1
        val ingredients = (recipe.pantryIngredients + recipe.missingIngredients)
            .filter { it.name.isNotBlank() }
            .map { it.toLine(german) }

        put("@context", "https://schema.org")
        put("@type", "Recipe")
        put("name", markdownToPlainText(recipe.name).ifBlank { if (german) "Rezept" else "Recipe" })
        recipe.whyItFits?.takeIf { it.isNotBlank() }?.let { put("description", markdownToPlainText(it)) }
        put(
            "recipeYield",
            when {
                german -> if (servings == 1) "1 Portion" else "$servings Portionen"
                else -> if (servings == 1) "1 serving" else "$servings servings"
            }
        )
        put("openCookServings", servings)
        recipe.prepTimeMinutes?.takeIf { it > 0 }?.let { put("totalTime", "PT${it}M") }
        if (recipe.mealType != MealTypeHint.OTHER) {
            putJsonArray("openCookMealTypes") { add(recipe.mealType.wireValue) }
        }

        putJsonArray("recipeIngredient") {
            ingredients.forEach { line ->
                add(listOfNotNull(line.quantity?.toPlainString(), line.unit, line.name).joinToString(" "))
            }
        }
        putJsonArray("openCookIngredients") {
            ingredients.forEach { line ->
                addJsonObject {
                    line.quantity?.let { put("quantity", it) }
                    line.unit?.let { put("unit", it) }
                    put("name", line.name)
                }
            }
        }
        putJsonArray("recipeInstructions") {
            recipe.instructions
                .map { markdownToPlainText(it).replace(Regex("\\s+"), " ").trim() }
                .filter { it.isNotEmpty() }
                .forEach { step ->
                    addJsonObject {
                        put("@type", "HowToStep")
                        put("text", step)
                    }
                }
        }

        putJsonObject("nutrition") {
            fun gramsPerServing(key: String, total: Double?) {
                val value = total?.takeIf { it.isFinite() && it >= 0.0 } ?: return
                put(key, "${(value / servings).roundToInt()} g")
            }
            put("@type", "NutritionInformation")
            put("calories", "${(recipe.calories.coerceAtLeast(0).toDouble() / servings).roundToInt()} kcal")
            gramsPerServing("proteinContent", recipe.protein)
            gramsPerServing("carbohydrateContent", recipe.carbs)
            gramsPerServing("fatContent", recipe.fat)
            gramsPerServing("fiberContent", recipe.fiber)
            gramsPerServing("sugarContent", recipe.sugar)
            put("openCookBasis", if (german) "pro Portion" else "per serving")
        }
        put("cookbook", "Pantrymon AI")
    }

    private class IngredientLine(val quantity: BigDecimal?, val unit: String?, val name: String)

    private fun ChefIngredientUsage.toLine(german: Boolean): IngredientLine {
        val amount = amount?.takeIf { it.isFinite() && it > 0.0 }
        val weight = grams?.takeIf { it.isFinite() && it > 0.0 }
        val label = name.trim()
        return when {
            amount != null -> IngredientLine(amount.clean(), unitLabel(unit, amount, german), label)
            weight != null -> IngredientLine(weight.clean(), "g", label)
            else -> IngredientLine(null, null, label)
        }
    }

    private fun Double.clean(): BigDecimal {
        val rounded = BigDecimal.valueOf(this).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        // stripTrailingZeros turns 200 into 2E+2.
        return if (rounded.scale() < 0) rounded.setScale(0) else rounded
    }

    private fun unitLabel(unit: String?, amount: Double, german: Boolean): String? {
        val one = amount <= 1.0
        return when (val normalized = PantryUnits.normalize(unit)) {
            null, "pcs" -> null
            "tbsp" -> if (german) "EL" else "tbsp"
            "tsp" -> if (german) "TL" else "tsp"
            "cans" -> if (german) (if (one) "Dose" else "Dosen") else (if (one) "can" else "cans")
            "pack" -> if (german) (if (one) "Packung" else "Packungen") else (if (one) "pack" else "packs")
            "bottle" -> if (german) (if (one) "Flasche" else "Flaschen") else (if (one) "bottle" else "bottles")
            "jar" -> if (german) (if (one) "Glas" else "Gläser") else (if (one) "jar" else "jars")
            "bunch" -> if (german) "Bund" else (if (one) "bunch" else "bunches")
            "cup" -> if (german) (if (one) "Tasse" else "Tassen") else (if (one) "cup" else "cups")
            else -> normalized
        }
    }
}
