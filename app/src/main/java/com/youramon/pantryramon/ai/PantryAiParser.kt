package com.youramon.pantryramon.ai

import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.PantryItemDraft
import com.youramon.pantryramon.model.PantryLocation
import com.youramon.pantryramon.model.PantryUnits
import com.youramon.pantryramon.model.ShoppingItemDraft
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object PantryAiParser {

    fun pantryTextPrompt(description: String, today: LocalDate = LocalDate.now()): String = """
        Extract all purchased or available food items from the user's text for a local pantry inventory.
        Today's date is ${today.format(DateTimeFormatter.ISO_LOCAL_DATE)}.

        Input:
        $description

        Respond ONLY with valid JSON:
        {"items":[{"name":"Chicken breast","quantity":500,"unit":"g","location":"fridge","category":"protein","expires_in_days":4,"notes":null}]}

        Rules:
        - Keep item names concise and in the user's language (German if input is German, English if English).
        - quantity: positive number or null.
        - unit: short unit ("g","kg","ml","l","pcs","cans","pack","bottle","jar","bunch","oz","lb") or null.
        - location: "fridge", "freezer", or "pantry".
        - category: "produce", "protein", "dairy", "grains", "canned_dry", "spices_condiments", "beverages", "snacks", or "other".
        - expires_in_days: optional integer (1..3650) for perishable items, or null.
        - If no food items are found, return {"items":[]}.
    """.trimIndent()

    fun pantryImagePrompt(note: String?, today: LocalDate = LocalDate.now()): String = buildString {
        append(
            """
            Analyze the provided image(s) for a local kitchen pantry inventory.
            Images may show a supermarket receipt (Kassenbon), groceries, or an open fridge/shelf.
            Today's date is ${today.format(DateTimeFormatter.ISO_LOCAL_DATE)}.

            Respond ONLY with valid JSON:
            {"items":[{"name":"Whole Milk","quantity":1,"unit":"l","location":"fridge","category":"dairy","expires_in_days":7,"notes":null}]}

            Rules:
            - On receipts: extract only edible food/drink items (skip bags, Pfand/deposit, toiletries, taxes, totals). Expand abbreviated names clearly in the receipt's language.
            - On fridge/grocery photos: list each visible food item once.
            - quantity: positive number if known, else null.
            - unit: short unit ("g","kg","ml","l","pcs","cans","pack","bottle","jar","bunch","oz","lb") or null.
            - location: "fridge", "freezer", or "pantry".
            - category: "produce", "protein", "dairy", "grains", "canned_dry", "spices_condiments", "beverages", "snacks", or "other".
            - expires_in_days: optional integer (1..3650) for fresh items, else null.
            - If nothing edible is found, return {"items":[]}.
            """.trimIndent()
        )
        if (!note.isNullOrBlank()) {
            append("\n\nUser note: ${note.trim()}")
        }
    }

    fun shoppingTextPrompt(description: String): String = """
        Extract all grocery shopping items from the user's message for a supermarket shopping list.

        Input:
        $description

        Respond ONLY with valid JSON:
        {"items":[{"name":"Oat Milk","quantity":2,"unit":"l","category":"beverages","target_location":"fridge","notes":null}]}

        Rules:
        - Keep item names concise and in the user's language (German if input is German, English if English).
        - quantity: positive number or null.
        - unit: short unit ("g","kg","ml","l","pcs","cans","pack","bottle","jar","bunch","oz","lb") or null.
        - category: "produce", "protein", "dairy", "grains", "canned_dry", "spices_condiments", "beverages", "snacks", or "other".
        - target_location: where the item goes after shopping ("fridge", "freezer", or "pantry").
        - If nothing is found, return {"items":[]}.
    """.trimIndent()

    fun parsePantryItems(raw: String, today: LocalDate = LocalDate.now()): List<PantryItemDraft> {
        val array = extractItemsArray(stripMarkdownFences(raw)) ?: throw AiError.InvalidResponse
        val drafts = array.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val name = readString(obj["name"])?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val qty = readNumber(obj["quantity"])?.takeIf { it > 0.0 }
            val unit = PantryUnits.normalize(readString(obj["unit"]))
            val location = PantryLocation.fromWire(readString(obj["location"]))
            val category = PantryCategory.fromWire(readString(obj["category"]))
            val explicitExpiry = readString(obj["expires_on"])?.let(::validIsoDateOrNull)
            val days = readNumber(obj["expires_in_days"])?.toLong()?.takeIf { it in 1L..3_650L }
            val expiresOn = explicitExpiry ?: days?.let {
                today.plusDays(it).format(DateTimeFormatter.ISO_LOCAL_DATE)
            }
            val notes = readString(obj["notes"])?.trim()?.takeIf { it.isNotEmpty() }
            PantryItemDraft(
                name = name,
                quantity = qty,
                unit = unit,
                location = location,
                category = category,
                expiresOn = expiresOn,
                notes = notes
            )
        }
        if (drafts.isEmpty()) throw AiError.InvalidResponse
        return drafts
    }

    fun parseShoppingItems(raw: String): List<ShoppingItemDraft> {
        val array = extractItemsArray(stripMarkdownFences(raw)) ?: throw AiError.InvalidResponse
        val drafts = array.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val name = readString(obj["name"])?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val qty = readNumber(obj["quantity"])?.takeIf { it > 0.0 }
            val unit = PantryUnits.normalize(readString(obj["unit"]))
            val category = PantryCategory.fromWire(readString(obj["category"]))
            val targetLoc = PantryLocation.fromWire(
                readString(obj["target_location"]) ?: readString(obj["location"])
            )
            val notes = readString(obj["notes"])?.trim()?.takeIf { it.isNotEmpty() }
            ShoppingItemDraft(
                name = name,
                quantity = qty,
                unit = unit,
                category = category,
                targetLocation = targetLoc,
                notes = notes
            )
        }
        if (drafts.isEmpty()) throw AiError.InvalidResponse
        return drafts
    }

    private fun extractItemsArray(cleaned: String): JsonArray? {
        runCatching { Json.parseToJsonElement(cleaned) }.getOrNull()?.let { root ->
            when (root) {
                is JsonArray -> return root
                is JsonObject -> (root["items"] as? JsonArray)?.let { return it }
                else -> Unit
            }
        }
        val objStart = cleaned.indexOf('{')
        val objEnd = cleaned.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) {
            runCatching { Json.parseToJsonElement(cleaned.substring(objStart, objEnd + 1)) }.getOrNull()?.let { el ->
                ((el as? JsonObject)?.get("items") as? JsonArray)?.let { return it }
            }
        }
        val arrStart = cleaned.indexOf('[')
        val arrEnd = cleaned.lastIndexOf(']')
        if (arrStart >= 0 && arrEnd > arrStart) {
            runCatching { Json.parseToJsonElement(cleaned.substring(arrStart, arrEnd + 1)) }.getOrNull()?.let { el ->
                (el as? JsonArray)?.let { return it }
            }
        }
        return null
    }

    private fun stripMarkdownFences(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline < 0) return trimmed.trim('`').trim()
        val body = trimmed.substring(firstNewline + 1)
        val closing = body.lastIndexOf("```")
        return (if (closing >= 0) body.substring(0, closing) else body).trim()
    }

    private fun readString(el: JsonElement?): String? {
        val p = el as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return p.content.takeIf { it.isNotBlank() && it != "null" }
    }

    private fun readNumber(el: JsonElement?): Double? {
        val p = el as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return p.content.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun validIsoDateOrNull(raw: String): String? = runCatching {
        LocalDate.parse(raw.trim(), DateTimeFormatter.ISO_LOCAL_DATE).format(DateTimeFormatter.ISO_LOCAL_DATE)
    }.getOrNull()
}
