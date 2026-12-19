package com.youramon.pantrymon.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.youramon.pantrymon.model.ChefMessage
import com.youramon.pantrymon.model.ChefRecipeContext
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.model.ChefPantryProposal
import com.youramon.pantrymon.model.ChefPreferenceProposal
import com.youramon.pantrymon.model.ChefShoppingProposal
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotMode
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PlannedIngredient
import com.youramon.pantrymon.model.PlannedMeal
import com.youramon.pantrymon.model.SavedRecipe
import com.youramon.pantrymon.model.ShoppingItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID

internal val DbJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

@Entity(
    tableName = "pantry_items",
    indices = [
        Index("normalizedName"),
        Index("location"),
        Index("expiresOn")
    ]
)
data class PantryItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val normalizedName: String,
    val quantity: Double?,
    val unit: String?,
    val location: String,
    val category: String,
    val expiresOn: String?,
    val notes: String?,
    val barcode: String?,
    val caloriesPer100g: Double?,
    val proteinPer100g: Double?,
    val carbsPer100g: Double?,
    val fatPer100g: Double?,
    val addedAtEpochMs: Long,
    val updatedAtEpochMs: Long
) {
    fun toModel(): PantryItem = PantryItem(
        id = UUID.fromString(id),
        name = name,
        quantity = quantity,
        unit = unit,
        location = PantryLocation.fromWire(location),
        category = PantryCategory.fromWire(category),
        expiresOn = expiresOn,
        notes = notes,
        barcode = barcode,
        caloriesPer100g = caloriesPer100g,
        proteinPer100g = proteinPer100g,
        carbsPer100g = carbsPer100g,
        fatPer100g = fatPer100g,
        addedAt = Instant.ofEpochMilli(addedAtEpochMs),
        updatedAt = Instant.ofEpochMilli(updatedAtEpochMs)
    )

    companion object {
        fun fromModel(item: PantryItem): PantryItemEntity = PantryItemEntity(
            id = item.id.toString(),
            name = item.name,
            normalizedName = item.normalizedName(),
            quantity = item.quantity,
            unit = item.unit,
            location = item.location.wireValue,
            category = item.category.wireValue,
            expiresOn = item.expiresOn,
            notes = item.notes,
            barcode = item.barcode,
            caloriesPer100g = item.caloriesPer100g,
            proteinPer100g = item.proteinPer100g,
            carbsPer100g = item.carbsPer100g,
            fatPer100g = item.fatPer100g,
            addedAtEpochMs = item.addedAt.toEpochMilli(),
            updatedAtEpochMs = item.updatedAt.toEpochMilli()
        )
    }
}

@Entity(
    tableName = "shopping_items",
    indices = [
        Index("checked"),
        Index("category"),
        Index("normalizedName")
    ]
)
data class ShoppingItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val normalizedName: String,
    val quantity: Double?,
    val unit: String?,
    val category: String,
    val targetLocation: String,
    val checked: Boolean,
    val sourceRecipeTitle: String?,
    val sourceRecipeId: String?,
    val notes: String?,
    val barcode: String?,
    val caloriesPer100g: Double?,
    val proteinPer100g: Double?,
    val carbsPer100g: Double?,
    val fatPer100g: Double?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
) {
    fun toModel(): ShoppingItem = ShoppingItem(
        id = UUID.fromString(id),
        name = name,
        quantity = quantity,
        unit = unit,
        category = PantryCategory.fromWire(category),
        targetLocation = PantryLocation.fromWire(targetLocation),
        checked = checked,
        sourceRecipeTitle = sourceRecipeTitle,
        sourceRecipeId = sourceRecipeId?.let { runCatching { UUID.fromString(it) }.getOrNull() },
        notes = notes,
        barcode = barcode,
        caloriesPer100g = caloriesPer100g,
        proteinPer100g = proteinPer100g,
        carbsPer100g = carbsPer100g,
        fatPer100g = fatPer100g,
        createdAt = Instant.ofEpochMilli(createdAtEpochMs),
        updatedAt = Instant.ofEpochMilli(updatedAtEpochMs)
    )

    companion object {
        fun fromModel(item: ShoppingItem): ShoppingItemEntity = ShoppingItemEntity(
            id = item.id.toString(),
            name = item.name,
            normalizedName = item.normalizedName(),
            quantity = item.quantity,
            unit = item.unit,
            category = item.category.wireValue,
            targetLocation = item.targetLocation.wireValue,
            checked = item.checked,
            sourceRecipeTitle = item.sourceRecipeTitle,
            sourceRecipeId = item.sourceRecipeId?.toString(),
            notes = item.notes,
            barcode = item.barcode,
            caloriesPer100g = item.caloriesPer100g,
            proteinPer100g = item.proteinPer100g,
            carbsPer100g = item.carbsPer100g,
            fatPer100g = item.fatPer100g,
            createdAtEpochMs = item.createdAt.toEpochMilli(),
            updatedAtEpochMs = item.updatedAt.toEpochMilli()
        )
    }
}

