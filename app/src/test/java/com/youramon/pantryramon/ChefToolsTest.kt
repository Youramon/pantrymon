package com.youramon.pantryramon

import com.youramon.pantryramon.ai.AiToolCall
import com.youramon.pantryramon.ai.ChefProposalCollector
import com.youramon.pantryramon.ai.ChefTools
import com.youramon.pantryramon.model.ChefPantryProposal
import com.youramon.pantryramon.model.ChefShoppingProposal
import com.youramon.pantryramon.model.DailyNutritionSummary
import com.youramon.pantryramon.model.MealTypeHint
import com.youramon.pantryramon.model.NutritionProfile
import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.PantryItem
import com.youramon.pantryramon.model.PantryLocation
import com.youramon.pantryramon.model.ShoppingItem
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
    fun `tool definitions include all seven chef tools`() {
        val names = ChefTools.TOOL_DEFINITIONS.map { it.name }.toSet()
        assertEquals(
            setOf(
                "get_pantry_inventory",
                "get_shopping_list",
                "get_daily_nutrition_gaps",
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
}
