package pl.ambif.ambify.server.calendar.google

import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** The account's tokens after signing in. [scopes]: what the person allowed (Google lets them untick some). */
data class GoogleTokens(val refreshToken: String?, val accessToken: String, val expiresInSeconds: Long, val scopes: Set<String>)

/** A calendar from the account's list; [accessRole] owner / writer / reader / freeBusyReader. */
data class GoogleCalendarEntry(val id: String, val name: String, val primary: Boolean, val accessRole: String) {
    val writable get() = accessRole == "owner" || accessRole == "writer"
}

/** One page of events; the last page has [nextSyncToken], the mark for "changes since now". */
data class GoogleEventPage(val items: List<JsonObject>, val nextPageToken: String?, val nextSyncToken: String?)

/** Google no longer accepts the refresh token (revoked, or the password changed): someone must connect again. */
class GoogleAuthException(message: String) : Exception(message)

/** Any other answer than 2xx; [status] 410 on a sync token = start again with a full list. */
class GoogleHttpException(val status: Int, message: String) : Exception(message) {
    /** Worth trying again later (Google busy, limits, the network): the change waits for the next round. */
    val transient get() = status == 0 || status == 429 || status >= 500 || status == 403 && message?.contains("rateLimit") == true
}

/**
 * What AMBiFy asks of Google (Calendar API v3 and OAuth). [HttpGoogleApi] talks to Google; tests use a fake.
 * Only the calendar of the connection is read and changed; the list of calendars is read only to choose one.
 */
interface GoogleApi {
    /** The address of Google's sign-in: [loginHint] = the e-mail to suggest; null = "Inne konto" (Google asks which). */
    fun authUrl(state: String, loginHint: String?): String
    fun exchange(code: String): GoogleTokens
    fun accessToken(refreshToken: String): String
    fun revoke(refreshToken: String)
    fun calendars(access: String): List<GoogleCalendarEntry>
    fun createCalendar(access: String, name: String): GoogleCalendarEntry
    /** Master events and changed / cancelled instances (singleEvents=false); with [syncToken] only what changed. */
    fun events(access: String, calendarId: String, syncToken: String?, pageToken: String?): GoogleEventPage
    fun countEvents(access: String, calendarId: String): Int
    /** Instances of a repeated event between two instants (RFC 3339), cancelled ones too. */
    fun instances(access: String, calendarId: String, eventId: String, timeMin: String, timeMax: String): List<JsonObject>
    fun insert(access: String, calendarId: String, event: JsonObject): JsonObject
    /**
     * Replaces the event. With [ifMatch] (the etag AMBiFy last saw) only if nobody changed it in Google since:
     * otherwise [GoogleHttpException] 412 (live on TEST 17.12: an earlier AMBiFy change overwrote a later Google one).
     */
    fun update(access: String, calendarId: String, eventId: String, event: JsonObject, ifMatch: String? = null): JsonObject

    /** One event as Google has it now. */
    fun event(access: String, calendarId: String, eventId: String): JsonObject
    fun patch(access: String, calendarId: String, eventId: String, fields: JsonObject): JsonObject
    /** Already gone (404 / 410) counts as done. */
    fun delete(access: String, calendarId: String, eventId: String)

    companion object {
        const val SCOPE_EVENTS = "https://www.googleapis.com/auth/calendar.events"
        const val SCOPE_LIST = "https://www.googleapis.com/auth/calendar.calendarlist.readonly"
        const val SCOPE_CREATE = "https://www.googleapis.com/auth/calendar.app.created"
        val SCOPES = listOf(SCOPE_EVENTS, SCOPE_LIST, SCOPE_CREATE)
    }
}

/** The OAuth client from Google Cloud Console (the downloaded client_secret JSON, "web"). */
data class GoogleClient(val clientId: String, val clientSecret: String, val redirectUri: String) {
    companion object {
        fun load(file: File, redirectUri: String): GoogleClient {
            val web = Json.parseToJsonElement(file.readText()).jsonObject["web"]?.jsonObject ?: error("no \"web\" client in ${file.name}")
            return GoogleClient(web.text("client_id")!!, web.text("client_secret")!!, redirectUri)
        }
    }
}

