package com.youramon.pantrymon.integration

import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryItemDraft
import com.youramon.pantrymon.model.ShelfLife
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PantryUnits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.round

object OpenFoodFactsClient {
    enum class LookupFailure {
        INVALID_BARCODE,
        NOT_FOUND,
        MISSING_DATA,
        RATE_LIMITED,
        SERVER_ERROR,
        NETWORK
    }

    class LookupException(
        val failure: LookupFailure,
        cause: Throwable? = null
    ) : Exception(failure.name, cause)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private const val QUERY_FIELDS =
        "product_name,product_name_de,generic_name,generic_name_de,brands," +
            "quantity,product_quantity,product_quantity_unit,nutriments,categories_tags"

    suspend fun lookup(
        barcode: String,
        client: OkHttpClient = httpClient,
        locale: Locale = Locale.getDefault()
    ): PantryItemDraft = withContext(Dispatchers.IO) {
        val cleanCode = normalizedBarcode(barcode)
            ?: throw LookupException(LookupFailure.INVALID_BARCODE)

        val requestUrl = "https://world.openfoodfacts.org/api/v2/product/$cleanCode.json" +
            "?fields=$QUERY_FIELDS&lc=${locale.language}"
        val request = Request.Builder()
            .url(requestUrl)
            .header("User-Agent", "Pantrymon/1.0 (Android)")
            .build()

        val payload = try {
            client.newCall(request).execute().use { resp ->
                when {
                    resp.code == 404 -> throw LookupException(LookupFailure.NOT_FOUND)
                    resp.code == 429 -> throw LookupException(LookupFailure.RATE_LIMITED)
                    resp.code in 500..599 -> throw LookupException(LookupFailure.SERVER_ERROR)
                    !resp.isSuccessful -> throw LookupException(LookupFailure.SERVER_ERROR)
                }
                resp.body?.string().orEmpty()
            }
        } catch (ex: LookupException) {
            throw ex
        } catch (ex: IOException) {
            throw LookupException(LookupFailure.NETWORK, ex)
        }

        parseProductJson(raw = payload, barcode = cleanCode, locale = locale)
    }

    internal fun normalizedBarcode(raw: String): String? {
        val digitsOnly = raw.trim()
        return digitsOnly.takeIf {
            it.isNotEmpty() && it.length <= 24 && it.all { ch -> ch in '0'..'9' }
        }
    }

    fun parseProductJson(
        raw: String,
        barcode: String,
        locale: Locale = Locale.getDefault()
    ): PantryItemDraft {
        val root = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            ?: throw LookupException(LookupFailure.MISSING_DATA)
        val statusCode = root.readInt("status")
        val productObj = root["product"] as? JsonObject
        if (statusCode == 0 || productObj == null) {
            throw LookupException(LookupFailure.NOT_FOUND)
        }

        val resolvedName = resolveDisplayName(productObj, barcode, locale)
        val (qty, unit) = extractPackageMeasure(productObj) ?: (1.0 to "pcs")
        val nutriments = productObj["nutriments"] as? JsonObject

        val kcalPer100 = nutriments?.let {
            it.readDouble("energy-kcal_100g")
                ?: it.readDouble("energy_100g")?.let { kj -> kj * 0.23900573614 }
        }?.let(::roundOneDecimal)
        val proteinPer100 = nutriments?.readDouble("proteins_100g")?.let(::roundOneDecimal)
        val carbsPer100 = nutriments?.readDouble("carbohydrates_100g")?.let(::roundOneDecimal)
        val fatPer100 = nutriments?.readDouble("fat_100g")?.let(::roundOneDecimal)

        val tagSummary = productObj.readStringList("categories_tags").joinToString(" ") { tag ->
            tag.substringAfter(':').replace('-', ' ').replace('_', ' ')
        }
        val tagsLower = tagSummary.lowercase(Locale.ROOT)
        val nameLower = resolvedName.lowercase(Locale.ROOT)
        val searchBlob = "$tagsLower $nameLower"

        val resolvedCategory = guessCategory(tagsLower).takeIf { it != PantryCategory.OTHER }
            ?: guessCategory(nameLower)

        return PantryItemDraft(
            name = resolvedName,
            quantity = qty,
            unit = PantryUnits.normalize(unit),
            location = guessStorageLocation(searchBlob),
            category = resolvedCategory,
            expiresOn = ShelfLife.estimateExpiry(resolvedCategory, guessStorageLocation(searchBlob)),
            barcode = barcode,
            caloriesPer100g = kcalPer100,
            proteinPer100g = proteinPer100,
            carbsPer100g = carbsPer100,
            fatPer100g = fatPer100,
            selected = true
        )
    }

    private fun resolveDisplayName(
        product: JsonObject,
        barcode: String,
        locale: Locale
    ): String {
        val preferGerman = locale.language.equals("de", ignoreCase = true)
        val candidates = if (preferGerman) {
            listOf(
                product.readString("product_name_de"),
                product.readString("product_name"),
                product.readString("generic_name_de"),
                product.readString("generic_name")
            )
        } else {
            listOf(
                product.readString("product_name"),
                product.readString("generic_name"),
                product.readString("product_name_de")
            )
        }
        val title = candidates.firstOrNull { !it.isNullOrBlank() }
        val mainBrand = product.readString("brands")
            ?.split(',')
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        return when {
            title != null && mainBrand != null && !title.contains(mainBrand, ignoreCase = true) ->
                "$mainBrand $title"
            title != null -> title
            mainBrand != null -> mainBrand
            else -> "Barcode $barcode"
        }
    }

