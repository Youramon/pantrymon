package com.youramon.pantrymon.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.round

@Serializable
enum class PantryLocation(val wireValue: String) {
    @SerialName("fridge") FRIDGE("fridge"),
    @SerialName("freezer") FREEZER("freezer"),
    @SerialName("pantry") PANTRY("pantry");

    companion object {
        fun fromWire(raw: String?): PantryLocation {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT) ?: return PANTRY
            return when (normalized) {
                "fridge", "refrigerator", "kühlschrank", "kuhlschrank", "kuehlschrank", "chilled" -> FRIDGE
                "freezer", "frozen", "gefrierfach", "tiefkühlfach", "tiefkuhlfach", "tiefkuehlfach", "tiefkühl" -> FREEZER
                "pantry", "shelf", "cupboard", "vorrat", "regal", "speisekammer", "dry" -> PANTRY
                else -> PANTRY
            }
        }
    }
}

@Serializable
enum class PantryCategory(val wireValue: String) {
    @SerialName("produce") PRODUCE("produce"),
    @SerialName("protein") PROTEIN("protein"),
    @SerialName("dairy") DAIRY("dairy"),
    @SerialName("grains") GRAINS("grains"),
    @SerialName("canned_dry") CANNED_DRY("canned_dry"),
    @SerialName("spices_condiments") SPICES_CONDIMENTS("spices_condiments"),
    @SerialName("beverages") BEVERAGES("beverages"),
    @SerialName("snacks") SNACKS("snacks"),
    @SerialName("other") OTHER("other");

    companion object {
        fun fromWire(raw: String?): PantryCategory {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT)?.replace('-', '_')?.replace(' ', '_') ?: return OTHER
            return when (normalized) {
                "produce", "fruit", "fruits", "vegetable", "vegetables", "obst", "gemüse", "gemuse" -> PRODUCE
                "protein", "meat", "poultry", "fish", "seafood", "tofu", "fleisch", "fisch", "proteine" -> PROTEIN
                "dairy", "milk", "cheese", "yogurt", "eggs", "milchprodukte", "käse", "kase", "eier" -> DAIRY
                "grains", "bread", "pasta", "rice", "bakery", "getreide", "brot", "nudeln", "reis" -> GRAINS
                "canned_dry", "canned", "dry", "legumes", "beans", "konserven", "trockenwaren", "hülsenfrüchte" -> CANNED_DRY
                "spices_condiments", "spices", "condiments", "sauce", "sauces", "oil", "gewürze", "gewurze", "soßen" -> SPICES_CONDIMENTS
                "beverages", "drinks", "drink", "beverage", "getränke", "getranke" -> BEVERAGES
                "snacks", "sweets", "snack", "süßigkeiten" -> SNACKS
                else -> OTHER
            }
        }
    }
}

enum class PantryFreshness {
    EXPIRED,
    EXPIRING_SOON,
    FRESH,
    NONE
}

