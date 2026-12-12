package com.youramon.pantryramon.data

import com.youramon.pantryramon.model.CookingPreferences
import com.youramon.pantryramon.model.MealPlanSlot
import com.youramon.pantryramon.model.NutritionProfile
import com.youramon.pantryramon.model.PantryItem
import com.youramon.pantryramon.model.SavedRecipe
import com.youramon.pantryramon.model.ShoppingItem
import com.youramon.pantryramon.model.WeeklyPlanTemplate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

@Serializable
data class PantryRamonBackup(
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
        const val FORMAT = "pantryramon-backup"
        const val VERSION = 2
    }
}

object BackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        prettyPrint = true
    }

    fun encode(backup: PantryRamonBackup): String = json.encodeToString(backup)

    fun decode(raw: String): Result<PantryRamonBackup> = runCatching {
        val parsed = json.decodeFromString<PantryRamonBackup>(raw)
        require(parsed.format == PantryRamonBackup.FORMAT) {
            "Unsupported backup format: ${parsed.format}"
        }
        require(parsed.version <= PantryRamonBackup.VERSION) {
            "Backup version ${parsed.version} requires a newer version of PantryRamon"
        }
        parsed.copy(
            cookingPreferences = parsed.cookingPreferences.sanitized()
        )
    }
}