@Entity(
    tableName = "chef_messages",
    indices = [Index("createdAtEpochMs")]
)
data class ChefMessageEntity(
    @PrimaryKey val id: String,
    val isUser: Boolean,
    val content: String,
    val createdAtEpochMs: Long,
    val mealProposalsJson: String,
    val pantryProposalsJson: String,
    val shoppingProposalsJson: String,
    val preferenceProposalsJson: String,
    val attachedContextJson: String? = null
) {
    fun toModel(): ChefMessage = ChefMessage(
        id = UUID.fromString(id),
        isUser = isUser,
        content = content,
        createdAt = Instant.ofEpochMilli(createdAtEpochMs),
        mealProposals = decodeList(mealProposalsJson),
        pantryProposals = decodeList(pantryProposalsJson),
        shoppingProposals = decodeList(shoppingProposalsJson),
        preferenceProposals = decodeList(preferenceProposalsJson),
        attachedContext = attachedContextJson?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { DbJson.decodeFromString<ChefRecipeContext>(raw) }.getOrNull()
        }
    )

    companion object {
        private inline fun <reified T> decodeList(raw: String): List<T> =
            if (raw.isBlank()) emptyList() else runCatching { DbJson.decodeFromString<List<T>>(raw) }.getOrDefault(emptyList())

        fun fromModel(msg: ChefMessage): ChefMessageEntity = ChefMessageEntity(
            id = msg.id.toString(),
            isUser = msg.isUser,
            content = msg.content,
            createdAtEpochMs = msg.createdAt.toEpochMilli(),
            mealProposalsJson = DbJson.encodeToString(msg.mealProposals),
            pantryProposalsJson = DbJson.encodeToString(msg.pantryProposals),
            shoppingProposalsJson = DbJson.encodeToString(msg.shoppingProposals),
            preferenceProposalsJson = DbJson.encodeToString(msg.preferenceProposals),
            attachedContextJson = msg.attachedContext?.let { DbJson.encodeToString(it) }
        )
    }
}

