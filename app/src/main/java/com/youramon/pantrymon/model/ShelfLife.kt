package com.youramon.pantrymon.model

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Rough shelf-life guess in days for a freshly bought item; null when too uncertain. */
object ShelfLife {
    fun estimateDays(category: PantryCategory, location: PantryLocation): Int? = when (category) {
        PantryCategory.PRODUCE -> if (location == PantryLocation.FREEZER) 270 else 7
        PantryCategory.PROTEIN -> when (location) {
            PantryLocation.FREEZER -> 180
            PantryLocation.FRIDGE -> 3
            else -> null
        }
        PantryCategory.DAIRY -> if (location == PantryLocation.FREEZER) 90 else 10
        PantryCategory.GRAINS -> 365
        PantryCategory.CANNED_DRY -> 540
        PantryCategory.SPICES_CONDIMENTS -> 365
        PantryCategory.BEVERAGES -> 180
        PantryCategory.SNACKS -> 120
        PantryCategory.OTHER -> null
    }

    fun estimateExpiry(category: PantryCategory, location: PantryLocation, today: LocalDate = LocalDate.now()): String? =
        estimateDays(category, location)?.let { today.plusDays(it.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE) }
}
