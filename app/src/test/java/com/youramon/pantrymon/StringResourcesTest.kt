package com.youramon.pantrymon

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** A missing translation shows the wrong language, different placeholders crash at runtime. */
class StringResourcesTest {
    private fun load(dir: String): Map<String, List<String>> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$dir/strings.xml")).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .filter { it.getAttribute("translatable") != "false" }
            .associate { element ->
                element.getAttribute("name") to
                    Regex("""%\d+\$[sd]""").findAll(element.textContent).map { it.value }.toSet().sorted()
            }
    }

    @Test
    fun englishAndGermanMatch() {
        assertEquals(load("values").toSortedMap(), load("values-de").toSortedMap())
    }
}
