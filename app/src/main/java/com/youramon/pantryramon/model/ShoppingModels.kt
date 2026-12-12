package com.youramon.pantryramon.model

import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.UUID

@Serializable
data class ShoppingItem(
    @Serializable(with = UuidSerializer::class)
    val id: UUID = UUID.randomUUID(),
    val name: String,
    val quantity: Double? = null,
    val unit: String? = null,
    val category: PantryCategory = PantryCategory.OTHER,
    val targetLocation: PantryLocation = PantryLocation.PANTRY,
    val checked: Boolean = false,
    val sourceRecipeTitle: String? = null,
    /** Reserved for V2 recipe tracker integration; null in V1. */
    @Serializable(with = UuidSerializer::class)
    val sourceRecipeId: UUID? = null,
    val notes: String? = null,
    val barcode: String? = null,
    val caloriesPer100g: Double? = null,
    val proteinPer100g: Double? = null,
    val carbsPer100g: Double? = null,
    val fatPer100g: Double? = null,
    @Serializable(with = InstantSerializer::class)
    val createdAt: Instant = Instant.now(),
    @Serializable(with = InstantSerializer::class)
    val updatedAt: Instant = Instant.now()
) {
    fun normalizedName(): String = PantryItem.normalizeIngredientName(name)

    fun formattedQuantity(): String? = PantryUnits.formatQuantity(quantity, unit)

    fun toPantryDraft(): PantryItemDraft = PantryItemDraft(
        name = name,
        quantity = quantity,
        unit = unit,
        location = targetLocation,
        category = category,
        notes = notes,
        barcode = barcode,
        caloriesPer100g = caloriesPer100g,
        proteinPer100g = proteinPer100g,
        carbsPer100g = carbsPer100g,
        fatPer100g = fatPer100g,
        selected = true
    )
}

data class ShoppingItemDraft(
    val name: String,
    val quantity: Double? = null,
    val unit: String? = null,
    val category: PantryCategory = PantryCategory.OTHER,
    val targetLocation: PantryLocation = PantryLocation.PANTRY,
    val sourceRecipeTitle: String? = null,
    val sourceRecipeId: UUID? = null,
    val notes: String? = null,
    val selected: Boolean = true
) {
    fun toShoppingItem(now: Instant = Instant.now()): ShoppingItem = ShoppingItem(
        name = name.trim(),
        quantity = quantity?.takeIf { it.isFinite() && it > 0.0 },
        unit = PantryUnits.normalize(unit),
        category = category,
        targetLocation = targetLocation,
        checked = false,
        sourceRecipeTitle = sourceRecipeTitle?.trim()?.takeIf { it.isNotEmpty() },
        sourceRecipeId = sourceRecipeId,
        notes = notes?.trim()?.takeIf { it.isNotEmpty() },
        createdAt = now,
        updatedAt = now
    )
}
