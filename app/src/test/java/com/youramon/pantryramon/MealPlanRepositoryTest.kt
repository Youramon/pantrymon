package com.youramon.pantryramon

import com.youramon.pantryramon.data.MealPlanDataSource
import com.youramon.pantryramon.data.MealPlanRepository
import com.youramon.pantryramon.data.SavedRecipeDataSource
import com.youramon.pantryramon.data.SavedRecipeRepository
import com.youramon.pantryramon.model.MealPlanSlot
import com.youramon.pantryramon.model.MealSlotMode
import com.youramon.pantryramon.model.MealSlotType
import com.youramon.pantryramon.model.PlannedMeal
import com.youramon.pantryramon.model.SavedRecipe
import com.youramon.pantryramon.model.WeeklyPlanTemplate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

class InMemoryMealPlanDataSource : MealPlanDataSource {
    private val state = MutableStateFlow<List<MealPlanSlot>>(emptyList())

    override fun observeRange(startDateIso: String, endDateIso: String): Flow<List<MealPlanSlot>> =
        state.asStateFlow().map { list ->
            list.filter { it.dateIso in startDateIso..endDateIso }
                .sortedWith(compareBy<MealPlanSlot> { it.dateIso }.thenBy { it.slotType.sortOrder })
        }

    override suspend fun getRange(startDateIso: String, endDateIso: String): List<MealPlanSlot> =
        state.value.filter { it.dateIso in startDateIso..endDateIso }
            .sortedWith(compareBy<MealPlanSlot> { it.dateIso }.thenBy { it.slotType.sortOrder })

    override suspend fun getAll(): List<MealPlanSlot> = state.value

    override suspend fun getById(id: String): MealPlanSlot? = state.value.firstOrNull { it.id == id }

    override suspend fun upsert(slot: MealPlanSlot) {
        val next = state.value.toMutableList()
        val idx = next.indexOfFirst { it.id == slot.id }
        if (idx >= 0) next[idx] = slot else next += slot
        state.value = next
    }

    override suspend fun upsertAll(slots: List<MealPlanSlot>) {
        slots.forEach { upsert(it) }
    }

    override suspend fun deleteById(id: String) {
        state.value = state.value.filterNot { it.id == id }
    }

    override suspend fun deleteRange(startDateIso: String, endDateIso: String) {
        state.value = state.value.filterNot { it.dateIso in startDateIso..endDateIso }
    }

    override suspend fun replaceAll(slots: List<MealPlanSlot>) {
        state.value = slots
    }
}

class InMemorySavedRecipeDataSource : SavedRecipeDataSource {
    private val state = MutableStateFlow<List<SavedRecipe>>(emptyList())
    override val recipes: Flow<List<SavedRecipe>> = state.asStateFlow()
    override suspend fun getAll(): List<SavedRecipe> = state.value
    override suspend fun getById(id: UUID): SavedRecipe? = state.value.firstOrNull { it.id == id }
    override suspend fun upsert(recipe: SavedRecipe) {
        val next = state.value.toMutableList()
        val idx = next.indexOfFirst { it.id == recipe.id }
        if (idx >= 0) next[idx] = recipe else next += recipe
        state.value = next
    }
    override suspend fun deleteById(id: UUID) {
        state.value = state.value.filterNot { it.id == id }
    }
    override suspend fun replaceAll(recipes: List<SavedRecipe>) {
        state.value = recipes
    }
}

class MealPlanRepositoryTest {
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-14T09:00:00Z"), ZoneOffset.UTC)
    private val weekStart = LocalDate.of(2026, 12, 14)

    @Test
    fun `applyTemplate populates open week slots without overwriting customized fixed slots`() = runTest {
        val repo = MealPlanRepository(InMemoryMealPlanDataSource(), fixedClock)

        // Pre-customize Tuesday lunch as fixed recipe
        val tueLunchId = MealPlanSlot.slotId("2026-12-15", MealSlotType.LUNCH)
        repo.upsertSlot(
            MealPlanSlot(
                id = tueLunchId,
                dateIso = "2026-12-15",
                slotType = MealSlotType.LUNCH,
                mode = MealSlotMode.FIXED_RECIPE,
                userPrompt = "Spaghetti Bolognese",
                meal = PlannedMeal(title = "Spaghetti Bolognese", calories = 720)
            )
        )

        val template = WeeklyPlanTemplate(
            mapOf(
                DayOfWeek.MONDAY.value to listOf(MealSlotType.BREAKFAST, MealSlotType.LUNCH, MealSlotType.DINNER),
                DayOfWeek.TUESDAY.value to listOf(MealSlotType.BREAKFAST, MealSlotType.LUNCH)
            )
        )

        val slots = repo.applyTemplate(weekStart, template, overwriteExisting = false)
        assertEquals(5, slots.size)

        val tueLunch = slots.first { it.id == tueLunchId }
        assertEquals(MealSlotMode.FIXED_RECIPE, tueLunch.mode)
        assertEquals("Spaghetti Bolognese", tueLunch.meal?.title)

        // With overwriteExisting = true, all 5 template slots reset to AI_GENERATE
        val overwritten = repo.applyTemplate(weekStart, template, overwriteExisting = true)
        assertEquals(5, overwritten.size)
        assertTrue(overwritten.all { it.mode == MealSlotMode.AI_GENERATE && it.meal == null })
    }

    @Test
    fun `SavedRecipeRepository deduplicates by title and updates instructions cleanly`() = runTest {
        val repo = SavedRecipeRepository(InMemorySavedRecipeDataSource(), fixedClock)
        val first = repo.save(
            SavedRecipe(
                title = "Protein Pancakes",
                calories = 480,
                protein = 35.0
            )
        )
        val second = repo.save(
            SavedRecipe(
                title = "protein pancakes",
                calories = 490,
                protein = 36.0
            )
        )
        assertEquals(first.id, second.id)
        assertEquals(1, repo.snapshot().size)

        repo.updateInstructions(first.id, listOf("Mix batter.", "Fry 2 min per side."))
        val loaded = repo.getById(first.id)
        assertEquals(2, loaded?.instructions?.size)
    }
}
