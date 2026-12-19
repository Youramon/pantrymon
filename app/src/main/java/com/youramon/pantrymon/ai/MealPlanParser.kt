package com.youramon.pantrymon.ai

import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.DailyNutritionTargets
import com.youramon.pantrymon.model.KitchenEquipment
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotMode
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PantryUnits
import com.youramon.pantrymon.model.PlannedIngredient
import com.youramon.pantrymon.model.PlannedMeal
import com.youramon.pantrymon.model.RecipeDetailLevel
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlin.math.round
import kotlin.math.roundToInt

object MealPlanParser {

    /** LLMs like to leave a trailing comma behind; everything else stays strict. */
    @OptIn(ExperimentalSerializationApi::class)
    private val lenientJson = Json { allowTrailingComma = true }
    private val thinkBlock = Regex("<think>.*?</think>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    fun buildWeekPlanPrompt(
        slotsToGenerate: List<MealPlanSlot>,
        alreadyPlannedSlots: List<MealPlanSlot>,
        pantryItems: List<PantryItem>,
        targets: DailyNutritionTargets,
        preferences: CookingPreferences,
        allergens: List<String>,
        today: LocalDate = LocalDate.now(),
        todayActivityNote: String? = null,
        languageGerman: Boolean = Locale.getDefault().language.equals("de", ignoreCase = true),
        recentDishes: List<String> = emptyList(),
        depletedPantryNames: List<String> = emptyList(),
        reservedPantryUsage: Map<UUID, String> = emptyMap()
    ): String {
        val locale = if (languageGerman) Locale.GERMAN else Locale.ENGLISH
        val langName = if (languageGerman) "German" else "English"
        val sortedPantry = preferences.selectPantryItemsForAi(pantryItems, today)

        return buildString {
            appendLine("You are Pantrymon AI Meal Planner. Plan meals for the requested slots.")
            appendLine("Language: Write all dish titles, summaries, and ingredient names in $langName.")
            appendLine("Today's date: ${today.format(DateTimeFormatter.ISO_LOCAL_DATE)}")
            appendLine()
            appendLine("IMPORTANT (Compact Mode - Variante 1):")
            appendLine("- Generate ONLY dish title, 1-sentence summary, prep_time_minutes, macros PER 1 SERVING, and exact ingredients PER 1 SERVING.")
            appendLine("- Do NOT include cooking steps or an instructions field (steps are fetched lazily later when cooking).")
            appendLine("- Treat quantities in Available Pantry Inventory as a FINITE remaining stock budget (already minus earlier planned meals). Remember each slot consumes ingredient_amount × servings.")
            appendLine("- Prioritize soonest-expiring pantry items on the EARLIEST target slots first. Once earlier slot(s) use up a pantry item's available quantity, treat its remaining pantry stock as 0 and do NOT reuse it in later slots as an available/expiring pantry ingredient. Only split an item across multiple slots if its remaining quantity is genuinely large enough for all of them.")
            appendLine("- When using a pantry item, use the EXACT unit listed in Available Pantry Inventory (e.g. \"pcs\", \"cans\", \"pack\", \"g\", \"ml\") in \"amount\"+\"unit\"; if using \"pcs\", you may also add \"grams\" (e.g. {\"name\":\"Karotten\",\"amount\":2,\"unit\":\"pcs\",\"grams\":180}).")
            appendLine("- Avoid duplicate dishes across the week unless explicitly requested.")
            appendLine()
            appendDailyTargetsAndPrefs(this, targets, preferences, allergens, recentDishes)
            todayActivityNote?.let {
                appendLine("## Activity Today (${today.format(DateTimeFormatter.ISO_LOCAL_DATE)} only, other days keep the normal target)")
                appendLine("- $it")
                appendLine()
            }
            appendPantrySection(
                sb = this,
                sortedPantry = sortedPantry,
                totalPantryCount = pantryItems.size,
                today = today,
                depletedPantryNames = depletedPantryNames,
                reservedPantryUsage = reservedPantryUsage
            )

            if (alreadyPlannedSlots.isNotEmpty()) {
                appendLine("## Already Planned in This Week (balance macros and avoid repeating dishes; their ingredients are ALREADY deducted from Available Pantry Inventory below)")
                alreadyPlannedSlots.forEach { slot ->
                    val meal = slot.meal ?: return@forEach
                    val dayName = formattedDayLabel(slot.dateIso, locale)
                    appendLine("- $dayName ${slot.slotType.wireValue} (${slot.servings}x): \"${meal.title}\" (~${meal.calories} kcal, ${meal.protein.roundToInt()}g P per serving)")
                }
                appendLine()
            }

            appendLine("## Target Slots to Generate (${slotsToGenerate.size})")
            slotsToGenerate.forEach { slot ->
                val dayName = formattedDayLabel(slot.dateIso, locale)
                val modeDesc = if (slot.mode == MealSlotMode.FIXED_RECIPE) {
                    "FIXED DISH REQUEST (user picked this dish; provide accurate ingredients & macros)"
                } else {
                    "AI GENERATE"
                }
                append("- slot_id=\"${slot.id}\" | $dayName | ${slot.slotType.wireValue} | servings=${slot.servings} | $modeDesc")
                slot.userPrompt?.trim()?.takeIf { it.isNotEmpty() }?.let { hint ->
                    append(" | note=\"$hint\"")
                }
                appendLine()
            }
            appendLine()
            appendLine("Respond ONLY with valid JSON matching this exact structure:")
            appendLine(
                """{"meals":[{"slot_id":"${slotsToGenerate.first().id}","title":"Dish Name","summary":"One-sentence description.","prep_time_minutes":20,"calories":620,"protein_g":45,"carbs_g":58,"fat_g":20,"fiber_g":9,"ingredients":[{"name":"Chicken breast","amount":180,"unit":"g","category":"protein","target_location":"fridge"}]}]}"""
            )
            appendLine("Rules:")
            appendLine("- Generate one object per requested slot_id.")
            appendLine("- All calories, macros, and ingredient amounts MUST be for 1 serving (even if servings > 1).")
            appendLine("- unit must be one of: \"g\",\"kg\",\"ml\",\"l\",\"pcs\",\"cans\",\"pack\",\"bottle\",\"jar\",\"bunch\",\"tbsp\",\"tsp\",\"cup\",\"oz\",\"lb\" or null.")
            appendLine("- category: \"produce\",\"protein\",\"dairy\",\"grains\",\"canned_dry\",\"spices_condiments\",\"beverages\",\"snacks\", or \"other\".")
            appendLine("- target_location: \"fridge\",\"freezer\", or \"pantry\".")
        }.trim()
    }

