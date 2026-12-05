package pl.ambif.ambify.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import pl.ambif.ambify.ui.theme.Luxury

/** What a button does, and so its color (Standardy, board 9). */
enum class ButtonRole {
    /** The gold, full one: the most important action — at most one on a screen or in a window. */
    MAIN,

    /** Every other action, "Anuluj" too: a full dark middle, gold frame and lettering. */
    NORMAL,

    /** Deletes or leaves: a full dark middle, red frame and lettering; always asks in a decision window first. */
    DANGER,

    /** The decision itself in a decision window ("Usuń", "Opuść"): red and full. */
    DANGER_CONFIRM,
}

/**
 * B-026: the one button of the app. All roles share the height (52 dp), shape, lettering and size of the label;
 * the middle is always full, never see-through, so it reads on a card and on any wallpaper. Not active = the same
 * shape in grey (it never disappears without a word). Pressed: it sinks a little (3%) and its middle darkens;
 * the main one also gives a short tick of the phone.
 */
@Composable
fun AppButton(
    label: String,
    role: ButtonRole = ButtonRole.NORMAL,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    /** Small, one line (plansza 16b: decisions inside a card; S24 with large text wrapped "Zatwierdź"). */
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.97f else 1f, tween(if (pressed) 60 else 140), label = "press")
    val view = LocalView.current
    val shape = Luxury.ButtonShape
    val glow = enabled && role == ButtonRole.MAIN && Luxury.palette.glow.alpha > 0f
    val frame = when {
        !enabled -> Luxury.Outline
        role == ButtonRole.DANGER -> Luxury.Error
        role == ButtonRole.NORMAL -> Luxury.GoldLink
        else -> Color.Transparent
    }
    val text = when {
        !enabled -> Luxury.Disabled
        role == ButtonRole.MAIN -> Luxury.OnGold
        role == ButtonRole.DANGER_CONFIRM -> Color.White
        role == ButtonRole.DANGER -> MessageKind.ERROR.color
        else -> Luxury.GoldText
    }
    Box(
        modifier = modifier
            .heightIn(min = if (compact) 40.dp else 52.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (glow) Modifier.shadow(12.dp, shape, ambientColor = Luxury.palette.glow, spotColor = Luxury.palette.glow) else Modifier)
            .clip(shape)
            .then(
                when {
                    !enabled -> Modifier.background(Luxury.Faint)
                    role == ButtonRole.MAIN -> Modifier.background(Luxury.GoldFill)
                    // Deep red under white lettering; the dark themes' error red is light (made for text), Perła's is deep.
                    role == ButtonRole.DANGER_CONFIRM -> Modifier.background(if (Luxury.palette.light) Luxury.Error else Color(0xFFC62828))
                    else -> Modifier.background(SolidColor(Luxury.CardBottom))
                },
            )
            .then(if (frame != Color.Transparent) Modifier.border(1.5.dp, frame, shape) else Modifier)
            .drawWithContent {
                drawContent()
                if (pressed && enabled) drawRect(Color.Black.copy(alpha = 0.18f))
            }
            .clickable(interactionSource = interaction, indication = null, enabled = enabled && !busy, role = Role.Button) {
                if (role == ButtonRole.MAIN) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onClick()
            }
            .padding(horizontal = if (compact) 14.dp else 20.dp, vertical = if (compact) 4.dp else 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            // Working on it: the same button, a small spinner instead of the label.
            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(22.dp), color = text, strokeWidth = 2.dp)
            return@Box
        }
        Text(
            Luxury.label(label),
            fontSize = if (compact) 14.sp else 16.sp,
            fontWeight = FontWeight.Medium,
            color = text,
            fontFamily = Luxury.HeadingFont,
            textAlign = TextAlign.Center,
            maxLines = if (compact) 1 else 2,
            softWrap = !compact,
        )
    }
}
