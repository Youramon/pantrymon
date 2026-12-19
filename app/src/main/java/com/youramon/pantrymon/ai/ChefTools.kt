package com.youramon.pantrymon.ai

import com.youramon.pantrymon.model.ChefIngredientUsage
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.model.ChefPantryProposal
import com.youramon.pantrymon.model.ChefPantryProposalItem
import com.youramon.pantrymon.model.ChefPreferenceProposal
import com.youramon.pantrymon.model.ChefShoppingProposal
import com.youramon.pantrymon.model.DailyActivitySummary
import com.youramon.pantrymon.model.DailyNutritionSummary
import com.youramon.pantrymon.model.DailyNutritionTargets
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotMode
import com.youramon.pantrymon.model.MealTypeHint
import com.youramon.pantrymon.model.NutritionGapSummary
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PantryUnits
import com.youramon.pantrymon.model.RecipeDetailLevel
import com.youramon.pantrymon.model.ShoppingItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.math.round
import kotlin.math.roundToInt

class ChefProposalCollector {
    val mealProposals = mutableListOf<ChefMealProposal>()
    val pantryProposals = mutableListOf<ChefPantryProposal>()
    val shoppingProposals = mutableListOf<ChefShoppingProposal>()
    val preferenceProposals = mutableListOf<ChefPreferenceProposal>()

    private val totalCount: Int
        get() = mealProposals.size + pantryProposals.size + shoppingProposals.size + preferenceProposals.size

    fun addMeal(candidate: ChefMealProposal): ChefMealProposal? {
        mealProposals.firstOrNull { it.suggestsSameChange(candidate) }?.let { return it }
        if (totalCount >= MAX_PROPOSALS) return null
        mealProposals += candidate
        return candidate
    }

    fun addPantry(candidate: ChefPantryProposal): ChefPantryProposal? {
        pantryProposals.firstOrNull { it.suggestsSameChange(candidate) }?.let { return it }
        if (totalCount >= MAX_PROPOSALS) return null
        pantryProposals += candidate
        return candidate
    }

    fun addShopping(candidate: ChefShoppingProposal): ChefShoppingProposal? {
        shoppingProposals.firstOrNull { it.suggestsSameChange(candidate) }?.let { return it }
        if (totalCount >= MAX_PROPOSALS) return null
        shoppingProposals += candidate
        return candidate
    }

    fun addPreference(candidate: ChefPreferenceProposal): ChefPreferenceProposal? {
        preferenceProposals.firstOrNull { it.suggestsSameChange(candidate) }?.let { return it }
        if (totalCount >= MAX_PROPOSALS) return null
        preferenceProposals += candidate
        return candidate
    }

    companion object {
        const val MAX_PROPOSALS = 5
    }
}