@Serializable
data class PantryItem(
    @Serializable(with = UuidSerializer::class)
    val id: UUID = UUID.randomUUID(),
    val name: String,
    val quantity: Double? = null,
    val unit: String? = null,
    val location: PantryLocation = PantryLocation.PANTRY,
    val category: PantryCategory = PantryCategory.OTHER,
    val expiresOn: String? = null,
    val notes: String? = null,
    val barcode: String? = null,
    val caloriesPer100g: Double? = null,
    val proteinPer100g: Double? = null,
    val carbsPer100g: Double? = null,
    val fatPer100g: Double? = null,
    @Serializable(with = InstantSerializer::class)
    val addedAt: Instant = Instant.now(),
    @Serializable(with = InstantSerializer::class)
    val updatedAt: Instant = Instant.now()
) {
    fun normalizedName(): String = normalizeIngredientName(name)

    fun daysUntilExpiry(today: LocalDate = LocalDate.now()): Long? {
        val parsed = parseExpiryDate() ?: return null
        return ChronoUnit.DAYS.between(today, parsed)
    }

    fun freshness(today: LocalDate = LocalDate.now()): PantryFreshness {
        val days = daysUntilExpiry(today) ?: return PantryFreshness.NONE
        return when {
            days < 0L -> PantryFreshness.EXPIRED
            days <= 3L -> PantryFreshness.EXPIRING_SOON
            else -> PantryFreshness.FRESH
        }
    }

    fun parseExpiryDate(): LocalDate? = expiresOn?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
        runCatching { LocalDate.parse(raw, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull()
    }

    fun formattedQuantity(): String? = PantryUnits.formatQuantity(quantity, unit)

    companion object {
        private val WHITESPACE = Regex("\\s+")

        fun normalizeIngredientName(raw: String): String =
            raw.trim()
                .lowercase(Locale.ROOT)
                .replace(WHITESPACE, " ")
    }
}

data class PantryItemDraft(
    val name: String,
    val quantity: Double? = null,
    val unit: String? = null,
    val location: PantryLocation = PantryLocation.PANTRY,
    val category: PantryCategory = PantryCategory.OTHER,
    val expiresOn: String? = null,
    val notes: String? = null,
    val barcode: String? = null,
    val caloriesPer100g: Double? = null,
    val proteinPer100g: Double? = null,
    val carbsPer100g: Double? = null,
    val fatPer100g: Double? = null,
    val selected: Boolean = true
) {
    fun toPantryItem(now: Instant = Instant.now()): PantryItem = PantryItem(
        name = name.trim(),
        quantity = quantity?.takeIf { it.isFinite() && it > 0.0 },
        unit = PantryUnits.normalize(unit),
        location = location,
        category = category,
        expiresOn = expiresOn?.trim()?.takeIf { it.isNotEmpty() },
        notes = notes?.trim()?.takeIf { it.isNotEmpty() },
        barcode = barcode?.trim()?.takeIf { it.isNotEmpty() },
        caloriesPer100g = caloriesPer100g?.takeIf { it.isFinite() && it >= 0.0 },
        proteinPer100g = proteinPer100g?.takeIf { it.isFinite() && it >= 0.0 },
        carbsPer100g = carbsPer100g?.takeIf { it.isFinite() && it >= 0.0 },
        fatPer100g = fatPer100g?.takeIf { it.isFinite() && it >= 0.0 },
        addedAt = now,
        updatedAt = now
    )
}

object PantryUnits {
    sealed interface SubtractionResult {
        data class Remaining(val quantity: Double, val unit: String?) : SubtractionResult
        data object Depleted : SubtractionResult
        data object Incompatible : SubtractionResult
    }

    private val UNIT_ALIASES = mapOf(
        "g" to "g",
        "gr" to "g",
        "gram" to "g",
        "grams" to "g",
        "gramm" to "g",
        "kg" to "kg",
        "kilogram" to "kg",
        "kilograms" to "kg",
        "kilogramm" to "kg",
        "ml" to "ml",
        "milliliter" to "ml",
        "milliliters" to "ml",
        "millilitre" to "ml",
        "l" to "l",
        "lt" to "l",
        "liter" to "l",
        "liters" to "l",
        "litre" to "l",
        "litres" to "l",
        "pcs" to "pcs",
        "pc" to "pcs",
        "piece" to "pcs",
        "pieces" to "pcs",
        "stück" to "pcs",
        "stueck" to "pcs",
        "stk" to "pcs",
        "st" to "pcs",
        "count" to "pcs",
        "unit" to "pcs",
        "units" to "pcs",
        "x" to "pcs",
        "cans" to "cans",
        "can" to "cans",
        "dose" to "cans",
        "dosen" to "cans",
        "tin" to "cans",
        "tins" to "cans",
        "pack" to "pack",
        "packs" to "pack",
        "package" to "pack",
        "packages" to "pack",
        "pkg" to "pack",
        "pkt" to "pack",
        "packung" to "pack",
        "packungen" to "pack",
        "pck" to "pack",
        "beutel" to "pack",
        "bag" to "pack",
        "bags" to "pack",
        "bottle" to "bottle",
        "bottles" to "bottle",
        "flasche" to "bottle",
        "flaschen" to "bottle",
        "jar" to "jar",
        "jars" to "jar",
        "glas" to "jar",
        "gläser" to "jar",
        "bunch" to "bunch",
        "bunches" to "bunch",
        "bund" to "bunch",
        "tbsp" to "tbsp",
        "el" to "tbsp",
        "esslöffel" to "tbsp",
        "tsp" to "tsp",
        "tl" to "tsp",
        "teelöffel" to "tsp",
        "cup" to "cup",
        "cups" to "cup",
        "tasse" to "cup",
        "tassen" to "cup",
        "oz" to "oz",
        "ounce" to "oz",
        "ounces" to "oz",
        "lb" to "lb",
        "lbs" to "lb",
        "pound" to "lb",
        "pounds" to "lb"
    )

    private val MASS_TO_GRAMS = mapOf("g" to 1.0, "kg" to 1_000.0, "oz" to 28.349523125, "lb" to 453.59237)
    private val VOLUME_TO_ML = mapOf("ml" to 1.0, "l" to 1_000.0)

    fun normalize(raw: String?): String? {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
        if (cleaned.isEmpty()) return null
        return UNIT_ALIASES[cleaned] ?: cleaned
    }

    fun stepFor(unit: String?): Double = when (normalize(unit)) {
        "g" -> 50.0
        "ml" -> 100.0
        "kg", "l", "lb" -> 0.5
        else -> 1.0
    }

    fun combineQuantities(
        q1: Double?,
        u1: String?,
        q2: Double?,
        u2: String?
    ): Pair<Double, String>? {
        if (q1 == null || q2 == null || !q1.isFinite() || !q2.isFinite() || q1 < 0.0 || q2 < 0.0) return null
        val norm1 = normalize(u1) ?: return null
        val norm2 = normalize(u2) ?: return null
        if (norm1 == norm2) {
            return formatCombined(q1 + q2, norm1)
        }
        if (norm1 in setOf("g", "kg") && norm2 in setOf("g", "kg")) {
            val totalGrams = q1 * MASS_TO_GRAMS.getValue(norm1) + q2 * MASS_TO_GRAMS.getValue(norm2)
            return if (totalGrams >= 1_000.0) {
                roundClean(totalGrams / 1_000.0) to "kg"
            } else {
                roundClean(totalGrams) to "g"
            }
        }
        if (norm1 in VOLUME_TO_ML && norm2 in VOLUME_TO_ML) {
            val totalMl = q1 * VOLUME_TO_ML.getValue(norm1) + q2 * VOLUME_TO_ML.getValue(norm2)
            return if (totalMl >= 1_000.0) {
                roundClean(totalMl / 1_000.0) to "l"
            } else {
                roundClean(totalMl) to "ml"
            }
        }
        if (norm1 in setOf("oz", "lb") && norm2 in setOf("oz", "lb")) {
            val totalOz = (q1 * MASS_TO_GRAMS.getValue(norm1) + q2 * MASS_TO_GRAMS.getValue(norm2)) / MASS_TO_GRAMS.getValue("oz")
            return if (totalOz >= 16.0) {
                roundClean(totalOz / 16.0) to "lb"
            } else {
                roundClean(totalOz) to "oz"
            }
        }
        return null
    }

    private fun formatCombined(total: Double, unit: String): Pair<Double, String> = when {
        unit == "g" && total >= 1_000.0 -> roundClean(total / 1_000.0) to "kg"
        unit == "ml" && total >= 1_000.0 -> roundClean(total / 1_000.0) to "l"
        else -> roundClean(total) to unit
    }

    fun subtractQuantity(
        currentQty: Double?,
        currentUnit: String?,
        usedQty: Double?,
        usedUnit: String?
    ): SubtractionResult {
        if (currentQty == null || !currentQty.isFinite()) return SubtractionResult.Incompatible
        if (usedQty == null || !usedQty.isFinite()) return SubtractionResult.Incompatible
        if (usedQty <= 0.0) return SubtractionResult.Remaining(roundClean(currentQty), normalize(currentUnit))

        val curNorm = normalize(currentUnit)
        val useNorm = normalize(usedUnit) ?: curNorm

        if (curNorm == null && useNorm == null) {
            val rem = currentQty - usedQty
            return if (rem <= EPSILON) SubtractionResult.Depleted
            else SubtractionResult.Remaining(roundClean(rem), null)
        }
        if (curNorm == null || useNorm == null) return SubtractionResult.Incompatible

        if (curNorm == useNorm) {
            val rem = currentQty - usedQty
            return if (rem <= EPSILON) SubtractionResult.Depleted
            else SubtractionResult.Remaining(roundClean(rem), curNorm)
        }
        if (curNorm in MASS_TO_GRAMS && useNorm in MASS_TO_GRAMS) {
            val remGrams = currentQty * MASS_TO_GRAMS.getValue(curNorm) - usedQty * MASS_TO_GRAMS.getValue(useNorm)
            if (remGrams <= EPSILON) return SubtractionResult.Depleted
            return when {
                curNorm in setOf("oz", "lb") -> {
                    val remOz = remGrams / MASS_TO_GRAMS.getValue("oz")
                    if (curNorm == "lb" && remOz >= 16.0) {
                        SubtractionResult.Remaining(roundClean(remOz / 16.0), "lb")
                    } else {
                        SubtractionResult.Remaining(roundClean(remOz), "oz")
                    }
                }
                remGrams >= 1_000.0 -> SubtractionResult.Remaining(roundClean(remGrams / 1_000.0), "kg")
                else -> SubtractionResult.Remaining(roundClean(remGrams), "g")
            }
        }
        if (curNorm in VOLUME_TO_ML && useNorm in VOLUME_TO_ML) {
            val remMl = currentQty * VOLUME_TO_ML.getValue(curNorm) - usedQty * VOLUME_TO_ML.getValue(useNorm)
            if (remMl <= EPSILON) return SubtractionResult.Depleted
            return if (remMl >= 1_000.0) {
                SubtractionResult.Remaining(roundClean(remMl / 1_000.0), "l")
            } else {
                SubtractionResult.Remaining(roundClean(remMl), "ml")
            }
        }
        return SubtractionResult.Incompatible
    }

    fun formatQuantity(quantity: Double?, unit: String?): String? {
        val q = quantity?.takeIf { it.isFinite() && it >= 0.0 } ?: return unit?.takeIf { it.isNotBlank() }
        val numberStr = if (abs(q - round(q)) < 0.01) {
            round(q).toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", q).trimEnd('0').trimEnd('.')
        }
        val normUnit = normalize(unit)
        return if (normUnit.isNullOrEmpty()) numberStr else "$numberStr $normUnit"
    }

    private fun roundClean(value: Double): Double = round(value * 100.0) / 100.0

    private const val EPSILON = 1e-6
}

data class UnmatchedPantryDeduction(
    val pantryItemId: UUID,
    val pantryItemName: String,
    val currentQuantity: Double?,
    val currentUnit: String?,
    val recipeIngredientName: String,
    val recipeAmount: Double?,
    val recipeUnit: String?,
    val recipeGrams: Double?,
    val suggestedDeductQty: Double? = null
)

data class PantryDeductionResult(
    val modifiedCount: Int,
    val estimatedConversions: List<String> = emptyList(),
    val skippedUnitMismatches: List<UnmatchedPantryDeduction> = emptyList()
) {
    val anyModified: Boolean get() = modifiedCount > 0
}

