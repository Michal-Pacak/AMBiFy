package pl.ambif.ambify.core.navigation

import android.os.SystemClock
import androidx.navigation.NavController

/** When the last screen was opened by a tap (the whole app shares it: two quick taps on different buttons count too). */
private var lastOpenAt = 0L

/** A second tap within this time (the transition still runs) opens nothing. */
private const val REPEAT_MS = 600L

/**
 * B-052: opening a screen after a tap. Quick repeated taps (also during the transition) open it once, and a screen
 * already on top is not put on the stack again — so one [<] always goes back to where the person was. Not for the
 * app's own redirects (sign-in, start screen): those use `navigate` with their own options.
 */
fun NavController.open(route: String) {
    val now = SystemClock.elapsedRealtime()
    if (now - lastOpenAt < REPEAT_MS) return
    lastOpenAt = now
    navigate(route) { launchSingleTop = true }
}