    internal fun extractPackageMeasure(product: JsonObject): Pair<Double, String>? {
        val numericQty = product.readDouble("product_quantity")?.takeIf { it > 0.0 }
        val unitText = PantryUnits.normalize(product.readString("product_quantity_unit"))
        if (numericQty != null && unitText != null) {
            return normalizeMetricScale(numericQty, unitText)
        }

        val rawQuantity = product.readString("quantity") ?: return null
        val match = PACKAGE_REGEX.matchEntire(rawQuantity) ?: return null
        val multiplier = match.groupValues[1].toDoubleOrNull() ?: 1.0
        val singleAmount = match.groupValues[2].replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
        val parsedUnit = PantryUnits.normalize(match.groupValues[3]) ?: return null
        return normalizeMetricScale(multiplier * singleAmount, parsedUnit)
    }

    private fun normalizeMetricScale(amount: Double, unit: String): Pair<Double, String> = when {
        unit == "g" && amount >= 1_000.0 -> (round((amount / 1_000.0) * 100.0) / 100.0) to "kg"
        unit == "ml" && amount >= 1_000.0 -> (round((amount / 1_000.0) * 100.0) / 100.0) to "l"
        else -> (round(amount * 100.0) / 100.0) to unit
    }

    private fun guessStorageLocation(text: String): PantryLocation = when {
        FREEZER_KEYWORDS.any { it in text } -> PantryLocation.FREEZER
        FRIDGE_KEYWORDS.any { it in text } -> PantryLocation.FRIDGE
        else -> PantryLocation.PANTRY
    }

    private fun guessCategory(text: String): PantryCategory = when {
        DAIRY_KEYWORDS.any { it in text } -> PantryCategory.DAIRY
        PROTEIN_KEYWORDS.any { it in text } -> PantryCategory.PROTEIN
        PRODUCE_KEYWORDS.any { it in text } -> PantryCategory.PRODUCE
        GRAIN_KEYWORDS.any { it in text } -> PantryCategory.GRAINS
        CANNED_KEYWORDS.any { it in text } -> PantryCategory.CANNED_DRY
        SPICE_KEYWORDS.any { it in text } -> PantryCategory.SPICES_CONDIMENTS
        DRINK_KEYWORDS.any { it in text } -> PantryCategory.BEVERAGES
        SNACK_KEYWORDS.any { it in text } -> PantryCategory.SNACKS
        else -> PantryCategory.OTHER
    }

    private fun roundOneDecimal(value: Double): Double = round(value * 10.0) / 10.0

    private fun JsonObject.readString(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.readStringList(key: String): List<String> =
        (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

    private fun JsonObject.readInt(key: String): Int? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return prim.intOrNull ?: prim.contentOrNull?.trim()?.toIntOrNull()
    }

    private fun JsonObject.readDouble(key: String): Double? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return (prim.doubleOrNull ?: prim.contentOrNull?.trim()?.replace(',', '.')?.toDoubleOrNull())
            ?.takeIf { it.isFinite() }
    }

    private val PACKAGE_REGEX =
        Regex("""^\s*(?:(\d+)\s*[x×*]\s*)?([0-9]+(?:[.,][0-9]+)?)\s*([a-zA-ZäöüÄÖÜß]+)\s*$""")

    private val FREEZER_KEYWORDS = listOf("frozen", "ice cream", "tiefkühl", "gefrier", "surgel")
    private val FRIDGE_KEYWORDS = listOf(
        "dairy", "milk", "yogurt", "yoghurt", "skyr", "quark", "cheese", "butter",
        "tofu", "fresh", "meat", "chicken", "fish", "salmon", "milch", "joghurt",
        "käse", "frisch", "hähnchen", "fleisch", "lachs", "eier", "refrigerated"
    )
    private val DAIRY_KEYWORDS = listOf(
        "dairy", "milk", "yogurt", "yoghurt", "skyr", "quark", "cheese", "butter",
        "cream", "milch", "käse", "joghurt"
    )
    private val PROTEIN_KEYWORDS = listOf(
        "meat", "chicken", "beef", "pork", "turkey", "fish", "salmon", "tuna",
        "tofu", "tempeh", "seitan", "whey", "protein", "fleisch", "hähnchen", "fisch", "eier"
    )
    private val PRODUCE_KEYWORDS = listOf(
        "fruit", "vegetable", "produce", "apple", "banana", "berry", "spinach",
        "tomato", "broccoli", "carrot", "obst", "gemüse"
    )
    private val GRAIN_KEYWORDS = listOf(
        "grain", "oat", "rice", "pasta", "bread", "flour", "cereal", "noodle",
        "hafer", "reis", "nudeln", "brot", "mehl"
    )
    private val CANNED_KEYWORDS = listOf(
        "canned", "bean", "chickpea", "lentil", "legume", "dose", "bohnen", "linsen", "kichererbsen"
    )
    private val SPICE_KEYWORDS = listOf(
        "spice", "herb", "sauce", "oil", "vinegar", "mustard", "soy", "gewürz", "soße", "öl", "essig"
    )
    private val DRINK_KEYWORDS = listOf(
        "beverage", "drink", "water", "juice", "tea", "coffee", "saft", "kaffee", "tee", "getränk"
    )
    private val SNACK_KEYWORDS = listOf(
        "snack", "chocolate", "cookie", "bar", "nut", "almond", "schokolade", "keks", "nuss"
    )
}