    fun buildSingleSlotRerollPrompt(
        targetSlot: MealPlanSlot,
        extraHint: String?,
        sameDayOtherSlots: List<MealPlanSlot>,
        weekMealTitles: List<String>,
        pantryItems: List<PantryItem>,
        targets: DailyNutritionTargets,
        preferences: CookingPreferences,
        allergens: List<String>,
        today: LocalDate = LocalDate.now(),
        todayActivityNote: String? = null,
        languageGerman: Boolean = Locale.getDefault().language.equals("de", ignoreCase = true),
        recentDishes: List<String> = emptyList(),
        depletedPantryNames: List<String> = emptyList(),
        reservedPantryUsage: Map<UUID, String> = emptyMap()
    ): String {
        val locale = if (languageGerman) Locale.GERMAN else Locale.ENGLISH
        val langName = if (languageGerman) "German" else "English"
        val sortedPantry = preferences.selectPantryItemsForAi(pantryItems, today)
        val combinedHint = listOfNotNull(
            targetSlot.userPrompt?.trim()?.takeIf { it.isNotEmpty() },
            extraHint?.trim()?.takeIf { it.isNotEmpty() }
        ).joinToString("; ")

        return buildString {
            appendLine("You are Pantrymon AI Meal Planner. Suggest ONE fresh alternative meal for this single slot.")
            appendLine("Language: Write title, summary, and ingredient names in $langName.")
            appendLine("IMPORTANT: Omit step-by-step cooking instructions (compact Variante 1 format). All amounts & macros MUST be per 1 serving.")
            appendLine("- Available Pantry Inventory below ALREADY excludes quantities reserved by other planned meals — do NOT assume depleted items are still left in the pantry.")
            appendLine("- Match each pantry item's unit from Available Pantry Inventory (e.g. amount+unit in \"pcs\" with optional \"grams\") so stock tracks accurately.")
            appendLine()
            appendDailyTargetsAndPrefs(this, targets, preferences, allergens, recentDishes)
            todayActivityNote?.let {
                appendLine("## Activity Today (${today.format(DateTimeFormatter.ISO_LOCAL_DATE)} only, other days keep the normal target)")
                appendLine("- $it")
                appendLine()
            }
            appendPantrySection(
                sb = this,
                sortedPantry = sortedPantry,
                totalPantryCount = pantryItems.size,
                today = today,
                depletedPantryNames = depletedPantryNames,
                reservedPantryUsage = reservedPantryUsage
            )

            if (sameDayOtherSlots.isNotEmpty()) {
                appendLine("## Other Meals on ${formattedDayLabel(targetSlot.dateIso, locale)}")
                sameDayOtherSlots.forEach { other ->
                    val m = other.meal
                    if (m != null) {
                        appendLine("- ${other.slotType.wireValue}: \"${m.title}\" (${m.calories} kcal, ${m.protein.roundToInt()}g P)")
                    }
                }
                appendLine()
            }

            if (weekMealTitles.isNotEmpty()) {
                appendLine("## Exclude These Dishes (do NOT repeat)")
                appendLine(weekMealTitles.distinct().joinToString(", "))
                appendLine()
            }

            appendLine("## Target Slot")
            append("- slot_id=\"${targetSlot.id}\" | ${formattedDayLabel(targetSlot.dateIso, locale)} | ${targetSlot.slotType.wireValue} | servings=${targetSlot.servings}")
            if (combinedHint.isNotEmpty()) {
                append(" | user_hint=\"$combinedHint\"")
            }
            appendLine()
            appendLine()
            appendLine("Respond ONLY with valid JSON:")
            appendLine(
                """{"meals":[{"slot_id":"${targetSlot.id}","title":"Alternative Dish","summary":"One-sentence description.","prep_time_minutes":20,"calories":600,"protein_g":42,"carbs_g":55,"fat_g":18,"fiber_g":8,"ingredients":[{"name":"Ingredient","amount":150,"unit":"g","category":"protein","target_location":"fridge"}]}]}"""
            )
        }.trim()
    }

