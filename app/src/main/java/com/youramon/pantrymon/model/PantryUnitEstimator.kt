package com.youramon.pantrymon.model

import java.util.Locale
import kotlin.math.round

data class EstimatedSubtraction(
    val result: PantryUnits.SubtractionResult,
    val convertedUsedQty: Double,
    val convertedUsedUnit: String,
    val gramsPerPiece: Double
)

object PantryUnitEstimator {
    private val MASS_TO_GRAMS = mapOf(
        "g" to 1.0,
        "kg" to 1_000.0,
        "oz" to 28.349523125,
        "lb" to 453.59237
    )

    private val EXCLUDED_SUBSTRINGS = listOf(
        "sauce", "sosse", "mark", "paste", "saft", "juice",
        "chips", "starke", "starch", "pulver", "powder", "mehl", "flour",
        "milch", "milk", "nudeln", "pasta", "flocken", "flakes", "suppe", "soup",
        "pesto", "ketchup", "marmelade", "konfiture", "jam", "essig", "vinegar",
        "sirup", "syrup", "puree"
    )

    private val PIECE_WEIGHTS_GRAMS: List<Pair<String, Double>> = buildMap {
        // Vegetables (DE + EN)
        put("karotte", 90.0); put("karotten", 90.0)
        put("mohre", 90.0); put("mohren", 90.0)
        put("mohrrube", 90.0); put("mohrruben", 90.0)
        put("carrot", 90.0); put("carrots", 90.0)

        put("kartoffel", 150.0); put("kartoffeln", 150.0)
        put("potato", 150.0); put("potatoes", 150.0)

        put("susskartoffel", 250.0); put("susskartoffeln", 250.0)
        put("sweet potato", 250.0); put("sweet potatoes", 250.0)

        put("zwiebel", 120.0); put("zwiebeln", 120.0)
        put("rote zwiebel", 120.0); put("rote zwiebeln", 120.0)
        put("onion", 120.0); put("onions", 120.0)

        put("schalotte", 35.0); put("schalotten", 35.0)
        put("shallot", 35.0); put("shallots", 35.0)

        put("fruhlingszwiebel", 25.0); put("fruhlingszwiebeln", 25.0)
        put("lauchzwiebel", 25.0); put("lauchzwiebeln", 25.0)
        put("spring onion", 25.0); put("spring onions", 25.0)
        put("green onion", 25.0); put("green onions", 25.0)
        put("scallion", 25.0); put("scallions", 25.0)

        put("knoblauchzehe", 5.0); put("knoblauchzehen", 5.0)
        put("garlic clove", 5.0); put("garlic cloves", 5.0)

        put("cherrytomate", 15.0); put("cherrytomaten", 15.0)
        put("kirschtomate", 15.0); put("kirschtomaten", 15.0)
        put("cocktailtomate", 15.0); put("cocktailtomaten", 15.0)
        put("cherry tomato", 15.0); put("cherry tomatoes", 15.0)

        put("tomate", 120.0); put("tomaten", 120.0)
        put("rispentomate", 120.0); put("rispentomaten", 120.0)
        put("tomato", 120.0); put("tomatoes", 120.0)

        put("paprika", 160.0); put("gemusepaprika", 160.0)
        put("bell pepper", 160.0); put("bell peppers", 160.0)
        put("red pepper", 160.0); put("yellow pepper", 160.0); put("green pepper", 160.0)

        put("minigurke", 90.0); put("minigurken", 90.0)
        put("snackgurke", 90.0); put("snackgurken", 90.0)
        put("mini cucumber", 90.0); put("mini cucumbers", 90.0)

        put("gurke", 350.0); put("gurken", 350.0)
        put("salatgurke", 350.0); put("schlangengurke", 350.0)
        put("cucumber", 350.0); put("cucumbers", 350.0)

        put("zucchini", 250.0); put("courgette", 250.0); put("courgettes", 250.0)
        put("aubergine", 300.0); put("auberginen", 300.0); put("eggplant", 300.0); put("eggplants", 300.0)
        put("avocado", 180.0); put("avocados", 180.0)

        put("lauch", 220.0); put("porree", 220.0); put("leek", 220.0); put("leeks", 220.0)
        put("brokkoli", 400.0); put("broccoli", 400.0)
        put("blumenkohl", 700.0); put("cauliflower", 700.0)
        put("kohlrabi", 250.0)
        put("fenchel", 250.0); put("fennel", 250.0)

        put("champignon", 25.0); put("champignons", 25.0)
        put("mushroom", 25.0); put("mushrooms", 25.0)
        put("radieschen", 20.0); put("radish", 20.0); put("radishes", 20.0)

        put("chili", 15.0); put("chilischote", 15.0); put("chilischoten", 15.0)
        put("chili pepper", 15.0); put("chili peppers", 15.0)

        put("stangensellerie", 45.0); put("staudensellerie", 45.0)
        put("celery stalk", 45.0); put("celery stalks", 45.0)

        // Fruits (DE + EN)
        put("banane", 120.0); put("bananen", 120.0)
        put("banana", 120.0); put("bananas", 120.0)

        put("apfel", 180.0); put("apple", 180.0); put("apples", 180.0)
        put("birne", 180.0); put("birnen", 180.0); put("pear", 180.0); put("pears", 180.0)
        put("orange", 180.0); put("orangen", 180.0); put("oranges", 180.0)
        put("mandarine", 80.0); put("mandarinen", 80.0)
        put("clementine", 80.0); put("clementinen", 80.0); put("clementines", 80.0)
        put("tangerine", 80.0); put("tangerines", 80.0)

        put("zitrone", 100.0); put("zitronen", 100.0); put("lemon", 100.0); put("lemons", 100.0)
        put("limette", 65.0); put("limetten", 65.0); put("lime", 65.0); put("limes", 65.0)
        put("kiwi", 75.0); put("kiwis", 75.0)

        put("pfirsich", 150.0); put("pfirsiche", 150.0); put("peach", 150.0); put("peaches", 150.0)
        put("nektarine", 150.0); put("nektarinen", 150.0); put("nectarine", 150.0); put("nectarines", 150.0)
        put("mango", 300.0); put("mangos", 300.0); put("mangoes", 300.0)
        put("pflaume", 50.0); put("pflaumen", 50.0)
        put("zwetschge", 50.0); put("zwetschgen", 50.0)
        put("plum", 50.0); put("plums", 50.0)

        // Eggs, Bakery, Protein, Dairy
        put("ei", 60.0); put("eier", 60.0)
        put("egg", 60.0); put("eggs", 60.0)

        put("brotchen", 65.0); put("semmel", 65.0); put("semmeln", 65.0)
        put("bread roll", 65.0); put("bread rolls", 65.0)

        put("toast", 35.0); put("toastbrot", 35.0)
        put("scheibe brot", 35.0); put("bread slice", 35.0); put("bread slices", 35.0)

        put("tortilla", 60.0); put("tortillas", 60.0)
        put("wrap", 60.0); put("wraps", 60.0)

        put("burgerbrotchen", 60.0); put("burger bun", 60.0); put("burger buns", 60.0)

        put("hahnchenbrust", 180.0); put("hahnchenbrustfilet", 180.0)
        put("chicken breast", 180.0); put("chicken breasts", 180.0)

        put("lachsfilet", 150.0); put("salmon fillet", 150.0); put("salmon fillets", 150.0)
        put("mozzarella", 125.0)

        put("wurstchen", 100.0); put("wiener", 100.0); put("bratwurst", 100.0); put("bratwurste", 100.0)
        put("sausage", 100.0); put("sausages", 100.0)
    }.entries.map { it.key to it.value }.sortedByDescending { it.first.length }

