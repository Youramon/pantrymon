package com.youramon.pantrymon

import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.ShelfLife
import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class ShelfLifeTest {
    @Test fun produceIsAboutAWeek() =
        assertEquals("2026-12-24", ShelfLife.estimateExpiry(PantryCategory.PRODUCE, PantryLocation.FRIDGE, LocalDate.of(2026, 12, 17)))

    @Test fun frozenMeatLastsLongerThanFresh() {
        assertEquals(180, ShelfLife.estimateDays(PantryCategory.PROTEIN, PantryLocation.FREEZER))
        assertEquals(3, ShelfLife.estimateDays(PantryCategory.PROTEIN, PantryLocation.FRIDGE))
    }

    @Test fun unknownCategoryGivesNoGuess() =
        assertNull(ShelfLife.estimateExpiry(PantryCategory.OTHER, PantryLocation.PANTRY))
}
