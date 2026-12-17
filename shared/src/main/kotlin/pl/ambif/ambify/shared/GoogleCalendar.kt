package pl.ambif.ambify.shared

import kotlinx.serialization.Serializable

/**
 * 0.8.3: Kalendarz Google grupy (plansza 17, ekrany 1–5). One Google calendar per group, kept the same as the group's
 * calendar both ways. Signing in to Google goes through the browser and the server (not the phone's account):
 * [START] gives the Google address, Google comes back to the server ([CALLBACK]), the server sends the person back to
 * the app ([GoogleCalendar.RETURN_HOST]); then the app lists the account's calendars ([calendars]) and connects one
 * ([connect]). Everything is about the current community (ApiHeaders.COMMUNITY).
 */
object GooglePaths {
    /** GET [GoogleState]; DELETE disconnects. */
    const val STATE = "/calendar/google"
    /** POST [GoogleStartRequest] → [GoogleStart]. */
    const val START = "/calendar/google/start"
    /** POST → [GoogleState]: take Google's changes now ([Synchronizuj teraz]). */
    const val SYNC_NOW = "/calendar/google/sync"
    /** Google's return after signing in (the browser, not the app). */
    const val CALLBACK = "/google/callback"

    /** GET [GoogleCalendars] of the account signed in with [authId]. */
    fun calendars(authId: String) = "/calendar/google/auth/$authId/calendars"

    /** POST [GoogleConnectRequest] → [GoogleState]. */
    fun connect(authId: String) = "/calendar/google/auth/$authId/connect"
}

object GoogleCalendar {
    /** createdBy / changedBy of what came from the group's Google calendar; shown as [AUTHOR_NAME]. */
    const val AUTHOR = "google"
    const val AUTHOR_NAME = "Kalendarz Google"

    /** The app's return address: <scheme>://google?auth=<authId>&result=ok|cancelled|error. */
    const val RETURN_HOST = "google"
}

/** [email]: sign in to this account (my e-mail in AMBiFy); null = "Inne konto", Google asks which. */
@Serializable
data class GoogleStartRequest(val email: String? = null)

/** Open [url] in the browser; with [authId] the app asks for the calendars afterwards. */
@Serializable
data class GoogleStart(val authId: String, val url: String)

/**
 * A calendar of the signed-in account the person may change. [events]: how many it has now.
 * [takenBy]: it is already the group calendar of that other group (greyed out, decision 3b).
 */
@Serializable
data class GoogleCalendarChoice(
    val id: String,
    val name: String,
    val primary: Boolean = false,
    val events: Int = 0,
    val takenBy: String? = null,
)

/** Screen 3: the account, its calendars, and how many events of the group would go to Google. */
@Serializable
data class GoogleCalendars(val account: String, val calendars: List<GoogleCalendarChoice>, val groupEvents: Int)

/**
 * Connect [calendarId], or with [create] a new calendar on that account called [name] (the group's name is only
 * suggested; empty = the group's name).
 */
@Serializable
data class GoogleConnectRequest(val calendarId: String? = null, val create: Boolean = false, val name: String? = null) {
    companion object {
        const val NAME_MAX = 100
    }
}

@Serializable
enum class GoogleProblem {
    /** Google no longer accepts the sign-in (revoked or expired): connect again. */
    EXPIRED,
    /** The calendar is gone or no longer writable for that account. */
    CALENDAR_GONE,
}

/**
 * Screen 4 (and the line in the group window). [canManage]: the person has "Kalendarz Google grupy"; the others see
 * only the state. [lastSyncAt]: the last time both sides were the same; [events]: events of the group in Google.
 */
@Serializable
data class GoogleState(
    val connected: Boolean = false,
    val canManage: Boolean = false,
    val account: String? = null,
    val calendarName: String? = null,
    val connectedByName: String? = null,
    val connectedAt: Long? = null,
    val lastSyncAt: Long? = null,
    val events: Int = 0,
    val problem: GoogleProblem? = null,
)