class ChefTools(
    private val pantryItems: List<PantryItem>,
    private val shoppingItems: List<ShoppingItem>,
    private val targets: DailyNutritionTargets,
    private val consumedToday: DailyNutritionSummary,
    private val collector: ChefProposalCollector = ChefProposalCollector(),
    private val activityToday: DailyActivitySummary = DailyActivitySummary(),
    private val maxPantryItemsForAi: Int? = null,
    private val plannedSlots: List<MealPlanSlot> = emptyList(),
    private val clock: Clock = Clock.systemDefaultZone()
) {
    val proposals: ChefProposalCollector get() = collector

    fun execute(call: AiToolCall): String = when (call.name) {
        "get_pantry_inventory" -> getPantryInventory(call.arguments)
        "get_shopping_list" -> getShoppingList()
        "get_daily_nutrition_gaps" -> getDailyNutritionGaps()
        "get_meal_plan" -> getMealPlan(call.arguments)
        "propose_meal_recipe" -> proposeMeal(call.arguments)
        "propose_pantry_update" -> proposePantry(call.arguments)
        "propose_shopping_update" -> proposeShopping(call.arguments)
        "propose_cooking_preferences" -> proposePreferences(call.arguments)
        else -> errorJson("Unknown tool: ${call.name}")
    }

    private fun getPantryInventory(args: JsonObject): String {
        val today = LocalDate.now(clock)
        val locationFilter = readString(args["location"])?.let(PantryLocation::fromWire)
        val maxDays = readInt(args["expiring_within_days"])?.coerceIn(0, 365)
        val requestedLimit = readInt(args["limit"])?.takeIf { it > 0 }
        val effectiveLimit = when {
            maxPantryItemsForAi != null && requestedLimit != null -> minOf(maxPantryItemsForAi, requestedLimit)
            maxPantryItemsForAi != null -> maxPantryItemsForAi
            requestedLimit != null -> requestedLimit
            else -> null
        }

        val sortedSequence = pantryItems
            .asSequence()
            .filter { item -> locationFilter == null || item.location == locationFilter }
            .filter { item ->
                maxDays == null || (item.daysUntilExpiry(today)?.let { it <= maxDays } == true)
            }
            .sortedWith(
                compareBy<PantryItem> { it.daysUntilExpiry(today) ?: Long.MAX_VALUE }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )
        val filtered = (if (effectiveLimit != null) sortedSequence.take(effectiveLimit) else sortedSequence).toList()

        return buildJsonObject {
            put("total_pantry_items", pantryItems.size)
            put("returned_count", filtered.size)
            maxPantryItemsForAi?.let { put("configured_max_items", it) }
            put("items", buildJsonArray {
                filtered.forEach { item ->
                    add(buildJsonObject {
                        put("id", item.id.toString())
                        put("name", item.name)
                        put("location", item.location.wireValue)
                        put("category", item.category.wireValue)
                        put("freshness", item.freshness(today).name.lowercase(Locale.ROOT))
                        item.quantity?.let { put("quantity", round1(it)) }
                        item.unit?.let { put("unit", it) }
                        item.expiresOn?.let { put("expires_on", it) }
                        item.daysUntilExpiry(today)?.let { put("days_until_expiry", it) }
                        item.notes?.let { put("notes", it) }
                        item.caloriesPer100g?.let { put("kcal_per_100g", round1(it)) }
                        item.proteinPer100g?.let { put("protein_per_100g", round1(it)) }
                    })
                }
            })
        }.toString()
    }

    private fun getShoppingList(): String {
        val unchecked = shoppingItems.filterNot { it.checked }
        val checked = shoppingItems.filter { it.checked }
        return buildJsonObject {
            put("unchecked_count", unchecked.size)
            put("checked_count", checked.size)
            put("unchecked_items", buildJsonArray {
                unchecked.forEach { item ->
                    add(buildJsonObject {
                        put("id", item.id.toString())
                        put("name", item.name)
                        item.quantity?.let { put("quantity", round1(it)) }
                        item.unit?.let { put("unit", it) }
                        put("category", item.category.wireValue)
                        item.sourceRecipeTitle?.let { put("for_recipe", it) }
                    })
                }
            })
        }.toString()
    }

    private fun getDailyNutritionGaps(): String {
        val gap = NutritionGapSummary(targets = targets, consumed = consumedToday)
        return buildJsonObject {
            put("date", consumedToday.dateIso.ifEmpty { LocalDate.now(clock).toString() })
            put("meals_logged", consumedToday.mealCount)
            putJsonArray("meal_names") {
                consumedToday.mealNames.forEach { add(JsonPrimitive(it)) }
            }
            if (activityToday.hasData) {
                putJsonObject("activity") {
                    activityToday.activeCalories?.let { put("active_kcal_burned", it.roundToInt()) }
                    put("extra_kcal_included_in_target", targets.activityBonusCalories)
                    putJsonArray("workouts") {
                        activityToday.exercises.forEach { add(JsonPrimitive("${it.name} ${it.minutes} min")) }
                    }
                }
            }
            putJsonObject("macros") {
                putJsonObject("calories") {
                    put("consumed", consumedToday.calories.roundToInt())
                    put("target", targets.calories)
                    put("remaining", gap.remainingCalories)
                }
                putJsonObject("protein_g") {
                    put("consumed", round1(consumedToday.protein))
                    put("target", targets.protein)
                    put("remaining", gap.remainingProtein)
                }
                putJsonObject("carbs_g") {
                    put("consumed", round1(consumedToday.carbs))
                    put("target", targets.carbs)
                    put("remaining", gap.remainingCarbs)
                }
                putJsonObject("fat_g") {
                    put("consumed", round1(consumedToday.fat))
                    put("target", targets.fat)
                    put("remaining", gap.remainingFat)
                }
            }
            putJsonObject("micronutrients") {
                putJsonObject("fiber_g") {
                    put("consumed", round1(consumedToday.fiber))
                    put("target", round1(targets.fiber))
                    put("remaining", round1(gap.remainingFiber))
                }
                if (consumedToday.sodiumMg > 0.0) {
                    putJsonObject("sodium_mg") {
                        put("consumed", round1(consumedToday.sodiumMg))
                        put("limit", round1(targets.sodiumLimitMg))
                    }
                }
                if (consumedToday.ironMg > 0.0) put("iron_mg_consumed", round1(consumedToday.ironMg))
                if (consumedToday.potassiumMg > 0.0) put("potassium_mg_consumed", round1(consumedToday.potassiumMg))
                if (consumedToday.calciumMg > 0.0) put("calcium_mg_consumed", round1(consumedToday.calciumMg))
                if (consumedToday.vitaminCMg > 0.0) put("vitamin_c_mg_consumed", round1(consumedToday.vitaminCMg))
            }
            putJsonArray("notable_shortfalls") {
                gap.notableShortfalls().forEach { add(JsonPrimitive(it)) }
            }
        }.toString()
    }

    private fun getMealPlan(args: JsonObject): String {
        val dateFilter = readString(args["date"])
        val includeCooked = (args["include_cooked"] as? JsonPrimitive)?.booleanOrNull ?: true
        val byId = plannedSlots.associateBy { it.id }

        val entries = plannedSlots
            .sortedWith(compareBy<MealPlanSlot> { it.dateIso }.thenBy { it.slotType.sortOrder })
            .mapNotNull { slot ->
                if (dateFilter != null && slot.dateIso != dateFilter) return@mapNotNull null
                if (!includeCooked && slot.cooked) return@mapNotNull null
                val meal = if (slot.mode == MealSlotMode.LEFTOVER) {
                    slot.leftoverSourceSlotId?.let { byId[it]?.meal }
                } else {
                    slot.meal
                } ?: return@mapNotNull null
                slot to meal
            }

        return buildJsonObject {
            put("slot_count", entries.size)
            put("meals", buildJsonArray {
                entries.forEach { (slot, meal) ->
                    val effectiveServings = if (slot.mode == MealSlotMode.LEFTOVER) 1.0 else slot.servings
                    add(buildJsonObject {
                        put("slot_id", slot.id)
                        put("date", slot.dateIso)
                        put("meal_type", slot.slotType.wireValue)
                        put("mode", slot.mode.wireValue)
                        put("servings", round1(effectiveServings))
                        put("cooked", slot.cooked)
                        put("title", meal.title)
                        if (meal.summary.isNotBlank()) put("summary", meal.summary)
                        put("calories", meal.calories)
                        put("protein_g", round1(meal.protein))
                        put("carbs_g", round1(meal.carbs))
                        put("fat_g", round1(meal.fat))
                        putJsonArray("ingredients") {
                            meal.ingredients.forEach { add(JsonPrimitive(it.formattedSummary(effectiveServings))) }
                        }
                        putJsonArray("instructions") {
                            meal.instructions.forEach { add(JsonPrimitive(it)) }
                        }
                    })
                }
            })
        }.toString()
    }

    private fun proposeMeal(args: JsonObject): String {
        val name = readString(args["name"])?.take(120)
            ?: return errorJson("name is required.")
        val calories = readDouble(args["calories"])?.takeIf { it in 0.0..10_000.0 }?.roundToInt()
            ?: return errorJson("calories is required.")
        val protein = readDouble(args["protein_g"])?.coerceIn(0.0, 1_000.0) ?: 0.0
        val carbs = readDouble(args["carbs_g"])?.coerceIn(0.0, 1_000.0) ?: 0.0
        val fat = readDouble(args["fat_g"])?.coerceIn(0.0, 1_000.0) ?: 0.0
        val servings = readDouble(args["servings"])?.coerceIn(0.1, 50.0) ?: 1.0
        val prepMinutes = readInt(args["prep_time_minutes"])?.coerceIn(1, 600)

        val steps = parseStringList(args["instructions"])
        if (steps.isEmpty()) return errorJson("instructions needs at least one step.")

        val pantryUsed = parseIngredientList(args["pantry_ingredients"], resolveIds = true)
        val missing = parseIngredientList(args["missing_ingredients"], resolveIds = false)
        if (pantryUsed.isEmpty() && missing.isEmpty()) {
            return errorJson("pantry_ingredients or missing_ingredients must list at least one ingredient.")
        }

        val proposal = ChefMealProposal(
            id = UUID.randomUUID().toString(),
            name = name,
            mealType = MealTypeHint.fromWire(readString(args["meal_type"])),
            servings = servings,
            prepTimeMinutes = prepMinutes,
            calories = calories,
            protein = round1(protein),
            carbs = round1(carbs),
            fat = round1(fat),
            fiber = readDouble(args["fiber_g"])?.takeIf { it >= 0.0 }?.let(::round1),
            sugar = readDouble(args["sugar_g"])?.takeIf { it >= 0.0 }?.let(::round1),
            saturatedFat = readDouble(args["saturated_fat_g"])?.takeIf { it >= 0.0 }?.let(::round1),
            sodium = readDouble(args["sodium_mg"])?.takeIf { it >= 0.0 }?.let(::round1),
            potassium = readDouble(args["potassium_mg"])?.takeIf { it >= 0.0 }?.let(::round1),
            iron = readDouble(args["iron_mg"])?.takeIf { it >= 0.0 }?.let(::round1),
            vitaminC = readDouble(args["vitamin_c_mg"])?.takeIf { it >= 0.0 }?.let(::round1),
            pantryIngredients = pantryUsed,
            missingIngredients = missing,
            instructions = steps,
            whyItFits = readString(args["why_it_fits"])
        )

        val stored = collector.addMeal(proposal)
            ?: return errorJson("Proposal limit (${ChefProposalCollector.MAX_PROPOSALS}) reached for this reply.")

        return buildJsonObject {
            put("proposal_id", stored.id)
            put("status", "pending_user_action")
            put("name", stored.name)
        }.toString()
    }

    private fun proposePantry(args: JsonObject): String {
        val actionRaw = readString(args["action"])?.lowercase(Locale.ROOT) ?: "add"
        val action = when (actionRaw) {
            "add" -> ChefPantryProposal.Action.ADD
            "remove" -> ChefPantryProposal.Action.REMOVE
            else -> return errorJson("action must be add or remove.")
        }
        val items = parseProposalItems(args["items"])
        if (items.isEmpty()) return errorJson("items must contain at least one entry.")

        val proposal = ChefPantryProposal(
            id = UUID.randomUUID().toString(),
            action = action,
            items = items
        )
        val stored = collector.addPantry(proposal)
            ?: return errorJson("Proposal limit reached for this reply.")

        return buildJsonObject {
            put("proposal_id", stored.id)
            put("status", "pending_user_confirmation")
            put("item_count", stored.items.size)
        }.toString()
    }

    private fun proposeShopping(args: JsonObject): String {
        val actionRaw = readString(args["action"])?.lowercase(Locale.ROOT) ?: "add"
        val action = when (actionRaw) {
            "add" -> ChefShoppingProposal.Action.ADD
            "remove" -> ChefShoppingProposal.Action.REMOVE
            else -> return errorJson("action must be add or remove.")
        }
        val items = parseProposalItems(args["items"])
        if (items.isEmpty()) return errorJson("items must contain at least one entry.")

        val proposal = ChefShoppingProposal(
            id = UUID.randomUUID().toString(),
            action = action,
            sourceRecipeTitle = readString(args["source_recipe_title"]),
            items = items
        )
        val stored = collector.addShopping(proposal)
            ?: return errorJson("Proposal limit reached for this reply.")

        return buildJsonObject {
            put("proposal_id", stored.id)
            put("status", "pending_user_confirmation")
            put("item_count", stored.items.size)
        }.toString()
    }

    private fun proposePreferences(args: JsonObject): String {
        val proposal = ChefPreferenceProposal(
            id = UUID.randomUUID().toString(),
            addCuisines = parseStringList(args["add_cuisines"]),
            addStyles = parseStringList(args["add_styles"]),
            addDislikes = parseStringList(args["add_dislikes"]),
            removeDislikes = parseStringList(args["remove_dislikes"]),
            recipeDetailLevel = readString(args["recipe_detail_level"])?.let(RecipeDetailLevel::fromWire),
            notes = readString(args["notes"])
        )
        val stored = collector.addPreference(proposal)
            ?: return errorJson("Proposal limit reached for this reply.")

        return buildJsonObject {
            put("proposal_id", stored.id)
            put("status", "pending_user_confirmation")
        }.toString()
    }

    private fun parseIngredientList(element: JsonElement?, resolveIds: Boolean): List<ChefIngredientUsage> {
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val ingName = readString(obj["name"]) ?: return@mapNotNull null
            val rawAmount = readDouble(obj["amount"])?.takeIf { it > 0.0 }
            val rawUnit = PantryUnits.normalize(readString(obj["unit"]))
            val rawGrams = readDouble(obj["grams"])?.takeIf { it > 0.0 }
            val altPieces = (readDouble(obj["pieces"]) ?: readDouble(obj["pcs"]))?.takeIf { it > 0.0 }
            val (amount, unit, grams) = if (altPieces != null && rawUnit in setOf("g", "kg")) {
                val massGrams = rawGrams ?: if (rawUnit == "kg") rawAmount?.times(1_000.0) else rawAmount
                Triple(altPieces, "pcs", massGrams)
            } else {
                Triple(rawAmount, rawUnit, rawGrams)
            }
            val explicitId = readString(obj["pantry_item_id"])
            val resolvedId = if (resolveIds) {
                explicitId ?: pantryItems.firstOrNull {
                    it.normalizedName() == PantryItem.normalizeIngredientName(ingName)
                }?.id?.toString()
            } else null

            ChefIngredientUsage(
                name = ingName,
                amount = amount,
                unit = unit,
                grams = grams,
                pantryItemId = resolvedId,
                calories = readInt(obj["calories"])?.coerceAtLeast(0) ?: 0,
                protein = readDouble(obj["protein_g"])?.coerceAtLeast(0.0) ?: 0.0,
                carbs = readDouble(obj["carbs_g"])?.coerceAtLeast(0.0) ?: 0.0,
                fat = readDouble(obj["fat_g"])?.coerceAtLeast(0.0) ?: 0.0
            )
        }
    }

    private fun parseProposalItems(element: JsonElement?): List<ChefPantryProposalItem> {
        val array = element as? JsonArray ?: return emptyList()
        val today = LocalDate.now(clock)
        return array.mapNotNull { entry ->
            when (entry) {
                is JsonPrimitive -> readString(entry)?.let { ChefPantryProposalItem(name = it) }
                is JsonObject -> {
                    val itemName = readString(entry["name"]) ?: return@mapNotNull null
                    val days = readInt(entry["expires_in_days"])?.toLong()?.takeIf { it in 1L..3_650L }
                    val expiresOn = readString(entry["expires_on"]) ?: days?.let {
                        today.plusDays(it).format(DateTimeFormatter.ISO_LOCAL_DATE)
                    }
                    ChefPantryProposalItem(
                        name = itemName,
                        quantity = readDouble(entry["quantity"])?.takeIf { it > 0.0 },
                        unit = PantryUnits.normalize(readString(entry["unit"])),
                        location = PantryLocation.fromWire(readString(entry["location"])),
                        category = PantryCategory.fromWire(readString(entry["category"])),
                        expiresOn = expiresOn,
                        notes = readString(entry["notes"])
                    )
                }
                else -> null
            }
        }
    }

    private fun parseStringList(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.mapNotNull { readString(it) }
        is JsonPrimitive -> readString(element)?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        else -> emptyList()
    }

    private fun readString(el: JsonElement?): String? {
        val p = el as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return p.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun readDouble(el: JsonElement?): Double? {
        val p = el as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return (p.doubleOrNull ?: p.contentOrNull?.trim()?.replace(',', '.')?.toDoubleOrNull())
            ?.takeIf { it.isFinite() }
    }

    private fun readInt(el: JsonElement?): Int? {
        val p = el as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return p.intOrNull ?: readDouble(p)?.roundToInt()
    }

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0

    private fun errorJson(msg: String): String =
        buildJsonObject { put("error", msg) }.toString()

    companion object {
        val TOOL_DEFINITIONS: List<AiToolDefinition> by lazy {
            listOf(
                AiToolDefinition(
                    name = "get_pantry_inventory",
                    description = "Fetch items stored in the user's local Pantry / Fridge / Freezer inventory (sorted soonest-to-expire first).",
                    parametersSchema = buildJsonObject {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("location") {
                                put("type", "string")
                                put("description", "Optional filter: fridge, freezer, or pantry")
                            }
                            putJsonObject("expiring_within_days") {
                                put("type", "integer")
                                put("description", "Optional max days until expiry")
                            }
                            putJsonObject("limit") {
                                put("type", "integer")
                                put("description", "Optional max items to return (defaults to all items unless limited in settings)")
                            }
                        }
                    }
                ),
                AiToolDefinition(
                    name = "get_shopping_list",
                    description = "Fetch items currently on the user's grocery shopping list.",
                    parametersSchema = buildJsonObject {
                        put("type", "object")
                        putJsonObject("properties") {}
                    }
                ),
                AiToolDefinition(
                    name = "get_daily_nutrition_gaps",
                    description = "Fetch today's consumed macros/micros and activity (from Health Connect) vs daily targets and remaining shortfalls.",
                    parametersSchema = buildJsonObject {
                        put("type", "object")
                        putJsonObject("properties") {}
                    }
                ),
                AiToolDefinition(
                    name = "get_meal_plan",
                    description = "Fetch planned meals from the user's current and next week meal planner (including ingredients, macros, and steps if generated).",
                    parametersSchema = buildJsonObject {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("date") {
                                put("type", "string")
                                put("description", "Optional ISO date filter (YYYY-MM-DD)")
                            }
                            putJsonObject("include_cooked") {
                                put("type", "boolean")
                                put("description", "Optional flag whether to include meals already marked cooked (defaults to true)")
                            }
                        }
                    }
                ),
                AiToolDefinition(
                    name = "propose_meal_recipe",
                    description = "Propose a recipe tailored to pantry inventory, nutrition gaps, and preferences. Shows a recipe card with actions to add missing items to shopping list and send cooked meal to Fud AI.",
                    parametersSchema = buildJsonObject {
                        put("type", "object")
                        val ingSchema = buildJsonObject {
                            put("type", "object")
                            putJsonObject("properties") {
                                putJsonObject("name") { put("type", "string") }
                                putJsonObject("amount") { put("type", "number") }
                                putJsonObject("unit") { put("type", "string") }
                                putJsonObject("grams") { put("type", "number") }
                                putJsonObject("pantry_item_id") { put("type", "string") }
                            }
                            putJsonArray("required") { add(JsonPrimitive("name")) }
                        }
                        putJsonObject("properties") {
                            putJsonObject("name") { put("type", "string") }
                            putJsonObject("meal_type") {
                                put("type", "string")
                                put("description", "breakfast, lunch, dinner, snack, or other")
                            }
                            putJsonObject("servings") { put("type", "number") }
                            putJsonObject("prep_time_minutes") { put("type", "integer") }
                            putJsonObject("calories") {
                                put("type", "integer")
                                put("description", "Total for all servings, like the macros and ingredient amounts")
                            }
                            putJsonObject("protein_g") { put("type", "number") }
                            putJsonObject("carbs_g") { put("type", "number") }
                            putJsonObject("fat_g") { put("type", "number") }
                            putJsonObject("fiber_g") { put("type", "number") }
                            putJsonObject("sodium_mg") { put("type", "number") }
                            putJsonObject("pantry_ingredients") {
                                put("type", "array")
                                put("description", "Ingredients from the user's pantry. Match each item's unit from get_pantry_inventory (e.g. amount: 2, unit: 'pcs', optional grams: 180) so pantry deduction matches cleanly.")
                                put("items", ingSchema)
                            }
                            putJsonObject("missing_ingredients") {
                                put("type", "array")
                                put("items", ingSchema)
                            }
                            putJsonObject("instructions") {
                                put("type", "array")
                                putJsonObject("items") { put("type", "string") }
                            }
                            putJsonObject("why_it_fits") { put("type", "string") }
                        }
                        putJsonArray("required") {
                            listOf("name", "calories", "protein_g", "carbs_g", "fat_g", "pantry_ingredients", "instructions")
                                .forEach { add(JsonPrimitive(it)) }
                        }
                    }
                ),
                AiToolDefinition(
                    name = "propose_pantry_update",
                    description = "Propose adding or removing items in the user's pantry inventory (user confirms on card). For action='remove', inspect get_pantry_inventory first, match existing item names and units cleanly, and omit quantity to delete an item completely.",
                    parametersSchema = itemListSchema(includeRecipeTitle = false)
                ),
                AiToolDefinition(
                    name = "propose_shopping_update",
                    description = "Propose adding or removing items on the user's grocery shopping list (user confirms on card).",
                    parametersSchema = itemListSchema(includeRecipeTitle = true)
                ),
                AiToolDefinition(
                    name = "propose_cooking_preferences",
                    description = "Propose updating persistent cooking preferences (cuisines, styles, dislikes, detail level, notes).",
                    parametersSchema = buildJsonObject {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("add_cuisines") {
                                put("type", "array")
                                putJsonObject("items") { put("type", "string") }
                            }
                            putJsonObject("add_styles") {
                                put("type", "array")
                                putJsonObject("items") { put("type", "string") }
                            }
                            putJsonObject("add_dislikes") {
                                put("type", "array")
                                putJsonObject("items") { put("type", "string") }
                            }
                            putJsonObject("remove_dislikes") {
                                put("type", "array")
                                putJsonObject("items") { put("type", "string") }
                            }
                            putJsonObject("recipe_detail_level") {
                                put("type", "string")
                                put("description", "brief, standard, or detailed")
                            }
                            putJsonObject("notes") { put("type", "string") }
                        }
                    }
                )
            )
        }

        private fun itemListSchema(includeRecipeTitle: Boolean): JsonObject = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("action") {
                    put("type", "string")
                    put("description", "add or remove")
                }
                if (includeRecipeTitle) {
                    putJsonObject("source_recipe_title") {
                        put("type", "string")
                        put("description", "Optional recipe name these groceries are for")
                    }
                }
                putJsonObject("items") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("name") { put("type", "string") }
                            putJsonObject("quantity") { put("type", "number") }
                            putJsonObject("unit") { put("type", "string") }
                            putJsonObject("location") { put("type", "string") }
                            putJsonObject("category") { put("type", "string") }
                            putJsonObject("expires_in_days") { put("type", "integer") }
                            putJsonObject("expires_on") { put("type", "string") }
                            putJsonObject("notes") { put("type", "string") }
                        }
                        putJsonArray("required") { add(JsonPrimitive("name")) }
                    }
                }
            }
            putJsonArray("required") {
                add(JsonPrimitive("action"))
                add(JsonPrimitive("items"))
            }
        }
    }
}
