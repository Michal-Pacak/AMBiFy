package pl.ambif.ambify.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * The module's tab tapped again on the bar ([resetKey] grew): [action] takes the screen back to its start. Only for a
 * new tap — coming back to the screen with "<" (B-053: Kalendarz → zajęcia → "<") keeps the day and the view where
 * they were, although the screen is composed again.
 */
@Composable
fun OnModuleReselected(resetKey: Int, action: suspend () -> Unit) {
    var handled by rememberSaveable { mutableIntStateOf(resetKey) }
    LaunchedEffect(resetKey) {
        if (resetKey != handled) {
            handled = resetKey
            action()
        }
    }
}