    fun gramsPerPiece(rawName: String): Double? {
        val rawLower = rawName.trim().lowercase(Locale.ROOT)
        if (rawLower.isEmpty()) return null

        val normalized = normalizeName(rawLower)
        if (normalized.isEmpty()) return null
        if (isExcluded(rawLower, normalized)) return null

        // 1. Exact match
        PIECE_WEIGHTS_GRAMS.firstOrNull { it.first == normalized }?.let { return it.second }

        val words = normalized.split(' ').filter { it.isNotEmpty() }
        // 2. Whole-word / phrase match (sorted longest-first so e.g. "cherrytomaten" beats "tomaten")
        val padded = " $normalized "
        PIECE_WEIGHTS_GRAMS.firstOrNull { (key, _) ->
            padded.contains(" $key ")
        }?.let { return it.second }

        // 3. Suffix match on any token only for safe keys length >= 4 (prevents "ei" matching "reis" and "lauch" matching "knoblauch")
        val suffixCandidates = words.filterNot { it in EXCLUDED_SUFFIX_TOKENS }
        PIECE_WEIGHTS_GRAMS.firstOrNull { (key, _) ->
            key.length >= 4 && !key.contains(' ') && key !in NON_SUFFIX_KEYS &&
                suffixCandidates.any { it.endsWith(key) }
        }?.let { return it.second }

        return null
    }

