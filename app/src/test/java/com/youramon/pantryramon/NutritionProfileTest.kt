package com.youramon.pantryramon

import com.youramon.pantryramon.model.ActivityLevel
import com.youramon.pantryramon.model.DailyNutritionSummary
import com.youramon.pantryramon.model.Gender
import com.youramon.pantryramon.model.NutritionGapSummary
import com.youramon.pantryramon.model.NutritionProfile
import com.youramon.pantryramon.model.WeightGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NutritionProfileTest {
    @Test
    fun computesMifflinStJeorAndUsesHealthConnectWeightOverride() {
        val profile = NutritionProfile(
            gender = Gender.MALE,
            age = 30,
            heightCm = 180.0,
            weightKg = 80.0,
            useHealthConnectWeight = true,
            activityLevel = ActivityLevel.MODERATE,
            goal = WeightGoal.MAINTAIN
        )
        val targetsLocal = profile.computeTargets()
        assertFalse(targetsLocal.usedKatchMcArdle)
        // BMR = 10*80 + 6.25*180 - 5*30 + 5 = 800 + 1125 - 150 + 5 = 1780
        assertEquals(1780, targetsLocal.bmr)
        assertEquals(80.0, targetsLocal.effectiveWeightKg, 0.01)

        val targetsWithHc = profile.computeTargets(healthWeightKg = 85.0)
        assertEquals(85.0, targetsWithHc.effectiveWeightKg, 0.01)
        assertEquals(1830, targetsWithHc.bmr)
    }

    @Test
    fun computesKatchMcArdleWhenBodyFatProvided() {
        val profile = NutritionProfile(
            weightKg = 80.0,
            bodyFatPercentage = 0.15,
            useBodyFatForBmr = true,
            activityLevel = ActivityLevel.ACTIVE,
            goal = WeightGoal.LOSE
        )
        val targets = profile.computeTargets()
        assertTrue(targets.usedKatchMcArdle)
        // 370 + 21.6 * 0.85 * 80 = 1838.8 -> 1839
        assertEquals(1839, targets.bmr)
        // Cutting adds +0.2 g/kg protein -> (1.8 + 0.2) * 80 = 160g
        assertEquals(160, targets.protein)
    }

    @Test
    fun respectsManualOverridesAndCalculatesRemainingGaps() {
        val profile = NutritionProfile(
            customCalories = 2200,
            customProtein = 180,
            customFat = 65
        )
        val targets = profile.computeTargets()
        assertEquals(2200, targets.calories)
        assertEquals(180, targets.protein)
        assertEquals(65, targets.fat)
        // Remaining kcal for carbs: (2200 - 180*4 - 65*9) / 4 = (2200 - 720 - 585) / 4 = 223g
        assertEquals(223, targets.carbs)

        val gap = NutritionGapSummary(
            targets = targets,
            consumed = DailyNutritionSummary(
                calories = 1400.0,
                protein = 110.0,
                carbs = 130.0,
                fat = 45.0,
                fiber = 18.0
            )
        )
        assertEquals(800, gap.remainingCalories)
        assertEquals(70, gap.remainingProtein)
        assertTrue(gap.notableShortfalls().isNotEmpty())
    }
}
