package com.youramon.pantrymon

import com.youramon.pantrymon.model.CookingPreferences
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class CookingPrefsNewOptionsTest {
    @Test fun sanitizedClampsServings() {
        assertEquals(10, CookingPreferences(defaultServings = 99).sanitized().defaultServings)
        assertEquals(1, CookingPreferences(defaultServings = 0).sanitized().defaultServings)
    }

    @Test fun nonDefaultsCountAsConfigured() {
        assertTrue(CookingPreferences(includeEatingOut = true).isConfigured)
        assertTrue(CookingPreferences(defaultServings = 3).isConfigured)
    }
}