    fun buildDetailedInstructionsPrompt(
        meal: PlannedMeal,
        servings: Double,
        detailLevel: RecipeDetailLevel,
        kitchenEquipment: KitchenEquipment = KitchenEquipment(),
        languageGerman: Boolean = Locale.getDefault().language.equals("de", ignoreCase = true)
    ): String {
        val langName = if (languageGerman) "German" else "English"
        val effectiveServings = servings.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        val ingredientsText = if (meal.ingredients.isEmpty()) {
            "(standard ingredients for ${meal.title})"
        } else {
            meal.ingredients.joinToString("\n") { "- ${it.formattedSummary(effectiveServings)}" }
        }

        return buildString {
            appendLine("Write clear cooking steps for the following planned dish in $langName.")
            appendLine("Detail requirement: ${detailLevel.aiInstruction}")
            appendLine()
            appendLine("Dish: ${meal.title}")
            if (meal.summary.isNotBlank()) {
                appendLine("Summary: ${meal.summary}")
            }
            appendLine("Servings: ${formatServings(effectiveServings)}")
            meal.prepTimeMinutes?.let { appendLine("Target prep time: $it min") }
            appendLine("Ingredients:")
            appendLine(ingredientsText)
            kitchenEquipment.promptSummary()?.let { summary ->
                appendLine()
                appendLine("Kitchen equipment:")
                appendLine(summary)
            }
            appendLine()
            appendLine("Respond ONLY with valid JSON:")
            appendLine("""{"instructions":["Step 1...","Step 2..."]}""")
        }.trim()
    }

