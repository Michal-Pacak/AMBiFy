package pl.ambif.ambify.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Test

class NamesTest {
    @Test
    fun `markers become styles and go away from the text`() {
        val text = Names.styled("##Czeka na Ciebie## wróci na **Pulpit**, stuknij [[Zatwierdź]] i „Nie pokazuj”.", Color.Yellow)
        assertEquals("CZEKA NA CIEBIE wróci na Pulpit, stuknij [Zatwierdź] i „Nie pokazuj”.", text.text)
        val styles = text.spanStyles.associate { text.text.substring(it.start, it.end) to it.item }
        assertEquals(FontWeight.Bold, styles.getValue("Pulpit").fontWeight)
        assertEquals(androidx.compose.ui.text.font.FontStyle.Italic, styles.getValue("Pulpit").fontStyle)
        assertEquals(Color.Yellow, styles.getValue("Pulpit").color)
        assertEquals(false, styles.containsKey("[Zatwierdź]"))
        assertEquals(Color.Yellow, styles.getValue("CZEKA NA CIEBIE").color)
        assertEquals("CZEKA wróci na Pulpit", Names.plain("##Czeka## wróci na **Pulpit**"))
    }
}