    private val NON_SUFFIX_KEYS = setOf(
        "lauch", "apple", "apples", "pear", "pears", "lime", "limes",
        "plum", "plums", "orange", "oranges", "wrap", "wraps", "toast"
    )

    private val EXCLUDED_SUFFIX_TOKENS = setOf(
        "knoblauch", "schnittlauch", "barlauch", "baerlauch",
        "pineapple", "granatapfel", "erdapfel", "spearmint"
    )

    fun subtractQuantityWithEstimate(
        itemName: String,
        currentQty: Double?,
        currentUnit: String?,
        usedQty: Double?,
        usedUnit: String?
    ): EstimatedSubtraction? {
        if (currentQty == null || !currentQty.isFinite() || currentQty <= 0.0) return null
        if (usedQty == null || !usedQty.isFinite() || usedQty <= 0.0) return null
        val gPerPiece = gramsPerPiece(itemName) ?: return null

        val curNorm = PantryUnits.normalize(currentUnit)
        val useNorm = PantryUnits.normalize(usedUnit)

        if (curNorm == "pcs" && useNorm in MASS_TO_GRAMS) {
            val usedGrams = usedQty * MASS_TO_GRAMS.getValue(useNorm!!)
            val estimatedPieces = maxOf(0.5, round((usedGrams / gPerPiece) * 2.0) / 2.0)
            val sub = PantryUnits.subtractQuantity(currentQty, "pcs", estimatedPieces, "pcs")
            if (sub != PantryUnits.SubtractionResult.Incompatible) {
                return EstimatedSubtraction(
                    result = sub,
                    convertedUsedQty = estimatedPieces,
                    convertedUsedUnit = "pcs",
                    gramsPerPiece = gPerPiece
                )
            }
        }

        if (curNorm in MASS_TO_GRAMS && useNorm == "pcs") {
            val estimatedGrams = maxOf(1.0, round(usedQty * gPerPiece))
            val sub = PantryUnits.subtractQuantity(currentQty, curNorm, estimatedGrams, "g")
            if (sub != PantryUnits.SubtractionResult.Incompatible) {
                return EstimatedSubtraction(
                    result = sub,
                    convertedUsedQty = estimatedGrams,
                    convertedUsedUnit = "g",
                    gramsPerPiece = gPerPiece
                )
            }
        }

        return null
    }

    private fun isExcluded(rawLower: String, normalized: String): Boolean {
        if (EXCLUDED_SUBSTRINGS.any { normalized.contains(it) }) return true
        val rawTokens = rawLower.replace(Regex("[^\\p{L}\\p{Nd}]+"), " ").split(' ').filter { it.isNotEmpty() }
        val normTokens = normalized.split(' ').filter { it.isNotEmpty() }
        if (rawTokens.any { it == "öl" || it.endsWith("öl") }) return true
        if (normTokens.any { it == "oil" || it.endsWith("oil") || it == "oel" || it.endsWith("oel") || it == "mus" || it.endsWith("mus") }) return true
        return false
    }

    private fun normalizeName(rawLower: String): String = rawLower
        .replace("ä", "a")
        .replace("ö", "o")
        .replace("ü", "u")
        .replace("ß", "ss")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")
}