class HttpGoogleApi(private val client: GoogleClient) : GoogleApi {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()
    private val json = Json { ignoreUnknownKeys = true }

    override fun authUrl(state: String, loginHint: String?): String = AUTH + "?" + form(
        "client_id" to client.clientId,
        "redirect_uri" to client.redirectUri,
        "response_type" to "code",
        "scope" to GoogleApi.SCOPES.joinToString(" "),
        // A refresh token every time (the server keeps it), and the account chooser for "Inne konto".
        "access_type" to "offline",
        "prompt" to if (loginHint == null) "select_account consent" else "consent",
        "state" to state,
        "login_hint" to loginHint,
    )

    override fun exchange(code: String): GoogleTokens = tokens(
        "code" to code, "client_id" to client.clientId, "client_secret" to client.clientSecret,
        "redirect_uri" to client.redirectUri, "grant_type" to "authorization_code",
    )

    override fun accessToken(refreshToken: String): String = tokens(
        "refresh_token" to refreshToken, "client_id" to client.clientId, "client_secret" to client.clientSecret,
        "grant_type" to "refresh_token",
    ).accessToken

    override fun revoke(refreshToken: String) {
        runCatching { send(HttpRequest.newBuilder(URI("$OAUTH/revoke?" + form("token" to refreshToken))).POST(HttpRequest.BodyPublishers.noBody())) }
    }

    override fun calendars(access: String): List<GoogleCalendarEntry> {
        val all = mutableListOf<GoogleCalendarEntry>()
        var page: String? = null
        do {
            val body = get(access, "$API/users/me/calendarList?" + form("maxResults" to "250", "pageToken" to page))
            body.array("items").forEach { item ->
                val o = item.jsonObject
                all += GoogleCalendarEntry(
                    id = o.text("id")!!,
                    name = o.text("summaryOverride") ?: o.text("summary").orEmpty(),
                    primary = o["primary"]?.jsonPrimitive?.booleanOrNull == true,
                    accessRole = o.text("accessRole").orEmpty(),
                )
            }
            page = body.text("nextPageToken")
        } while (page != null)
        return all
    }

    override fun createCalendar(access: String, name: String): GoogleCalendarEntry {
        val body = call(access, "POST", "$API/calendars", buildJsonObject { put("summary", name); put("timeZone", ZONE) })
        return GoogleCalendarEntry(body.text("id")!!, body.text("summary") ?: name, primary = false, accessRole = "owner")
    }

    override fun events(access: String, calendarId: String, syncToken: String?, pageToken: String?): GoogleEventPage {
        val query = form(
            "maxResults" to "250",
            "singleEvents" to "false",
            "showDeleted" to if (syncToken != null) "true" else "false",
            "syncToken" to syncToken,
            "pageToken" to pageToken,
        )
        val body = get(access, "$API/calendars/${path(calendarId)}/events?$query")
        return GoogleEventPage(body.array("items").map { it.jsonObject }, body.text("nextPageToken"), body.text("nextSyncToken"))
    }

    override fun countEvents(access: String, calendarId: String): Int {
        var count = 0
        var page: String? = null
        do {
            val body = get(access, "$API/calendars/${path(calendarId)}/events?" + form(
                "maxResults" to "2500", "singleEvents" to "false", "fields" to "items(id,recurringEventId),nextPageToken", "pageToken" to page,
            ))
            count += body.array("items").count { it.jsonObject["recurringEventId"] == null }
            page = body.text("nextPageToken")
        } while (page != null)
        return count
    }

    override fun instances(access: String, calendarId: String, eventId: String, timeMin: String, timeMax: String): List<JsonObject> =
        get(access, "$API/calendars/${path(calendarId)}/events/${path(eventId)}/instances?" + form(
            "timeMin" to timeMin, "timeMax" to timeMax, "showDeleted" to "true", "maxResults" to "50",
        )).array("items").map { it.jsonObject }

