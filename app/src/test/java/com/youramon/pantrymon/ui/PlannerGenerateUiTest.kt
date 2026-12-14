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
        rule.setContent { PantrymonTheme { PlannerScreen(container) {} } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Plan generieren (21)").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Plan generieren (21)").performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithText("Plan generieren (0)").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(3, requests)
        rule.onAllNodesWithText("Gericht", substring = true).onFirst().assertExists()
    }

    @Test fun brokenRepliesShowAMessageAndKeepFinishedMeals() {
        respond { body -> if (requests == 1) plan(idsIn(body)) else "I cannot do that." }
        rule.setContent { PantrymonTheme { PlannerScreen(container) {} } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Plan generieren (21)").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Plan generieren (21)").performClick()
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("7 von 21 Gerichten geplant", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Plan generieren (14)").assertExists()
    }
}
