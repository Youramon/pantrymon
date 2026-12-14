package com.youramon.pantrymon.model

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt

@Serializable
enum class Gender {
    MALE,
    FEMALE,
    OTHER
}

@Serializable
enum class ActivityLevel(val multiplier: Double, val proteinPerKg: Double) {
    SEDENTARY(1.2, 0.8),
    LIGHT(1.375, 1.2),
    MODERATE(1.465, 1.6),
    ACTIVE(1.55, 1.8),
    VERY_ACTIVE(1.725, 2.0),
    EXTRA_ACTIVE(1.9, 2.2)
}

@Serializable
enum class WeightGoal(val weeklyChangeKg: Double) {
    LOSE_FAST(-0.75),
    LOSE(-0.5),
    MAINTAIN(0.0),
    GAIN(0.35);

    val dailyCalorieDelta: Int
        get() = ((weeklyChangeKg * 7_700.0) / 7.0).roundToInt()

    val isCutting: Boolean
        get() = this == LOSE_FAST || this == LOSE
}

@Serializable
data class NutritionProfile(
    val gender: Gender = Gender.MALE,
    val age: Int = 28,
    val heightCm: Double = 178.0,
    val weightKg: Double = 75.0,
    val bodyFatPercentage: Double? = null,
    val useBodyFatForBmr: Boolean = true,
    val useHealthConnectWeight: Boolean = true,
    val useActivityCalories: Boolean = true,
    val activityLevel: ActivityLevel = ActivityLevel.MODERATE,
    val goal: WeightGoal = WeightGoal.MAINTAIN,
    val customCalories: Int? = null,
    val customProtein: Int? = null,
    val customCarbs: Int? = null,
    val customFat: Int? = null,
    val fiberGoalGrams: Double = 30.0,
    val sodiumLimitMg: Double = 2300.0,
    val allergens: List<String> = emptyList()
) {
    fun computeTargets(
        healthWeightKg: Double? = null,
        healthBodyFatFraction: Double? = null,
        activeCaloriesToday: Double? = null
    ): DailyNutritionTargets {
        val effectiveWeightKg = if (useHealthConnectWeight && healthWeightKg != null && healthWeightKg > 20.0) {
            healthWeightKg
        } else {
            weightKg.coerceAtLeast(20.0)
        }
        val effectiveBodyFat = (if (useHealthConnectWeight && healthBodyFatFraction != null) {
            healthBodyFatFraction
        } else {
            bodyFatPercentage
        })?.takeIf { it in 0.02..0.70 }

        val usedKatchMcArdle = useBodyFatForBmr && effectiveBodyFat != null
        val bmr = if (usedKatchMcArdle) {
            370.0 + 21.6 * (1.0 - effectiveBodyFat!!) * effectiveWeightKg
        } else {
            val base = 10.0 * effectiveWeightKg + 6.25 * heightCm.coerceAtLeast(80.0) - 5.0 * age.coerceIn(10, 110) - 161.0
            if (gender == Gender.MALE) base + 166.0 else base
        }

        val tdee = bmr * activityLevel.multiplier
        val formulaCalories = max(1200, (tdee + goal.dailyCalorieDelta).roundToInt())
        val effectiveCalories = customCalories?.coerceAtLeast(800) ?: formulaCalories

        val cuttingBoost = if (goal.isCutting) 0.2 else 0.0
        val formulaProtein = ((activityLevel.proteinPerKg + cuttingBoost) * effectiveWeightKg).roundToInt()
        val formulaFat = (0.6 * effectiveWeightKg).roundToInt().coerceAtLeast(35)
        val formulaCarbs = max(0, (effectiveCalories - formulaProtein * 4 - formulaFat * 9) / 4)

        val effectiveProtein = customProtein?.coerceAtLeast(0) ?: formulaProtein
        val effectiveFat = customFat?.coerceAtLeast(0) ?: formulaFat
        val effectiveCarbs = customCarbs?.coerceAtLeast(0) ?: if (customCalories != null || customProtein != null || customFat != null) {
            max(0, (effectiveCalories - effectiveProtein * 4 - effectiveFat * 9) / 4)
        } else {
            formulaCarbs
        }

        val activityBonus = if (useActivityCalories) extraActivityCalories(activeCaloriesToday, bmr, tdee) else 0

        return DailyNutritionTargets(
            effectiveWeightKg = effectiveWeightKg,
            effectiveBodyFatFraction = effectiveBodyFat,
            usedKatchMcArdle = usedKatchMcArdle,
            bmr = bmr.roundToInt(),
            tdee = tdee.roundToInt(),
            calories = effectiveCalories + activityBonus,
            protein = effectiveProtein,
            // Extra energy from exercise is mostly replaced as carbs; protein already scales with body weight.
            carbs = effectiveCarbs + (activityBonus * 0.75 / 4.0).roundToInt(),
            fat = effectiveFat + (activityBonus * 0.25 / 9.0).roundToInt(),
            fiber = fiberGoalGrams.coerceAtLeast(0.0),
            sodiumLimitMg = sodiumLimitMg.coerceAtLeast(0.0),
            activityBonusCalories = activityBonus
        )
    }

    /** What the AI may know about today's activity: nothing if the user turned the setting off. */
    fun visibleActivity(activity: DailyActivitySummary): DailyActivitySummary =
        if (useActivityCalories) activity else DailyActivitySummary()

    /**
     * Active calories beyond what the activity level already covers. The TDEE consists of BMR, about
     * 10 % for digesting food, and the expected activity, so only the surplus may raise the target.
     */
    private fun extraActivityCalories(activeCalories: Double?, bmr: Double, tdee: Double): Int {
        val burned = activeCalories?.takeIf { it.isFinite() && it > 0.0 } ?: return 0
        val alreadyIncluded = max(0.0, tdee * 0.9 - bmr)
        return (burned - alreadyIncluded).coerceIn(0.0, MAX_ACTIVITY_BONUS).roundToInt()
    }

    companion object {
        /** Guards against broken tracker data. */
        private const val MAX_ACTIVITY_BONUS = 3_000.0
    }
}