    fun parsePlannedMeals(raw: String): Map<String, PlannedMeal> {
        val cleaned = stripMarkdownFences(raw)
        val root = runCatching { lenientJson.parseToJsonElement(cleaned) }.getOrNull()
            ?: extractEmbeddedJson(cleaned)
            ?: salvageCompleteMeals(cleaned)
            ?: throw AiError.InvalidResponse

        val array = when (root) {
            is JsonArray -> root
            is JsonObject -> when {
                root["meals"] is JsonArray -> root["meals"] as JsonArray
                root["slots"] is JsonArray -> root["slots"] as JsonArray
                root["title"] != null -> JsonArray(listOf(root))
                else -> throw AiError.InvalidResponse
            }
            else -> throw AiError.InvalidResponse
        }

        val result = linkedMapOf<String, PlannedMeal>()
        array.forEachIndexed { index, element ->
            val obj = element as? JsonObject ?: return@forEachIndexed
            val title = (readString(obj["title"]) ?: readString(obj["name"]))?.trim()?.take(120)
                ?: return@forEachIndexed
            val slotId = readString(obj["slot_id"]) ?: readString(obj["id"]) ?: "slot_$index"
            val summary = readString(obj["summary"]) ?: readString(obj["why_it_fits"]) ?: ""
            val prepTime = readNumber(obj["prep_time_minutes"])?.roundToInt()?.takeIf { it in 1..600 }
            val calories = readNumber(obj["calories"])?.roundToInt()?.coerceIn(0, 10_000) ?: 0
            val protein = readNumber(obj["protein_g"]) ?: readNumber(obj["protein"]) ?: 0.0
            val carbs = readNumber(obj["carbs_g"]) ?: readNumber(obj["carbs"]) ?: 0.0
            val fat = readNumber(obj["fat_g"]) ?: readNumber(obj["fat"]) ?: 0.0
            val fiber = (readNumber(obj["fiber_g"]) ?: readNumber(obj["fiber"]))?.takeIf { it >= 0.0 }

            val ingredients = parseIngredientArray(obj["ingredients"])
            result[slotId] = PlannedMeal(
                title = title,
                summary = summary,
                prepTimeMinutes = prepTime,
                calories = calories,
                protein = round1(protein.coerceAtLeast(0.0)),
                carbs = round1(carbs.coerceAtLeast(0.0)),
                fat = round1(fat.coerceAtLeast(0.0)),
                fiber = fiber?.let(::round1),
                ingredients = ingredients,
                instructions = emptyList()
            )
        }

        if (result.isEmpty()) throw AiError.InvalidResponse
        return result
    }

    /**
     * Maps parsed meals onto the requested slots. Models occasionally alter the slot_id (case, spaces,
     * extra text) or drop it; a meal is never put into a slot that clearly belongs to another one.
     */
    fun assignToSlots(
        parsed: Map<String, PlannedMeal>,
        slots: List<MealPlanSlot>
    ): Map<String, PlannedMeal> {
        val assigned = linkedMapOf<String, PlannedMeal>()
        for (slot in slots) {
            val meal = parsed[slot.id]
                ?: parsed.entries.firstOrNull { it.key.trim().equals(slot.id, ignoreCase = true) }?.value
                ?: parsed.entries.firstOrNull { (key, _) ->
                    key.contains(slot.dateIso) && key.contains(slot.slotType.wireValue, ignoreCase = true)
                }?.value
            if (meal != null) assigned[slot.id] = meal
        }
        if (assigned.isEmpty() && (parsed.size == slots.size || slots.size == 1)) {
            slots.zip(parsed.values).forEach { (slot, meal) -> assigned[slot.id] = meal }
        }
        return assigned
    }

    fun parseInstructions(raw: String): List<String> {
        val cleaned = stripMarkdownFences(raw)
        val root = runCatching { lenientJson.parseToJsonElement(cleaned) }.getOrNull()
            ?: extractEmbeddedJson(cleaned)

        val jsonSteps = when (root) {
            is JsonArray -> root.mapNotNull(::readString)
            is JsonObject -> {
                val arr = (root["instructions"] as? JsonArray) ?: (root["steps"] as? JsonArray)
                arr?.mapNotNull(::readString).orEmpty()
            }
            else -> emptyList()
        }.map { it.trim() }.filter { it.isNotEmpty() }

        if (jsonSteps.isNotEmpty()) return jsonSteps

        // Plain text fallback: split numbered / bulleted lines if model ignored json mode
        val fallbackLines = cleaned
            .lineSequence()
            .map { line ->
                line.trim()
                    .replace(Regex("^\\d+[.)]\\s*"), "")
                    .replace(Regex("^[-*•]\\s*"), "")
                    .trim()
            }
            .filter { it.length >= 4 && !it.startsWith("{") && !it.startsWith("}") }
            .toList()

        if (fallbackLines.isEmpty()) throw AiError.InvalidResponse
        return fallbackLines
    }