@Entity(
    tableName = "meal_plan_slots",
    indices = [Index("dateIso")]
)
data class MealPlanSlotEntity(
    @PrimaryKey val id: String,
    val dateIso: String,
    val slotType: String,
    val mode: String,
    val servings: Double,
    val userPrompt: String?,
    val leftoverSourceSlotId: String?,
    val mealJson: String?,
    val cooked: Boolean,
    val deductedFromPantry: Boolean,
    val sentToFudAi: Boolean,
    val updatedAtEpochMs: Long
) {
    fun toModel(): MealPlanSlot = MealPlanSlot(
        id = id,
        dateIso = dateIso,
        slotType = MealSlotType.fromWire(slotType),
        mode = MealSlotMode.fromWire(mode),
        servings = servings,
        userPrompt = userPrompt,
        leftoverSourceSlotId = leftoverSourceSlotId,
        meal = mealJson?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { DbJson.decodeFromString<PlannedMeal>(raw) }.getOrNull()
        },
        cooked = cooked,
        deductedFromPantry = deductedFromPantry,
        sentToFudAi = sentToFudAi,
        updatedAtEpochMs = updatedAtEpochMs
    )

    companion object {
        fun fromModel(slot: MealPlanSlot): MealPlanSlotEntity = MealPlanSlotEntity(
            id = slot.id,
            dateIso = slot.dateIso,
            slotType = slot.slotType.wireValue,
            mode = slot.mode.wireValue,
            servings = slot.servings,
            userPrompt = slot.userPrompt,
            leftoverSourceSlotId = slot.leftoverSourceSlotId,
            mealJson = slot.meal?.let { DbJson.encodeToString(it) },
            cooked = slot.cooked,
            deductedFromPantry = slot.deductedFromPantry,
            sentToFudAi = slot.sentToFudAi,
            updatedAtEpochMs = slot.updatedAtEpochMs
        )
    }
}

@Entity(
    tableName = "saved_recipes",
    indices = [
        Index("title"),
        Index("createdAtEpochMs")
    ]
)
data class SavedRecipeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val summary: String,
    val preferredSlotType: String,
    val prepTimeMinutes: Int?,
    val calories: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fiber: Double?,
    val ingredientsJson: String,
    val instructionsJson: String,
    val createdAtEpochMs: Long,
    @ColumnInfo(defaultValue = "1") val servings: Double = 1.0,
    @ColumnInfo(defaultValue = "0") val timesCooked: Int = 0,
    val lastCookedAtEpochMs: Long? = null
) {
    fun toModel(): SavedRecipe = SavedRecipe(
        id = UUID.fromString(id),
        title = title,
        summary = summary,
        preferredSlotType = MealSlotType.fromWire(preferredSlotType),
        prepTimeMinutes = prepTimeMinutes,
        calories = calories,
        protein = protein,
        carbs = carbs,
        fat = fat,
        fiber = fiber,
        ingredients = if (ingredientsJson.isBlank()) emptyList() else runCatching {
            DbJson.decodeFromString<List<PlannedIngredient>>(ingredientsJson)
        }.getOrDefault(emptyList()),
        instructions = if (instructionsJson.isBlank()) emptyList() else runCatching {
            DbJson.decodeFromString<List<String>>(instructionsJson)
        }.getOrDefault(emptyList()),
        createdAtEpochMs = createdAtEpochMs,
        servings = servings,
        timesCooked = timesCooked,
        lastCookedAtEpochMs = lastCookedAtEpochMs
    )

    companion object {
        fun fromModel(recipe: SavedRecipe): SavedRecipeEntity = SavedRecipeEntity(
            id = recipe.id.toString(),
            title = recipe.title,
            summary = recipe.summary,
            preferredSlotType = recipe.preferredSlotType.wireValue,
            prepTimeMinutes = recipe.prepTimeMinutes,
            calories = recipe.calories,
            protein = recipe.protein,
            carbs = recipe.carbs,
            fat = recipe.fat,
            fiber = recipe.fiber,
            ingredientsJson = DbJson.encodeToString(recipe.ingredients),
            instructionsJson = DbJson.encodeToString(recipe.instructions),
            createdAtEpochMs = recipe.createdAtEpochMs,
            servings = recipe.servings,
            timesCooked = recipe.timesCooked,
            lastCookedAtEpochMs = recipe.lastCookedAtEpochMs
        )
    }
}



@Entity(tableName = "sync_tombstones", primaryKeys = ["dataset", "id"])
data class SyncTombstoneEntity(
    val dataset: String,
    val id: String,
    val deletedAtEpochMs: Long
)
