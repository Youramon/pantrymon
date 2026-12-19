package com.youramon.pantrymon

import com.youramon.pantrymon.ai.AiToolCall
import com.youramon.pantrymon.ai.ChefProposalCollector
import com.youramon.pantrymon.ai.ChefTools
import com.youramon.pantrymon.model.ChefPantryProposal
import com.youramon.pantrymon.model.ChefShoppingProposal
import com.youramon.pantrymon.model.DailyNutritionSummary
import com.youramon.pantrymon.model.MealTypeHint
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.ShoppingItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class ChefToolsTest {

    private val fixedClock = Clock.fixed(Instant.parse("2026-05-01T10:00:00Z"), ZoneOffset.UTC)
    private val chickenId = UUID.fromString("11111111-1111-1111-1111-111111111111")

    private val pantry = listOf(
        PantryItem(
            id = chickenId,
            name = "Chicken Breast",
            quantity = 400.0,
            unit = "g",
            location = PantryLocation.FRIDGE,
            category = PantryCategory.PROTEIN,
            expiresOn = "2026-05-02"
        ),
        PantryItem(
            name = "Greek Yogurt",
            quantity = 500.0,
            unit = "g",
            location = PantryLocation.FRIDGE,
            category = PantryCategory.DAIRY,
            expiresOn = "2026-05-08"
        ),
        PantryItem(
            name = "Rolled Oats",
            quantity = 1.0,
            unit = "kg",
            location = PantryLocation.PANTRY,
            category = PantryCategory.GRAINS,
            expiresOn = null
        )
    )

    private val shopping = listOf(
        ShoppingItem(name = "Broccoli", quantity = 300.0, unit = "g", checked = false),
        ShoppingItem(name = "Olive Oil", quantity = 1.0, unit = "bottle", checked = true)
    )

    private val targets = NutritionProfile(
        customCalories = 2200,
        customProtein = 160,
        customCarbs = 220,
        customFat = 70,
        fiberGoalGrams = 30.0
    ).computeTargets()

    private val consumed = DailyNutritionSummary(
        dateIso = "2026-05-01",
        mealCount = 2,
        mealNames = listOf("Breakfast", "Lunch"),
        calories = 1400.0,
        protein = 95.0,
        carbs = 150.0,
        fat = 42.0,
        fiber = 18.0
    )

    @Test
    fun `tool definitions include all eight chef tools`() {
        val names = ChefTools.TOOL_DEFINITIONS.map { it.name }.toSet()
        assertEquals(
            setOf(
                "get_pantry_inventory",
                "get_shopping_list",
                "get_daily_nutrition_gaps",
                "get_meal_plan",
                "propose_meal_recipe",
                "propose_pantry_update",
                "propose_shopping_update",
                "propose_cooking_preferences"
            ),
            names
        )
    }

    @Test
    fun `get_pantry_inventory sorts by earliest expiry and respects location and days filters`() {
        val tools = ChefTools(pantry, shopping, targets, consumed, clock = fixedClock)

        val allRes = Json.parseToJsonElement(
            tools.execute(AiToolCall("1", "get_pantry_inventory", JsonObject(emptyMap())))
        ).jsonObject
        val allNames = allRes["items"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertEquals(listOf("Chicken Breast", "Greek Yogurt", "Rolled Oats"), allNames)

        val expiringFridgeRes = Json.parseToJsonElement(
            tools.execute(
                AiToolCall(
                    "2",
                    "get_pantry_inventory",
                    buildJsonObject {
                        put("location", "fridge")
                        put("expiring_within_days", 2)
                    }
                )
            )
        ).jsonObject
        val filteredNames = expiringFridgeRes["items"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertEquals(listOf("Chicken Breast"), filteredNames)
    }

    @Test
    fun `get_shopping_list and get_daily_nutrition_gaps report accurate counts and remaining macros`() {
        val tools = ChefTools(pantry, shopping, targets, consumed, clock = fixedClock)

        val shopRes = Json.parseToJsonElement(
            tools.execute(AiToolCall("1", "get_shopping_list", JsonObject(emptyMap())))
        ).jsonObject
        assertEquals(1, shopRes["unchecked_count"]!!.jsonPrimitive.int)
        assertEquals(1, shopRes["checked_count"]!!.jsonPrimitive.int)
        assertEquals("Broccoli", shopRes["unchecked_items"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)

        val gapRes = Json.parseToJsonElement(
            tools.execute(AiToolCall("2", "get_daily_nutrition_gaps", JsonObject(emptyMap())))
        ).jsonObject
        val calories = gapRes["macros"]!!.jsonObject["calories"]!!.jsonObject
        assertEquals(800, calories["remaining"]!!.jsonPrimitive.int)
        val protein = gapRes["macros"]!!.jsonObject["protein_g"]!!.jsonObject
        assertEquals(65, protein["remaining"]!!.jsonPrimitive.int)
    }

    @Test
    fun `propose_meal_recipe resolves pantry item IDs and deduplicates identical proposals`() {
        val collector = ChefProposalCollector()
        val tools = ChefTools(pantry, shopping, targets, consumed, collector = collector, clock = fixedClock)

        val args = buildJsonObject {
            put("name", "Garlic Chicken Rice")
            put("meal_type", "dinner")
            put("calories", 680)
            put("protein_g", 58.0)
            put("carbs_g", 65.0)
            put("fat_g", 18.0)
            put("prep_time_minutes", 20)
            putJsonArray("pantry_ingredients") {
                add(buildJsonObject {
                    put("name", "Chicken Breast")
                    put("amount", 250.0)
                    put("unit", "g")
                })
            }
            putJsonArray("missing_ingredients") {
                add(buildJsonObject {
                    put("name", "Jasmine Rice")
                    put("amount", 100.0)
                    put("unit", "g")
                })
            }
            putJsonArray("instructions") {
                add(JsonPrimitive("Sear chicken."))
                add(JsonPrimitive("Serve with rice."))
            }
        }

        val firstRes = Json.parseToJsonElement(
            tools.execute(AiToolCall("1", "propose_meal_recipe", args))
        ).jsonObject
        assertEquals("pending_user_action", firstRes["status"]!!.jsonPrimitive.content)

        // Duplicate call returns existing proposal instead of adding a second card.
        tools.execute(AiToolCall("2", "propose_meal_recipe", args))
        assertEquals(1, collector.mealProposals.size)

        val proposal = collector.mealProposals[0]
        assertEquals(MealTypeHint.DINNER, proposal.mealType)
        assertEquals(chickenId.toString(), proposal.pantryIngredients[0].pantryItemId)
        assertEquals(1, proposal.missingIngredients.size)
        assertNotNull(proposal.instructions.firstOrNull())
    }

    @Test
    fun `propose_pantry_update and propose_shopping_update enforce max proposal cap`() {
        val collector = ChefProposalCollector()
        val tools = ChefTools(pantry, shopping, targets, consumed, collector = collector, clock = fixedClock)

        val pantryRes = Json.parseToJsonElement(
            tools.execute(
                AiToolCall(
                    "1",
                    "propose_pantry_update",
                    buildJsonObject {
                        put("action", "remove")
                        putJsonArray("items") {
                            add(buildJsonObject {
                                put("name", "Chicken Breast")
                                put("quantity", 200)
                                put("unit", "g")
                            })
                        }
                    }
                )
            )
        ).jsonObject
        assertEquals("pending_user_confirmation", pantryRes["status"]!!.jsonPrimitive.content)
        assertEquals(ChefPantryProposal.Action.REMOVE, collector.pantryProposals[0].action)

        for (i in 1..4) {
            tools.execute(
                AiToolCall(
                    "s$i",
                    "propose_shopping_update",
                    buildJsonObject {
                        put("action", "add")
                        put("source_recipe_title", "Dinner #$i")
                        putJsonArray("items") {
                            add(buildJsonObject {
                                put("name", "Item $i")
                                put("quantity", 1)
                                put("unit", "pcs")
                            })
                        }
                    }
                )
            )
        }
        assertEquals(4, collector.shoppingProposals.size)
        assertEquals(ChefShoppingProposal.Action.ADD, collector.shoppingProposals[0].action)

        // 6th total proposal exceeds MAX_PROPOSALS (5) and returns an error field.
        val overflowRes = Json.parseToJsonElement(
            tools.execute(
                AiToolCall(
                    "s_overflow",
                    "propose_shopping_update",
                    buildJsonObject {
                        put("action", "add")
                        putJsonArray("items") {
                            add(buildJsonObject { put("name", "Overflow Garlic") })
                        }
                    }
                )
            )
        ).jsonObject
        assertTrue(overflowRes.containsKey("error"))
        assertFalse(collector.shoppingProposals.any { it.items.any { item -> item.name == "Overflow Garlic" } })
    }

    @Test
    fun `get_meal_plan resolves leftovers and honors date and include_cooked filters`() {
        val satDinner = com.youramon.pantrymon.model.MealPlanSlot(
            id = "2026-05-02_dinner",
            dateIso = "2026-05-02",
            slotType = com.youramon.pantrymon.model.MealSlotType.DINNER,
            servings = 2.0,
            cooked = true,
            meal = com.youramon.pantrymon.model.PlannedMeal(
                title = "Karotten-Suppe",
                summary = "Cremig.",
                calories = 480,
                protein = 22.0,
                carbs = 55.0,
                fat = 16.0,
                ingredients = listOf(
                    com.youramon.pantrymon.model.PlannedIngredient("Karotten", amount = 150.0, unit = "g")
                ),
                instructions = listOf("Kochen und pürieren.")
            )
        )
        val sunLunchLeftover = com.youramon.pantrymon.model.MealPlanSlot(
            id = "2026-05-03_lunch",
            dateIso = "2026-05-03",
            slotType = com.youramon.pantrymon.model.MealSlotType.LUNCH,
            mode = com.youramon.pantrymon.model.MealSlotMode.LEFTOVER,
            leftoverSourceSlotId = satDinner.id,
            cooked = false
        )
        val tools = ChefTools(
            pantryItems = pantry,
            shoppingItems = shopping,
            targets = targets,
            consumedToday = consumed,
            plannedSlots = listOf(satDinner, sunLunchLeftover),
            clock = fixedClock
        )

        val allRes = Json.parseToJsonElement(
            tools.execute(AiToolCall("m1", "get_meal_plan", JsonObject(emptyMap())))
        ).jsonObject
        assertEquals(2, allRes["slot_count"]!!.jsonPrimitive.int)
        val meals = allRes["meals"]!!.jsonArray
        assertEquals("Karotten (300 g)", meals[0].jsonObject["ingredients"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals("Karotten-Suppe", meals[1].jsonObject["title"]!!.jsonPrimitive.content)
        assertEquals("Karotten (150 g)", meals[1].jsonObject["ingredients"]!!.jsonArray[0].jsonPrimitive.content)

        val filteredDate = Json.parseToJsonElement(
            tools.execute(
                AiToolCall(
                    "m2",
                    "get_meal_plan",
                    buildJsonObject { put("date", "2026-05-03") }
                )
            )
        ).jsonObject
        assertEquals(1, filteredDate["slot_count"]!!.jsonPrimitive.int)
        assertEquals("2026-05-03", filteredDate["meals"]!!.jsonArray[0].jsonObject["date"]!!.jsonPrimitive.content)

        val onlyUncooked = Json.parseToJsonElement(
            tools.execute(
                AiToolCall(
                    "m3",
                    "get_meal_plan",
                    buildJsonObject { put("include_cooked", false) }
                )
            )
        ).jsonObject
        assertEquals(1, onlyUncooked["slot_count"]!!.jsonPrimitive.int)
        assertEquals("2026-05-03_lunch", onlyUncooked["meals"]!!.jsonArray[0].jsonObject["slot_id"]!!.jsonPrimitive.content)
    }

    @Test
    fun `ChefRecipeContext scales ingredients and formats prompt block`() {
        val slot = com.youramon.pantrymon.model.MealPlanSlot(
            id = "2026-05-02_dinner",
            dateIso = "2026-05-02",
            slotType = com.youramon.pantrymon.model.MealSlotType.DINNER,
            servings = 2.0
        )
        val meal = com.youramon.pantrymon.model.PlannedMeal(
            title = "Gemüsepfanne",
            summary = "Bunt und schnell.",
            prepTimeMinutes = 20,
            calories = 510,
            protein = 29.0,
            carbs = 52.0,
            fat = 18.0,
            fiber = 9.0,
            ingredients = listOf(
                com.youramon.pantrymon.model.PlannedIngredient("Karotten", amount = 100.0, unit = "g")
            ),
            instructions = listOf("Gemüse schneiden.", "Kurz anbraten.")
        )
        val ctx = com.youramon.pantrymon.model.ChefRecipeContext.fromPlannedSlot(slot, meal)
        assertEquals(listOf("Karotten (200 g)"), ctx.ingredients)
        val block = ctx.toPromptBlock()
        assertTrue(block.contains("Title: Gemüsepfanne"))
        assertTrue(block.contains("Planned slot: 2026-05-02, dinner"))
        assertTrue(block.contains("Macros per serving: 510 kcal, 29g protein, 52g carbs, 18g fat, 9g fiber"))
        assertTrue(block.contains("- Karotten (200 g)"))
        assertTrue(block.contains("1. Gemüse schneiden."))
        assertTrue(block.contains("2. Kurz anbraten."))
    }
}
