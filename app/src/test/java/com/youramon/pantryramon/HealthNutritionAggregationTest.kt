package com.youramon.pantryramon

import com.youramon.pantryramon.integration.HealthConnectManager
import com.youramon.pantryramon.integration.RawNutritionSample
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthNutritionAggregationTest {
    @Test
    fun aggregatesTodayNutritionSamplesAccurately() {
        val summary = HealthConnectManager.aggregateNutritionSamples(
            dateIso = "2026-12-12",
            samples = listOf(
                RawNutritionSample(
                    name = "Breakfast Skyr",
                    calories = 320.0,
                    proteinGrams = 38.0,
                    carbsGrams = 24.0,
                    fatGrams = 3.0,
                    fiberGrams = 5.0,
                    ironMg = 2.1
                ),
                RawNutritionSample(
                    name = "Lunch Chicken Rice",
                    calories = 680.0,
                    proteinGrams = 54.0,
                    carbsGrams = 76.0,
                    fatGrams = 14.0,
                    fiberGrams = 6.5,
                    sodiumMg = 620.0,
                    vitaminCMg = 18.0
                ),
                RawNutritionSample(
                    name = null,
                    calories = Double.NaN,
                    proteinGrams = -5.0
                )
            )
        )

        assertEquals("2026-12-12", summary.dateIso)
        assertEquals(3, summary.mealCount)
        assertEquals(listOf("Breakfast Skyr", "Lunch Chicken Rice"), summary.mealNames)
        assertEquals(1000.0, summary.calories, 0.01)
        assertEquals(92.0, summary.protein, 0.01)
        assertEquals(100.0, summary.carbs, 0.01)
        assertEquals(17.0, summary.fat, 0.01)
        assertEquals(11.5, summary.fiber, 0.01)
        assertEquals(2.1, summary.ironMg, 0.01)
        assertEquals(620.0, summary.sodiumMg, 0.01)
        assertEquals(18.0, summary.vitaminCMg, 0.01)
    }
}
