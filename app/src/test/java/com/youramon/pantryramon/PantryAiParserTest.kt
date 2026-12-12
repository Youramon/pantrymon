package com.youramon.pantryramon

import com.youramon.pantryramon.ai.AiError
import com.youramon.pantryramon.ai.PantryAiParser
import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.PantryLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class PantryAiParserTest {

    private val today = LocalDate.of(2026, 5, 1)

    @Test
    fun `parsePantryItems handles plain JSON with German locations categories and relative expiry`() {
        val raw = """
            {
              "items": [
                {
                  "name": "Hähnchenbrust",
                  "quantity": 500,
                  "unit": "g",
                  "location": "Kühlschrank",
                  "category": "Fleisch",
                  "expires_in_days": 3,
                  "notes": "Bio"
                },
                {
                  "name": "Spinat",
                  "quantity": 1,
                  "unit": "Packung",
                  "location": "Gefrierfach",
                  "category": "Gemüse",
                  "expires_on": "2026-09-15"
                }
              ]
            }
        """.trimIndent()

        val drafts = PantryAiParser.parsePantryItems(raw, today)
        assertEquals(2, drafts.size)

        val chicken = drafts[0]
        assertEquals("Hähnchenbrust", chicken.name)
        assertEquals(500.0, chicken.quantity ?: 0.0, 0.001)
        assertEquals("g", chicken.unit)
        assertEquals(PantryLocation.FRIDGE, chicken.location)
        assertEquals(PantryCategory.PROTEIN, chicken.category)
        assertEquals("2026-05-04", chicken.expiresOn)
        assertEquals("Bio", chicken.notes)

        val spinach = drafts[1]
        assertEquals("Spinat", spinach.name)
        assertEquals(PantryLocation.FREEZER, spinach.location)
        assertEquals(PantryCategory.PRODUCE, spinach.category)
        assertEquals("2026-09-15", spinach.expiresOn)
    }

    @Test
    fun `parsePantryItems strips markdown code fences and extracts embedded array`() {
        val raw = """
            Hier sind die erkannten Lebensmittel:
            ```json
            {"items":[{"name":"Whole Milk","quantity":"1,5","unit":"liter","location":"fridge","category":"dairy","expires_in_days":5,"notes":null}]}
            ```
        """.trimIndent()

        val drafts = PantryAiParser.parsePantryItems(raw, today)
        assertEquals(1, drafts.size)
        assertEquals("Whole Milk", drafts[0].name)
        assertEquals(1.5, drafts[0].quantity ?: 0.0, 0.001)
        assertEquals("l", drafts[0].unit)
        assertEquals(PantryLocation.FRIDGE, drafts[0].location)
        assertEquals(PantryCategory.DAIRY, drafts[0].category)
        assertEquals("2026-05-06", drafts[0].expiresOn)
        assertNull(drafts[0].notes)
    }

    @Test
    fun `parsePantryItems throws InvalidResponse when empty or non-JSON`() {
        assertThrows(AiError.InvalidResponse::class.java) {
            PantryAiParser.parsePantryItems("""{"items":[]}""", today)
        }
        assertThrows(AiError.InvalidResponse::class.java) {
            PantryAiParser.parsePantryItems("Sorry, I could not see anything.", today)
        }
    }

    @Test
    fun `parseShoppingItems parses target_location and falls back to location`() {
        val raw = """
            ```json
            {
              "items": [
                {"name": "Hafermilch", "quantity": 2, "unit": "l", "category": "getränke", "target_location": "kühlschrank"},
                {"name": "Linsen", "quantity": 500, "unit": "g", "category": "canned_dry", "location": "Vorrat"}
              ]
            }
            ```
        """.trimIndent()

        val drafts = PantryAiParser.parseShoppingItems(raw)
        assertEquals(2, drafts.size)
        assertEquals("Hafermilch", drafts[0].name)
        assertEquals(PantryCategory.BEVERAGES, drafts[0].category)
        assertEquals(PantryLocation.FRIDGE, drafts[0].targetLocation)

        assertEquals("Linsen", drafts[1].name)
        assertEquals(PantryCategory.CANNED_DRY, drafts[1].category)
        assertEquals(PantryLocation.PANTRY, drafts[1].targetLocation)
    }
}
