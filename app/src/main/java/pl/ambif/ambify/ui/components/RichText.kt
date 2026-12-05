package pl.ambif.ambify.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import pl.ambif.ambify.ui.theme.Luxury

/**
 * Standard „Nazwy w tekstach” (kanwa Standardy, plansza 12, 04.12): in every text (help "?", information windows,
 * messages) a screen's or module's name is bold italic gold, a button plain in [brackets], a tile / widget / section
 * in gold CAPITALS;
 * an option to tick stays in „…” without a marker. The markers in the text: `**Ekran**`, `[[Przycisk]]`, `##Kafelek##`.
 */
object Names {
    private val marker = Regex("""\*\*(.+?)\*\*|\[\[(.+?)]]|##(.+?)##""")

    fun styled(raw: String, gold: Color): AnnotatedString = buildAnnotatedString {
        var at = 0
        for (m in marker.findAll(raw)) {
            append(raw.substring(at, m.range.first))
            when {
                // Michał 04.12 (2nd round): screen bold italic gold, button plain in [ ], tile in capitals gold.
                m.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, color = gold)) { append(m.groupValues[1]) }
                m.groups[2] != null -> append("[${m.groupValues[2]}]")
                else -> withStyle(SpanStyle(fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp, color = gold)) { append(m.groupValues[3].uppercase()) }
            }
            at = m.range.last + 1
        }
        append(raw.substring(at))
    }

    /** The text without markers (for screen readers' labels, notifications, logs). */
    fun plain(raw: String): String = marker.replace(raw) { m -> m.groupValues[1].ifEmpty { m.groupValues[2].takeIf { it.isNotEmpty() }?.let { "[$it]" }.orEmpty() }.ifEmpty { m.groupValues[3].uppercase() } }
}

/** A text with the markers of [Names] shown in their styles. */
@Composable
fun RichText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextUnit.Unspecified,
    color: Color = Color.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    style: TextStyle = LocalTextStyle.current,
) {
    Text(Names.styled(text, Luxury.GoldText), modifier = modifier, fontSize = fontSize, color = color, lineHeight = lineHeight, style = style)
}
