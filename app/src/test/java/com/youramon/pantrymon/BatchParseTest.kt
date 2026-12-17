package com.youramon.pantrymon

import com.youramon.pantrymon.model.parseBatchLines
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchParseTest {
    @Test
    fun splitsLinesTrimsAndDropsEmpty() {
        assertEquals(listOf("Milch", "Eier", "Brot"), parseBatchLines("  Milch \n\nEier\r\n\tBrot  \n  "))
    }

    @Test
    fun stripsBulletsAndDedupes() {
        assertEquals(listOf("Milch", "Käse"), parseBatchLines("- Milch\n• milch\n* Käse\n-"))
    }

    @Test
    fun emptyInputYieldsEmptyList() {
        assertEquals(emptyList<String>(), parseBatchLines(" \n\n"))
    }
}