data class DailyNutritionTargets(
    val effectiveWeightKg: Double,
    val effectiveBodyFatFraction: Double?,
    val usedKatchMcArdle: Boolean,
    val bmr: Int,
    val tdee: Int,
    val calories: Int,
    val protein: Int,
    val carbs: Int,
    val fat: Int,
    val fiber: Double,
    val sodiumLimitMg: Double,
    /** Already contained in [calories]: extra energy for today's exercise. */
    val activityBonusCalories: Int = 0
)

data class ExerciseSummary(
    val name: String,
    val minutes: Int
)

/** Today's activity from Health Connect; [activeCalories] is null when nothing was recorded or shared. */
data class DailyActivitySummary(
    val activeCalories: Double? = null,
    val exercises: List<ExerciseSummary> = emptyList()
) {
    val hasData: Boolean
        get() = activeCalories != null || exercises.isNotEmpty()

    /** One line for AI prompts, or null without data. */
    fun promptSummary(): String? {
        if (!hasData) return null
        val burned = activeCalories?.let { "~${it.roundToInt()} active kcal burned" }
        val sessions = exercises.takeIf { it.isNotEmpty() }
            ?.joinToString(", ", prefix = "workouts: ") { "${it.name} ${it.minutes} min" }
        return listOfNotNull(burned, sessions).joinToString("; ")
    }

    companion object {
        /**
         * Trackers either write active calories or only the total (including the resting share) of a workout.
         * Taking the larger of both avoids counting a workout twice.
         */
        fun estimateActiveCalories(
            activeCalories: Double?,
            workoutTotalCalories: Double?,
            workoutMinutes: Int,
            weightKg: Double?
        ): Double? {
            // Resting metabolism is 1 kcal per kg and hour by definition (1 MET).
            val resting = (weightKg ?: 75.0) * workoutMinutes / 60.0
            val workoutActive = workoutTotalCalories?.minus(resting)
            return listOfNotNull(activeCalories, workoutActive)
                .filter { it.isFinite() && it > 0.0 }
                .maxOrNull()
        }
    }
}

data class BodyMetricsSnapshot(
    val weightKg: Double? = null,
    val weightRecordedAtEpochMs: Long? = null,
    val bodyFatFraction: Double? = null,
    val bodyFatRecordedAtEpochMs: Long? = null
)

data class DailyNutritionSummary(
    val dateIso: String = "",
    val mealCount: Int = 0,
    val mealNames: List<String> = emptyList(),
    val calories: Double = 0.0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
    val fiber: Double = 0.0,
    val sugar: Double = 0.0,
    val saturatedFat: Double = 0.0,
    val sodiumMg: Double = 0.0,
    val potassiumMg: Double = 0.0,
    val calciumMg: Double = 0.0,
    val ironMg: Double = 0.0,
    val magnesiumMg: Double = 0.0,
    val zincMg: Double = 0.0,
    val vitaminAMcg: Double = 0.0,
    val vitaminCMg: Double = 0.0,
    val vitaminDMcg: Double = 0.0,
    val vitaminEMg: Double = 0.0,
    val vitaminKMcg: Double = 0.0,
    val vitaminB12Mcg: Double = 0.0,
    val folateMcg: Double = 0.0
)

data class NutritionGapSummary(
    val targets: DailyNutritionTargets,
    val consumed: DailyNutritionSummary
) {
    val remainingCalories: Int get() = (targets.calories - consumed.calories.roundToInt())
    val remainingProtein: Int get() = (targets.protein - consumed.protein.roundToInt())
    val remainingCarbs: Int get() = (targets.carbs - consumed.carbs.roundToInt())
    val remainingFat: Int get() = (targets.fat - consumed.fat.roundToInt())
    val remainingFiber: Double get() = targets.fiber - consumed.fiber

    fun notableShortfalls(): List<String> = buildList {
        if (remainingCalories > 150) add("$remainingCalories kcal remaining")
        if (remainingProtein > 15) add("${remainingProtein}g protein remaining")
        if (remainingCarbs > 25) add("${remainingCarbs}g carbs remaining")
        if (remainingFat > 10) add("${remainingFat}g fat remaining")
        if (remainingFiber > 6.0) add("${remainingFiber.roundToInt()}g fiber remaining")
    }
}