    private fun parseIngredientArray(element: JsonElement?): List<PlannedIngredient> {
        val arr = element as? JsonArray ?: return emptyList()
        return arr.mapNotNull { entry ->
            val obj = entry as? JsonObject ?: return@mapNotNull null
            val name = readString(obj["name"])?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val rawAmount = (readNumber(obj["amount"]) ?: readNumber(obj["quantity"]))?.takeIf { it > 0.0 }
            val rawUnit = PantryUnits.normalize(readString(obj["unit"]))
            val rawGrams = readNumber(obj["grams"])?.takeIf { it > 0.0 }
            val altPieces = (readNumber(obj["pieces"]) ?: readNumber(obj["pcs"]))?.takeIf { it > 0.0 }
            val (amount, unit, grams) = if (altPieces != null && rawUnit in setOf("g", "kg")) {
                val massGrams = rawGrams ?: if (rawUnit == "kg") rawAmount?.times(1_000.0) else rawAmount
                Triple(altPieces, "pcs", massGrams)
            } else {
                Triple(rawAmount, rawUnit, rawGrams)
            }
            val category = PantryCategory.fromWire(readString(obj["category"]))
            val targetLoc = PantryLocation.fromWire(
                readString(obj["target_location"]) ?: readString(obj["location"])
            )
            PlannedIngredient(
                name = name,
                amount = amount?.let(::round2),
                unit = unit,
                grams = grams?.let(::round2),
                category = category,
                targetLocation = targetLoc
            )
        }
    }

    private fun appendDailyTargetsAndPrefs(
        sb: StringBuilder,
        targets: DailyNutritionTargets,
        preferences: CookingPreferences,
        allergens: List<String>,
        recentDishes: List<String> = emptyList()
    ) {
        sb.appendLine("## Daily Nutrition Targets")
        sb.appendLine("- Target per full day: ~${targets.calories} kcal, ${targets.protein}g protein, ${targets.carbs}g carbs, ${targets.fat}g fat, ${targets.fiber.roundToInt()}g fiber")
        if (preferences.preferredCuisines.isNotEmpty()) {
            sb.appendLine("- Preferred cuisines: ${preferences.preferredCuisines.joinToString(", ")}")
        }
        if (preferences.flavorAndStyleTags.isNotEmpty()) {
            sb.appendLine("- Styles: ${preferences.flavorAndStyleTags.joinToString(", ")}")
        }
        if (preferences.dislikedIngredients.isNotEmpty()) {
            sb.appendLine("- Disliked ingredients (avoid): ${preferences.dislikedIngredients.joinToString(", ")}")
        }
        if (allergens.isNotEmpty()) {
            sb.appendLine("- Allergens (STRICTLY AVOID): ${allergens.joinToString(", ")}")
        }
        if (preferences.defaultServings > 1) {
            sb.appendLine("- Household usually cooks for ${preferences.defaultServings} people.")
        }
        if (preferences.includeEatingOut) {
            sb.appendLine("- Eating out allowed: for at most one or two slots per week where it fits, the dish may be an eating-out option (doner, falafel/jufka, chicken wrap, burger, etc.) instead of a home-cooked meal; give a rough kcal/macro estimate and a short ingredients list of its main components.")
        }
        if (preferences.pantryOnlyMode) {
            sb.appendLine("- Pantry-only mode (STRICT): ONLY plan dishes using ingredients already listed in the Available Pantry Inventory below (plus basic water/salt/pepper). Do NOT include any new ingredients that need to be bought. Give HIGHEST priority to items expiring soon and do NOT exceed the listed remaining stock quantities.")
        } else {
            sb.appendLine("- Ingredient priority: Prefer ingredients already in the Available Pantry Inventory below — giving HIGHEST priority to items expiring soon — while new ingredients may be added when helpful for variety or nutrition targets.")
        }
        if (preferences.varietyPreference) {
            recentDishesPromptLine(recentDishes)?.let { sb.appendLine(it) }
        }
        if (preferences.notes.isNotBlank()) {
            sb.appendLine("- Kitchen notes: ${preferences.notes}")
        }
        preferences.kitchenEquipment.promptSummary()?.let { summary ->
            sb.appendLine()
            sb.appendLine("## Kitchen Equipment")
            sb.appendLine(summary)
        }
        sb.appendLine()
    }

