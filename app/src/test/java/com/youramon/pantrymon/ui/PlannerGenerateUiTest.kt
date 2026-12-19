package com.youramon.pantrymon.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onFirst
import androidx.test.core.app.ApplicationProvider
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.FakeAndroidKeyStore
import com.youramon.pantrymon.PantrymonApp
import com.youramon.pantrymon.model.AiProvider
import com.youramon.pantrymon.model.AiSettings
import com.youramon.pantrymon.model.WeeklyPlanTemplate
import com.youramon.pantrymon.ui.planner.PlannerScreen
import com.youramon.pantrymon.ui.planner.PlannerUiState
import com.youramon.pantrymon.ui.theme.PantrymonTheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w400dp-h850dp-xxhdpi", application = PantrymonApp::class)
class PlannerGenerateUiTest {
    @get:Rule val rule = createComposeRule()
    private val server = MockWebServer()
    private lateinit var container: AppContainer
    private var requests = 0

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        server.start()
        container = ApplicationProvider.getApplicationContext<PantrymonApp>().container
        runBlocking {
            container.settingsStore.saveAiSettings(
                AiSettings(
                    provider = AiProvider.CUSTOM_OPENAI, model = "m",
                    customBaseUrls = mapOf("custom_openai" to server.url("/v1").toString())
                )
            )
            container.mealPlanRepository.applyTemplate(PlannerUiState.defaultWeekMonday(), WeeklyPlanTemplate())
        }
    }

    @After fun tearDown() = server.shutdown()

    private fun respond(contentFor: (String) -> String) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests++
                val content = contentFor(request.body.readUtf8())
                return MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":${JsonPrimitive(content)}}}]}""")
            }
        }
    }

    private fun plan(ids: List<String>) = ids.joinToString(",", """{"meals":[""", "]}") { id ->
        """{"slot_id":"$id","title":"Gericht $id","summary":"Lecker.","prep_time_minutes":20,"calories":620,"protein_g":45,"carbs_g":58,"fat_g":20,"fiber_g":9,"ingredients":[{"name":"Hähnchen","amount":180,"unit":"g","category":"protein","target_location":"fridge"}]}"""
    }

    private fun idsIn(body: String) =
        Regex("""slot_id=\\"([^"\\]+)\\"""").findAll(body).map { it.groupValues[1] }.distinct().toList()

    @Test fun tappingGenerateShowsMeals() {
        respond { plan(idsIn(it)) }
        rule.setContent { PantrymonTheme { PlannerScreen(container, onAskChef = {}) } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Plan generieren (21)").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Plan generieren (21)").performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithText("Plan generieren (0)").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(3, requests)
        rule.onAllNodesWithText("Gericht", substring = true).onFirst().assertExists()
    }

    @Test fun brokenRepliesShowAMessageAndKeepFinishedMeals() {
        respond { body -> if (requests == 1) plan(idsIn(body)) else "I cannot do that." }
        rule.setContent { PantrymonTheme { PlannerScreen(container, onAskChef = {}) } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Plan generieren (21)").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Plan generieren (21)").performClick()
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("7 von 21 Gerichten geplant", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Plan generieren (14)").assertExists()
    }

    private fun extractUserPrompt(rawBody: String): String {
        val root = kotlinx.serialization.json.Json.parseToJsonElement(rawBody) as kotlinx.serialization.json.JsonObject
        val messages = root["messages"] as kotlinx.serialization.json.JsonArray
        val first = messages.first() as kotlinx.serialization.json.JsonObject
        return (first["content"] as kotlinx.serialization.json.JsonPrimitive).content
    }

    @Test fun rerollAndNextGenerationExcludeDepletedIngredientsFromEarlierMeal() {
        val weekStart = PlannerUiState.defaultWeekMonday()
        val satIso = weekStart.plusDays(5).toString()
        val sunIso = weekStart.plusDays(6).toString()
        val satSlot = com.youramon.pantrymon.model.MealPlanSlot(
            id = "${satIso}_lunch",
            dateIso = satIso,
            slotType = com.youramon.pantrymon.model.MealSlotType.LUNCH,
            servings = 1.0,
            meal = com.youramon.pantrymon.model.PlannedMeal(
                title = "Lachs-Bowl",
                calories = 600,
                protein = 40.0,
                ingredients = listOf(
                    com.youramon.pantrymon.model.PlannedIngredient(
                        name = "Lachsfilet",
                        amount = 250.0,
                        unit = "g",
                        category = com.youramon.pantrymon.model.PantryCategory.PROTEIN
                    )
                )
            )
        )
        val sunSlot = com.youramon.pantrymon.model.MealPlanSlot(
            id = "${sunIso}_dinner",
            dateIso = sunIso,
            slotType = com.youramon.pantrymon.model.MealSlotType.DINNER,
            servings = 1.0
        )

        val prompts = mutableListOf<String>()
        respond { rawBody ->
            prompts += extractUserPrompt(rawBody)
            """{"meals":[{"slot_id":"${sunSlot.id}","title":"Tofu-Curry","summary":"Vegan.","prep_time_minutes":20,"calories":600,"protein_g":35,"carbs_g":60,"fat_g":18,"fiber_g":8,"ingredients":[{"name":"Tofu","amount":200,"unit":"g","category":"protein","target_location":"fridge"}]}]}"""
        }

        runBlocking {
            container.mealPlanRepository.clearWeek(weekStart)
            container.pantryRepository.clearAll()
            container.pantryRepository.addItems(
                listOf(
                    com.youramon.pantrymon.model.PantryItemDraft(
                        name = "Lachsfilet",
                        quantity = 250.0,
                        unit = "g",
                        category = com.youramon.pantrymon.model.PantryCategory.PROTEIN,
                        expiresOn = java.time.LocalDate.now().plusDays(1).toString()
                    ),
                    com.youramon.pantrymon.model.PantryItemDraft(
                        name = "Tofu",
                        quantity = 400.0,
                        unit = "g",
                        category = com.youramon.pantrymon.model.PantryCategory.PROTEIN,
                        expiresOn = java.time.LocalDate.now().plusDays(4).toString()
                    )
                )
            )
            container.mealPlanRepository.upsertSlots(listOf(satSlot, sunSlot))
            container.mealPlanAiService.generateWeekMeals(weekStart)
            val updatedSun = container.mealPlanRepository.getById(sunSlot.id)!!
            container.mealPlanAiService.rerollSlot(updatedSun, weekStart)
        }

        assertEquals(2, prompts.size)
        prompts.forEach { prompt ->
            val availableSection = prompt
                .substringAfter("## Available Pantry Inventory")
                .substringBefore("## Already Depleted")
            val depletedSection = prompt
                .substringAfter("## Already Depleted by Earlier Planned Meals")
                .substringBefore("\n\n")
            org.junit.Assert.assertFalse(availableSection.contains("Lachsfilet"))
            org.junit.Assert.assertTrue(availableSection.contains("Tofu (400 g)"))
            org.junit.Assert.assertTrue(depletedSection.contains("Lachsfilet"))
        }
    }

    @Test fun singleBatchOverDepletionTriggersOneTargetedRepairForLaterSlotOnly() {
        val weekStart = PlannerUiState.defaultWeekMonday()
        val satIso = weekStart.plusDays(5).toString()
        val sunIso = weekStart.plusDays(6).toString()
        val satSlot = com.youramon.pantrymon.model.MealPlanSlot("${satIso}_lunch", satIso, com.youramon.pantrymon.model.MealSlotType.LUNCH)
        val sunSlot = com.youramon.pantrymon.model.MealPlanSlot("${sunIso}_dinner", sunIso, com.youramon.pantrymon.model.MealSlotType.DINNER)

        val prompts = mutableListOf<String>()
        respond { rawBody ->
            prompts += extractUserPrompt(rawBody)
            if (prompts.size == 1) {
                """{"meals":[
                    {"slot_id":"${satSlot.id}","title":"Lachs-Bowl","summary":"Mit Lachs.","prep_time_minutes":20,"calories":600,"protein_g":42,"carbs_g":50,"fat_g":20,"fiber_g":6,"ingredients":[{"name":"Lachsfilet","amount":250,"unit":"g","category":"protein","target_location":"fridge"}]},
                    {"slot_id":"${sunSlot.id}","title":"Lachs-Pasta","summary":"Schon leer.","prep_time_minutes":25,"calories":650,"protein_g":40,"carbs_g":65,"fat_g":20,"fiber_g":5,"ingredients":[{"name":"Lachsfilet","amount":200,"unit":"g","category":"protein","target_location":"fridge"}]}
                ]}"""
            } else {
                """{"meals":[
                    {"slot_id":"${sunSlot.id}","title":"Tofu-Curry","summary":"Mit Tofu.","prep_time_minutes":20,"calories":580,"protein_g":34,"carbs_g":55,"fat_g":18,"fiber_g":8,"ingredients":[{"name":"Tofu","amount":200,"unit":"g","category":"protein","target_location":"fridge"}]}
                ]}"""
            }
        }

        val (savedSat, savedSun) = runBlocking {
            container.mealPlanRepository.clearWeek(weekStart)
            container.pantryRepository.clearAll()
            container.pantryRepository.addItems(
                listOf(
                    com.youramon.pantrymon.model.PantryItemDraft(
                        name = "Lachsfilet",
                        quantity = 250.0,
                        unit = "g",
                        category = com.youramon.pantrymon.model.PantryCategory.PROTEIN,
                        expiresOn = java.time.LocalDate.now().plusDays(1).toString()
                    ),
                    com.youramon.pantrymon.model.PantryItemDraft(
                        name = "Tofu",
                        quantity = 400.0,
                        unit = "g",
                        category = com.youramon.pantrymon.model.PantryCategory.PROTEIN,
                        expiresOn = java.time.LocalDate.now().plusDays(4).toString()
                    )
                )
            )
            container.mealPlanRepository.upsertSlots(listOf(satSlot, sunSlot))
            container.mealPlanAiService.generateWeekMeals(weekStart)
            container.mealPlanRepository.getById(satSlot.id)!! to container.mealPlanRepository.getById(sunSlot.id)!!
        }

        assertEquals(2, prompts.size)
        val repairPrompt = prompts[1]
        org.junit.Assert.assertTrue(repairPrompt.contains("## Target Slots to Generate (1)"))
        org.junit.Assert.assertTrue(repairPrompt.contains(sunSlot.id))
        org.junit.Assert.assertTrue(repairPrompt.contains("## Already Depleted by Earlier Planned Meals"))
        val availableInRepair = repairPrompt
            .substringAfter("## Available Pantry Inventory")
            .substringBefore("## Already Depleted")
        org.junit.Assert.assertFalse(availableInRepair.contains("Lachsfilet"))
        org.junit.Assert.assertTrue(availableInRepair.contains("Tofu (400 g)"))
        assertEquals("Lachs-Bowl", savedSat.meal?.title)
        assertEquals("Tofu-Curry", savedSun.meal?.title)
    }

    @Test fun chefServiceSendsAndPersistsAttachedRecipeContext() {
        val today = java.time.LocalDate.now()
        val slot = com.youramon.pantrymon.model.MealPlanSlot(
            id = "${today}_dinner",
            dateIso = today.toString(),
            slotType = com.youramon.pantrymon.model.MealSlotType.DINNER,
            servings = 2.0,
            meal = com.youramon.pantrymon.model.PlannedMeal(
                title = "Karotten-Curry",
                summary = "Cremig.",
                prepTimeMinutes = 25,
                calories = 540,
                protein = 30.0,
                carbs = 58.0,
                fat = 18.0,
                ingredients = listOf(
                    com.youramon.pantrymon.model.PlannedIngredient(
                        name = "Karotten",
                        amount = 100.0,
                        unit = "g"
                    )
                ),
                instructions = listOf("Karotten anbraten.", "Mit Curry köcheln.")
            )
        )
        val ctx = com.youramon.pantrymon.model.ChefRecipeContext.fromPlannedSlot(slot, slot.meal!!)
        val capturedBodies = mutableListOf<String>()
        respond { rawBody ->
            capturedBodies += rawBody
            "Du kannst die Karotten gut durch Kürbis ersetzen."
        }

        val userMessages = runBlocking {
            container.chefRepository.clearAll()
            container.chefService.sendMessage("Kann ich Karotten ersetzen?", ctx)
            container.chefRepository.snapshot().filter { it.isUser }
        }

        assertEquals(1, capturedBodies.size)
        val body = capturedBodies.single()
        org.junit.Assert.assertTrue(body.contains("Karotten-Curry"))
        org.junit.Assert.assertTrue(body.contains("Karotten (200 g)"))
        org.junit.Assert.assertTrue(body.contains("540 kcal"))
        org.junit.Assert.assertTrue(body.contains("Karotten anbraten."))
        org.junit.Assert.assertTrue(body.contains("Kann ich Karotten ersetzen?"))

        assertEquals(1, userMessages.size)
        assertEquals(ctx, userMessages.single().attachedContext)
    }
}
