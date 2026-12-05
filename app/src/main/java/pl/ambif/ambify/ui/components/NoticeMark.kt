package pl.ambif.ambify.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.ambif.ambify.ui.theme.Luxury

/** Text exactly in the middle of its box: no font padding, the line trimmed to the letters (B-011 fix, 04.12). */
private fun centered(size: Float) = TextStyle(
    fontSize = size.sp,
    lineHeight = size.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

private val onMark: Color get() = if (Luxury.palette.light) Color.White else Luxury.OnPastel

/**
 * Standard B-011: the one sign for "there is something here for you to read or do" — a filled circle with "!" in the
 * information colour of the theme. One component everywhere (reports, "Czeka na Ciebie"), centred both ways.
 */
@Composable
fun NoticeMark(size: Dp = 14.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(Luxury.Info), contentAlignment = Alignment.Center) {
        Text("!", style = centered(size.value * 0.68f), fontWeight = FontWeight.ExtraBold, color = onMark)
    }
}

/** A number in a pill, the same colour as [NoticeMark] (e.g. "Prośby do zatwierdzenia 3", "Czeka na Ciebie"). */
@Composable
fun CountPill(count: Int, modifier: Modifier = Modifier) {
    Box(
        modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).clip(RoundedCornerShape(10.dp)).background(Luxury.Info).padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) { Text(if (count > 99) "99+" else "$count", style = centered(12f), fontWeight = FontWeight.Bold, color = onMark) }
}
