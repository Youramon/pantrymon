package com.youramon.pantrymon.ai

import com.youramon.pantrymon.data.MealPlanRepository
import com.youramon.pantrymon.data.SavedRecipeRepository
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

private const val DEFAULT_MAX_DISHES = 8

/**
 * One compact prompt line with the titles of recently cooked dishes (newest first), so the AI
 * suggests new ideas. Returns null when there is nothing to say; titles only, to keep prompts small.
 */
fun recentDishesPromptLine(titles: List<String>, max: Int = DEFAULT_MAX_DISHES): String? {
    val seen = HashSet<String>()
    val unique = titles.map { it.trim() }
        .filter { it.isNotEmpty() && seen.add(it.lowercase(Locale.ROOT)) }
        .take(max)
    if (unique.isEmpty()) return null
    return "- Recently cooked (avoid repeating, suggest new ideas): ${unique.joinToString(", ")}"
}

/** Titles of recently cooked dishes: saved recipes with a cook date plus cooked planner slots of the last two weeks. */
suspend fun collectRecentDishTitles(
    savedRecipes: SavedRecipeRepository,
    mealPlan: MealPlanRepository,
    today: LocalDate = LocalDate.now(),
    max: Int = DEFAULT_MAX_DISHES
): List<String> {
    val dated = mutableListOf<Pair<Long, String>>()
    savedRecipes.snapshot().forEach { r -> r.lastCookedAtEpochMs?.let { dated += it to r.title } }
    val thisMonday = today.with(DayOfWeek.MONDAY)
    listOf(thisMonday, thisMonday.minusWeeks(1)).forEach { monday ->
        mealPlan.getWeek(monday).filter { it.cooked }.forEach { slot ->
            val title = slot.meal?.title ?: return@forEach
            val at = runCatching { LocalDate.parse(slot.dateIso).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
            if (at != null) dated += at to title
        }
    }
    return dated.sortedByDescending { it.first }.map { it.second }.let { list ->
        val seen = HashSet<String>()
        list.filter { seen.add(it.trim().lowercase(Locale.ROOT)) }.take(max)
    }
}