    override fun insert(access: String, calendarId: String, event: JsonObject): JsonObject =
        call(access, "POST", "$API/calendars/${path(calendarId)}/events", event)

    override fun update(access: String, calendarId: String, eventId: String, event: JsonObject, ifMatch: String?): JsonObject =
        call(access, "PUT", "$API/calendars/${path(calendarId)}/events/${path(eventId)}", event, ifMatch)

    override fun event(access: String, calendarId: String, eventId: String): JsonObject =
        get(access, "$API/calendars/${path(calendarId)}/events/${path(eventId)}")

    override fun patch(access: String, calendarId: String, eventId: String, fields: JsonObject): JsonObject =
        call(access, "PATCH", "$API/calendars/${path(calendarId)}/events/${path(eventId)}", fields)

    override fun delete(access: String, calendarId: String, eventId: String) {
        try {
            call(access, "DELETE", "$API/calendars/${path(calendarId)}/events/${path(eventId)}", null)
        } catch (e: GoogleHttpException) {
            if (e.status != 404 && e.status != 410) throw e
        }
    }

    // --- HTTP ---

    private fun tokens(vararg fields: Pair<String, String?>): GoogleTokens {
        val request = HttpRequest.newBuilder(URI("$OAUTH/token"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form(*fields)))
        val (status, text) = send(request)
        val body = runCatching { json.parseToJsonElement(text).jsonObject }.getOrDefault(JsonObject(emptyMap()))
        if (status == 400 || status == 401) {
            // invalid_grant: the sign-in was revoked or expired; the person has to connect again.
            throw GoogleAuthException(body.text("error_description") ?: body.text("error") ?: "HTTP $status")
        }
        if (status !in 200..299) throw GoogleHttpException(status, body.text("error") ?: "HTTP $status")
        return GoogleTokens(
            refreshToken = body.text("refresh_token"),
            accessToken = body.text("access_token")!!,
            expiresInSeconds = body["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600,
            scopes = body.text("scope").orEmpty().split(' ').filter { it.isNotBlank() }.toSet(),
        )
    }

    private fun get(access: String, url: String): JsonObject = call(access, "GET", url, null)

    private fun call(access: String, method: String, url: String, body: JsonObject?, ifMatch: String? = null): JsonObject {
        val builder = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(30)).header("Authorization", "Bearer $access")
        ifMatch?.let { builder.header("If-Match", it) }
        val publisher = body?.let { HttpRequest.BodyPublishers.ofString(it.toString()) } ?: HttpRequest.BodyPublishers.noBody()
        if (body != null) builder.header("Content-Type", "application/json; charset=utf-8")
        builder.method(method, publisher)
        val (status, text) = send(builder)
        if (status == 401) throw GoogleAuthException("access token refused")
        if (status !in 200..299) {
            val reason = runCatching {
                val error = json.parseToJsonElement(text).jsonObject["error"]?.jsonObject
                val first = (error?.get("errors") as? JsonArray)?.firstOrNull()?.jsonObject
                listOfNotNull(first?.text("reason"), error?.text("message")).joinToString(": ")
            }.getOrNull().orEmpty()
            throw GoogleHttpException(status, reason.ifBlank { "HTTP $status" })
        }
        if (text.isBlank()) return JsonObject(emptyMap())
        return json.parseToJsonElement(text).jsonObject
    }

    private fun send(builder: HttpRequest.Builder): Pair<Int, String> = try {
        val response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        response.statusCode() to response.body()
    } catch (e: java.io.IOException) {
        throw GoogleHttpException(0, "network: ${e.message}")
    }

    private fun form(vararg fields: Pair<String, String?>): String =
        fields.filter { it.second != null }.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, Charsets.UTF_8) }

    private fun path(id: String) = URLEncoder.encode(id, Charsets.UTF_8).replace("+", "%20")

    companion object {
        const val AUTH = "https://accounts.google.com/o/oauth2/v2/auth"
        const val OAUTH = "https://oauth2.googleapis.com"
        const val API = "https://www.googleapis.com/calendar/v3"
        const val ZONE = "Europe/Warsaw"
    }
}

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: JsonArray(emptyList())
internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