    private fun appendPantrySection(
        sb: StringBuilder,
        sortedPantry: List<PantryItem>,
        totalPantryCount: Int,
        today: LocalDate,
        depletedPantryNames: List<String> = emptyList(),
        reservedPantryUsage: Map<UUID, String> = emptyMap()
    ) {
        val header = if (sortedPantry.size < totalPantryCount) {
            "## Available Pantry Inventory (top ${sortedPantry.size} of $totalPantryCount soonest-expiring items)"
        } else {
            "## Available Pantry Inventory (${sortedPantry.size} shown)"
        }
        sb.appendLine(header)
        if (sortedPantry.isEmpty()) {
            sb.appendLine("- (Pantry is currently empty)")
        } else {
            sortedPantry.forEach { item ->
                val qty = item.formattedQuantity()?.let { " ($it)" }.orEmpty()
                val days = item.daysUntilExpiry(today)
                val exp = when {
                    days == null -> ""
                    days < 0 -> " [EXPIRED]"
                    days <= 5 -> " [expires in ${days}d]"
                    else -> ""
                }
                val reserved = reservedPantryUsage[item.id]
                    ?.let { " [already used in planned meals: $it]" }
                    .orEmpty()
                sb.appendLine("- ${item.name}$qty [${item.location.wireValue}]$exp$reserved")
            }
        }
        if (depletedPantryNames.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("## Already Depleted by Earlier Planned Meals (0 left in pantry — do NOT reuse as pantry stock)")
            sb.appendLine("- ${depletedPantryNames.joinToString(", ")}")
        }
        sb.appendLine()
    }

    private fun formattedDayLabel(dateIso: String, locale: Locale): String = runCatching {
        val date = LocalDate.parse(dateIso, DateTimeFormatter.ISO_LOCAL_DATE)
        val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
        "$weekday ($dateIso)"
    }.getOrDefault(dateIso)

    private fun formatServings(servings: Double): String =
        if (kotlin.math.abs(servings - servings.roundToInt()) < 0.01) {
            servings.roundToInt().toString()
        } else {
            String.format(Locale.US, "%.1f", servings)
        }

    private fun extractEmbeddedJson(cleaned: String): JsonElement? {
        val objStart = cleaned.indexOf('{')
        val objEnd = cleaned.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) {
            runCatching { lenientJson.parseToJsonElement(cleaned.substring(objStart, objEnd + 1)) }.getOrNull()?.let {
                return it
            }
        }
        val arrStart = cleaned.indexOf('[')
        val arrEnd = cleaned.lastIndexOf(']')
        if (arrStart >= 0 && arrEnd > arrStart) {
            runCatching { lenientJson.parseToJsonElement(cleaned.substring(arrStart, arrEnd + 1)) }.getOrNull()?.let {
                return it
            }
        }
        return null
    }

    /** A reply cut off by a token limit still contains complete meals: keep those instead of none. */
    private fun salvageCompleteMeals(text: String): JsonArray? {
        val listStart = text.indexOf('[', text.indexOf("\"meals\"").coerceAtLeast(0))
        if (listStart < 0) return null
        val found = mutableListOf<JsonElement>()
        var depth = 0
        var objectStart = -1
        var inString = false
        var escaped = false
        for (i in listStart + 1 until text.length) {
            val c = text[i]
            when {
                escaped -> escaped = false
                inString -> if (c == '\\') escaped = true else if (c == '"') inString = false
                c == '"' -> inString = true
                c == '{' -> if (depth++ == 0) objectStart = i
                c == '}' && depth > 0 -> if (--depth == 0) {
                    runCatching { lenientJson.parseToJsonElement(text.substring(objectStart, i + 1)) }
                        .getOrNull()?.let(found::add)
                }
            }
        }
        return found.takeIf { it.isNotEmpty() }?.let(::JsonArray)
    }

    private fun stripMarkdownFences(raw: String): String {
        val trimmed = raw.replace(thinkBlock, "").trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline < 0) return trimmed.trim('`').trim()
        val body = trimmed.substring(firstNewline + 1)
        val closing = body.lastIndexOf("```")
        return (if (closing >= 0) body.substring(0, closing) else body).trim()
    }

    private fun readString(el: JsonElement?): String? {
        val p = el as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return p.content.takeIf { it.isNotBlank() && it != "null" }
    }

    private fun readNumber(el: JsonElement?): Double? {
        val p = el as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return p.content.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0
    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
