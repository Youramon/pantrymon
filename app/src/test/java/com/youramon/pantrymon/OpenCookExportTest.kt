package com.youramon.pantrymon

import com.youramon.pantrymon.integration.OneShotPageServer
import com.youramon.pantrymon.integration.OpenCookExport
import com.youramon.pantrymon.model.ChefIngredientUsage
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.model.MealTypeHint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class OpenCookExportTest {
    private val recipe = ChefMealProposal(
        name = "Hähnchen-Reis-Pfanne", mealType = MealTypeHint.DINNER, servings = 2.0, prepTimeMinutes = 25,
        calories = 1200, protein = 90.0, carbs = 110.0, fat = 40.0, fiber = 12.0,
        pantryIngredients = listOf(
            ChefIngredientUsage("Hähnchenbrust", 400.0, "g"),
            ChefIngredientUsage("Eier", 2.0, "pcs"),
            ChefIngredientUsage("Olivenöl", 1.5, "tbsp")
        ),
        missingIngredients = listOf(
            ChefIngredientUsage("Kokosmilch", 1.0, "cans"),
            ChefIngredientUsage("Spinat", grams = 133.333),
            ChefIngredientUsage("Salz")
        ),
        instructions = listOf("**Reis** kochen.", "Alles\nanbraten </script>."),
        whyItFits = "Viel *Protein*."
    )

    private fun JsonObject.text(key: String) = get(key)?.jsonPrimitive?.contentOrNull

    @Test
    fun writesStructuredRecipe() {
        val json = Json.parseToJsonElement(OpenCookExport.toJson(listOf(recipe), german = true)).jsonObject
        assertEquals("Recipe", json.text("@type"))
        assertEquals("Hähnchen-Reis-Pfanne", json.text("name"))
        assertEquals("Viel Protein.", json.text("description"))
        assertEquals("2 Portionen", json.text("recipeYield"))
        assertEquals(2, json.getValue("openCookServings").jsonPrimitive.int)
        assertEquals("PT25M", json.text("totalTime"))
        assertEquals("dinner", json.getValue("openCookMealTypes").jsonArray.single().jsonPrimitive.content)
        assertEquals(
            listOf("400 g Hähnchenbrust", "2 Eier", "1.5 EL Olivenöl", "1 Dose Kokosmilch", "133.33 g Spinat", "Salz"),
            json.getValue("recipeIngredient").jsonArray.map { it.jsonPrimitive.content }
        )
        val chicken = json.getValue("openCookIngredients").jsonArray.first().jsonObject
        assertEquals("400", chicken.text("quantity"))
        assertEquals("g", chicken.text("unit"))
        assertEquals("Hähnchenbrust", chicken.text("name"))
        assertEquals(
            listOf("Reis kochen.", "Alles anbraten </script>."),
            json.getValue("recipeInstructions").jsonArray.map { it.jsonObject.text("text") }
        )
        val nutrition = json.getValue("nutrition").jsonObject
        assertEquals("600 kcal", nutrition.text("calories"))
        assertEquals("45 g", nutrition.text("proteinContent"))
        assertEquals("pro Portion", nutrition.text("openCookBasis"))
        assertNull(json["url"])
    }

    @Test
    fun severalRecipesBecomeAnArray() {
        val both = listOf(recipe, recipe.copy(name = "B", mealType = MealTypeHint.OTHER))
        val json = Json.parseToJsonElement(OpenCookExport.toJson(both, german = false)).jsonArray
        assertEquals(2, json.size)
        assertNull(json[1].jsonObject["openCookMealTypes"])
        assertEquals("pantrymon-recipes.json", OpenCookExport.fileName(both))
        assertEquals("hähnchen-reis-pfanne.json", OpenCookExport.fileName(listOf(recipe)))
    }

    /** The same request and extraction as OpenCook's importer. */
    @Test
    fun servesThePageOnceToOpenCook() {
        val server = OneShotPageServer(OpenCookExport.toHtmlPage(recipe, german = true), timeoutMs = 10_000)
        val executor = Executors.newSingleThreadExecutor()
        val delivered = executor.submit<Boolean> { server.serve() }
        val url = URL(server.url)

        // Neither a silent port probe nor a wrong path may use up the single delivery.
        Socket(url.host, url.port).close()
        assertEquals(404, (URL(url, "/other").openConnection() as HttpURLConnection).responseCode)

        val connection = url.openConnection() as HttpURLConnection
        assertEquals(200, connection.responseCode)
        val html = connection.inputStream.use { it.readBytes() }.decodeToString()
        assertTrue(delivered.get(5, TimeUnit.SECONDS))
        executor.shutdown()

        val block = Regex(
            """<script[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)!!.groupValues[1]
        val json = Json.parseToJsonElement(block).jsonObject
        assertEquals("Hähnchen-Reis-Pfanne", json.text("name"))
        assertEquals(2, json.getValue("recipeInstructions").jsonArray.size)
        assertTrue(json.text("url")!!.startsWith("https://"))

        val refused = runCatching { Socket(url.host, url.port).close() }.exceptionOrNull()
        assertTrue(refused is ConnectException)
    }

    @Test
    fun givesUpAfterTheTimeout() {
        assertFalse(OneShotPageServer("x", timeoutMs = 200).serve())
    }
}
