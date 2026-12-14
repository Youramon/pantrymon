package com.youramon.pantrymon

import com.youramon.pantrymon.integration.HealthConnectManager
import com.youramon.pantrymon.model.ActivityLevel
import com.youramon.pantrymon.model.DailyActivitySummary
import com.youramon.pantrymon.model.ExerciseSummary
import com.youramon.pantrymon.model.Gender
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.WeightGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class DailyActivityTest {
    // BMR 1780, TDEE 1780 * 1.465 = 2608, so 2608 * 0.9 - 1780 = 567 active kcal are already planned in.
    private val profile = NutritionProfile(
        gender = Gender.MALE, age = 30, heightCm = 180.0, weightKg = 80.0,
        activityLevel = ActivityLevel.MODERATE, goal = WeightGoal.MAINTAIN
    )

    @Test
    fun onlyActivityBeyondTheActivityLevelRaisesTheTarget() {
        val normal = profile.computeTargets()
        assertEquals(normal, profile.computeTargets(activeCaloriesToday = 500.0))

        val sporty = profile.computeTargets(activeCaloriesToday = 967.0)
        assertEquals(400.0, sporty.activityBonusCalories.toDouble(), 1.0)
        assertEquals(normal.calories + sporty.activityBonusCalories, sporty.calories)
        assertEquals(normal.protein, sporty.protein)
        assertEquals(normal.carbs + 75.0, sporty.carbs.toDouble(), 1.0)
        assertEquals(normal.fat + 11.0, sporty.fat.toDouble(), 1.0)
    }

    @Test
    fun ignoresBrokenDataAndRespectsTheSwitch() {
        val normal = profile.computeTargets()
        listOf(null, Double.NaN, Double.POSITIVE_INFINITY, -5.0, 0.0).forEach {
            assertEquals(normal, profile.computeTargets(activeCaloriesToday = it))
        }
        assertEquals(3_000, profile.computeTargets(activeCaloriesToday = 90_000.0).activityBonusCalories)

        val off = profile.copy(useActivityCalories = false)
        assertEquals(0, off.computeTargets(activeCaloriesToday = 2_000.0).activityBonusCalories)
        assertFalse(off.visibleActivity(DailyActivitySummary(2_000.0)).hasData)
    }

    @Test
    fun estimatesActiveCaloriesFromWorkoutTotals() {
        // 60 min at 80 kg: 80 of the 680 kcal would have been burned at rest.
        assertEquals(600.0, DailyActivitySummary.estimateActiveCalories(null, 680.0, 60, 80.0)!!, 0.01)
        assertEquals(900.0, DailyActivitySummary.estimateActiveCalories(900.0, 680.0, 60, 80.0)!!, 0.01)
        assertNull(DailyActivitySummary.estimateActiveCalories(null, null, 0, null))
        assertNull(DailyActivitySummary.estimateActiveCalories(0.0, 10.0, 60, 80.0))
    }

    @Test
    fun describesActivityForTheAi() {
        assertNull(DailyActivitySummary().promptSummary())
        assertEquals(
            "~612 active kcal burned; workouts: running 45 min",
            DailyActivitySummary(612.4, listOf(ExerciseSummary("running", 45))).promptSummary()
        )
    }

    @Test
    fun mergesOverlappingWorkouts() {
        fun at(minute: Long) = Instant.EPOCH.plusSeconds(minute * 60)
        assertEquals(
            listOf(at(0) to at(60), at(90) to at(100)),
            HealthConnectManager.mergeOverlapping(
                listOf(at(90) to at(100), at(0) to at(50), at(10) to at(60), at(70) to at(70))
            )
        )
    }
}
