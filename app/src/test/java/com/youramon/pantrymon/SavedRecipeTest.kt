package com.youramon.pantrymon

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.youramon.pantrymon.data.RoomSavedRecipeDataSource
import com.youramon.pantrymon.data.SavedRecipeRepository
import com.youramon.pantrymon.data.db.PantryDatabase
import com.youramon.pantrymon.model.ChefIngredientUsage
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.MealTypeHint
import com.youramon.pantrymon.model.SavedRecipe
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SavedRecipeTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-15T18:00:00Z"), ZoneOffset.UTC)
    private val proposal = ChefMealProposal(
        name = "Shakshuka", mealType = MealTypeHint.BREAKFAST, servings = 3.0, calories = 1500,
        protein = 90.0, carbs = 60.0, fat = 75.0,
        pantryIngredients = listOf(ChefIngredientUsage("Eier", 4.0, "pcs")),
        missingIngredients = listOf(ChefIngredientUsage("Tomaten", 800.0, "g")),
        instructions = listOf("Kochen.")
    )

    @Test
    fun chatRecipeIsStoredPerServingAndScalesBack() {
        val saved = SavedRecipe.fromProposal(proposal)
        assertEquals(500, saved.calories)
        assertEquals(MealSlotType.BREAKFAST, saved.preferredSlotType)

        val cooked = saved.toChefMealProposal()
        assertEquals(3.0, cooked.servings, 0.0)
        assertEquals(1500, cooked.calories)
        assertEquals(listOf(4.0, 800.0), cooked.pantryIngredients.map { it.amount })
        assertEquals(1600.0, saved.toChefMealProposal(6.0).pantryIngredients[1].amount!!, 0.01)
    }

    @Test
    fun cookingIsCountedAndSurvivesSavingAgain() = runTest {
        val repository = SavedRecipeRepository(InMemorySavedRecipeDataSource(), clock)
        val saved = repository.save(SavedRecipe.fromProposal(proposal))
        repository.recordCooked(" shakshuka ")
        repository.recordCooked("anything", saved.id.toString())
        repository.recordCooked("Unknown dish")
        repository.save(SavedRecipe.fromProposal(proposal))

        val recipe = repository.snapshot().single()
        assertEquals(2, recipe.timesCooked)
        assertEquals(clock.instant().toEpochMilli(), recipe.lastCookedAtEpochMs)
    }

    /** Opens a database file as the previous app version left it. */
    @Test
    fun updateKeepsExistingRecipes() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.getDatabasePath("pantrymon.db").apply { parentFile!!.mkdirs() }
        val schema = Json.parseToJsonElement(
            File("schemas/com.youramon.pantrymon.data.db.PantryDatabase/2.json").readText()
        ).jsonObject.getValue("database").jsonObject
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
                val table = entity.getValue("tableName").jsonPrimitive.content
                val statements = listOf(entity.getValue("createSql")) +
                    entity["indices"]?.jsonArray.orEmpty().map { it.jsonObject.getValue("createSql") }
                statements.forEach { db.execSQL(it.jsonPrimitive.content.replace("\${TABLE_NAME}", table)) }
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL(
                "INSERT INTO saved_recipes VALUES " +
                    "('6f1c1c52-5a5e-4c0e-9a51-3f5d7a2f0b11','Chili','Scharf','dinner',30,600,40,50,20,12,'[]','[\"Kochen.\"]',1000)"
            )
            db.version = 2
        }

        val db = PantryDatabase.create(context)
        val source = RoomSavedRecipeDataSource(db)
        val recipe = source.getAll().single()
        assertEquals("Chili", recipe.title)
        assertEquals(listOf("Kochen."), recipe.instructions)
        assertEquals(1.0, recipe.servings, 0.0)
        assertEquals(0, recipe.timesCooked)
        assertNull(recipe.lastCookedAtEpochMs)

        val repository = SavedRecipeRepository(source, clock)
        repository.recordCooked("Chili")
        assertEquals(1, repository.snapshot().single().timesCooked)
        db.close()
    }
}
