package com.youramon.pantryramon

import com.youramon.pantryramon.integration.OpenFoodFactsClient
import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.PantryLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class OpenFoodFactsClientTest {
    @Test
    fun parsesGermanDairyProductWithPackageQuantityAndMacros() {
        val sampleJson = """
            {
              "status": 1,
              "product": {
                "product_name_de": "High Protein Skyr Natur",
                "product_name": "Skyr Natural",
                "brands": "Arla",
                "quantity": "450 g",
                "categories_tags": ["en:dairies", "en:fermented-milk-products", "en:skyr"],
                "nutriments": {
                  "energy-kcal_100g": 62,
                  "proteins_100g": 11.0,
                  "carbohydrates_100g": 4.0,
                  "fat_100g": 0.2
                }
              }
            }
        """.trimIndent()

        val draft = OpenFoodFactsClient.parseProductJson(
            raw = sampleJson,
            barcode = "5711953100123",
            locale = Locale.GERMANY
        )

        assertEquals("Arla High Protein Skyr Natur", draft.name)
        assertEquals(450.0, draft.quantity!!, 0.01)
        assertEquals("g", draft.unit)
        assertEquals(PantryLocation.FRIDGE, draft.location)
        assertEquals(PantryCategory.DAIRY, draft.category)
        assertEquals(62.0, draft.caloriesPer100g!!, 0.01)
        assertEquals(11.0, draft.proteinPer100g!!, 0.01)
    }

    @Test
    fun fallsBackToKjAndMultipackQuantity() {
        val sampleJson = """
            {
              "status": 1,
              "product": {
                "product_name": "Oat Milk",
                "quantity": "2 x 500 ml",
                "categories_tags": ["en:beverages"],
                "nutriments": {
                  "energy_100g": 200.0,
                  "proteins_100g": 1.0,
                  "carbohydrates_100g": 7.0,
                  "fat_100g": 1.5
                }
              }
            }
        """.trimIndent()

        val draft = OpenFoodFactsClient.parseProductJson(
            raw = sampleJson,
            barcode = "4000000000012",
            locale = Locale.US
        )
        assertEquals(1.0, draft.quantity!!, 0.01)
        assertEquals("l", draft.unit)
        assertEquals(PantryCategory.BEVERAGES, draft.category)
        assertTrue(draft.caloriesPer100g!! in 47.0..49.0)
    }
}
