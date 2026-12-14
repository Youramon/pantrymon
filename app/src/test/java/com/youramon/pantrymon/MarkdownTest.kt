package com.youramon.pantrymon

import androidx.compose.ui.text.font.FontWeight
import com.youramon.pantrymon.ui.components.inlineMarkdown
import com.youramon.pantrymon.ui.components.markdownToPlainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    @Test
    fun `bold text loses its asterisks and keeps the style`() {
        val result = inlineMarkdown("**Vorbereiten:** Zwiebel schneiden")
        assertEquals("Vorbereiten: Zwiebel schneiden", result.text)
        val span = result.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
        assertEquals("Vorbereiten:", result.text.substring(span.start, span.end))
    }

    @Test
    fun `plain text drops heading and list syntax but keeps ordinary characters`() {
        assertEquals("Zutaten\nEi\nMehl", markdownToPlainText("### Zutaten\n- Ei\n- Mehl"))
        assertEquals("200 °C, 2 * 3 Minuten", markdownToPlainText("200 °C, 2 * 3 Minuten"))
        assertEquals("---", markdownToPlainText("---"))
        assertTrue(markdownToPlainText("").isEmpty())
    }
}
