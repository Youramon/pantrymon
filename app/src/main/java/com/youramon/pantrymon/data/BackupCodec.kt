package com.youramon.pantrymon.data

import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.SavedRecipe
import com.youramon.pantrymon.model.ShoppingItem
import com.youramon.pantrymon.model.WeeklyPlanTemplate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

@Serializable
data class PantrymonBackup(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAtEpochMs: Long = Instant.now().toEpochMilli(),
    val pantryItems: List<PantryItem> = emptyList(),
    val shoppingItems: List<ShoppingItem> = emptyList(),
    val nutritionProfile: NutritionProfile = NutritionProfile(),
    val cookingPreferences: CookingPreferences = CookingPreferences(),
    val mealPlanSlots: List<MealPlanSlot> = emptyList(),
    val savedRecipes: List<SavedRecipe> = emptyList(),
    val weeklyPlanTemplate: WeeklyPlanTemplate = WeeklyPlanTemplate()
) {
    companion object {
        const val FORMAT = "pantrymon-backup"
        const val LEGACY_FORMAT = "pantryramon-backup"
        const val VERSION = 2
    }
}

object BackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        prettyPrint = true
    }

    fun encode(backup: PantrymonBackup): String = json.encodeToString(backup)

    fun decode(raw: String): Result<PantrymonBackup> = runCatching {
        val parsed = json.decodeFromString<PantrymonBackup>(raw)
        require(parsed.format == PantrymonBackup.FORMAT || parsed.format == PantrymonBackup.LEGACY_FORMAT) {
            "Unsupported backup format: ${parsed.format}"
        }
        require(parsed.version <= PantrymonBackup.VERSION) {
            "Backup version ${parsed.version} requires a newer version of Pantrymon AI"
        }
        parsed.copy(
            cookingPreferences = parsed.cookingPreferences.sanitized()
        )
    }
}
