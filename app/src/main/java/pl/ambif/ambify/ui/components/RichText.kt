package pl.ambif.ambify.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxuryOpenMark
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
    // The circle never starts a line alone: it sticks to the word before it.
    val styled = Names.styled(text.replace(" " + HowTo.OPEN, "\u00A0" + HowTo.OPEN), Luxury.GoldText)
    if (HowTo.OPEN !in text) {
        Text(styled, modifier = modifier, fontSize = fontSize, color = color, lineHeight = lineHeight, style = style)
        return
    }
    // Board 14: "{›}" is the gold circle the person really taps (no symbol of our own like "⋮").
    val withMarks = buildAnnotatedString {
        var at = 0
        var i = styled.text.indexOf(HowTo.OPEN)
        while (i >= 0) {
            append(styled.subSequence(at, i))
            appendInlineContent(OPEN_MARK, "›")
            at = i + HowTo.OPEN.length
            i = styled.text.indexOf(HowTo.OPEN, at)
        }
        append(styled.subSequence(at, styled.length))
    }
    val base = if (fontSize.isSpecified) fontSize else if (style.fontSize.isSpecified) style.fontSize else 14.sp
    val mark = base * 1.45f
    val markDp = with(LocalDensity.current) { mark.toDp() }
    Text(
        withMarks, modifier = modifier, fontSize = fontSize, color = color, lineHeight = lineHeight, style = style,
        inlineContent = mapOf(
            OPEN_MARK to InlineTextContent(Placeholder(mark, mark, PlaceholderVerticalAlign.TextCenter)) {
                LuxuryOpenMark(size = markDp)
            },
        ),
    )
}

private const val OPEN_MARK = "open-mark"

/**
 * Standard „Ścieżki: instrukcje klik po kliku” (kanwa Standardy, plansza 14, 12.12):
 * a path starts at the module bar, uses the names the person sees (the group's real name, not a symbol), is one
 * gold italic whole that breaks only after an arrow, and never ends a message. More than a few taps, or something
 * to type or pick → numbered steps ([HowToSteps]); in a dialogue folded under „Pokaż krok po kroku ›”.
 */
object HowTo {
    /** The gold circle with an arrow, drawn inside a [RichText]. */
    const val OPEN = "{›}"

    /** "**Ustawienia → Grupy → Społeczność testowa → Typ grupy**": a name never breaks, a line may end after "→". */
    fun path(vararg steps: String): String =
        "**" + steps.joinToString("\u00A0→ ") { it.trim().replace(' ', '\u00A0') } + "**"
}

/** Numbered steps, one action per line (board 14, C). The texts may use the [Names] markers and [HowTo.OPEN]. */
@Composable
fun HowToSteps(steps: List<String>, modifier: Modifier = Modifier) {
    Column(modifier) {
        steps.forEachIndexed { index, step ->
            if (index > 0) LuxuryDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    Modifier.padding(top = 1.dp).size(24.dp).clip(CircleShape).background(Luxury.GoldBase.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) { Text("${index + 1}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Luxury.GoldText) }
                RichText(step, modifier = Modifier.weight(1f), fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
}

/** „Pokaż krok po kroku ›” / „Zwiń kroki ˄”: the row that unfolds [HowToSteps] in place (board 14, B → C). */
@Composable
fun HowToToggle(open: Boolean, onToggle: () -> Unit) {
    Column {
        LuxuryDivider()
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (open) "Zwiń kroki" else "Pokaż krok po kroku",
                modifier = Modifier.weight(1f), color = Luxury.GoldText, fontSize = 14.5.sp, fontWeight = FontWeight.Medium,
            )
            Text(if (open) "˄" else "›", color = Luxury.GoldText, fontSize = 18.sp)
        }
    }
}
