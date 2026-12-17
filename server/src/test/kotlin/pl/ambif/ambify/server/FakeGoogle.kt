package pl.ambif.ambify.server

import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import pl.ambif.ambify.server.calendar.google.GoogleApi
import pl.ambif.ambify.server.calendar.google.GoogleAuthException
import pl.ambif.ambify.server.calendar.google.GoogleCalendarEntry
import pl.ambif.ambify.server.calendar.google.GoogleEventPage
import pl.ambif.ambify.server.calendar.google.GoogleHttpException
import pl.ambif.ambify.server.calendar.google.GoogleTokens

/**
 * Google Calendar in memory, enough for the synchronization: calendars of one account, events with etags and
 * "updated", a change counter as the sync token, deleted events kept as "cancelled", and instances of a series for
 * any day (a changed or cancelled instance is listed like Google does: recurringEventId + originalStartTime).
 */
class FakeGoogle(var email: String = "nowakowie@example.com") : GoogleApi {
    var now = 1_800_000_000_000L
    var scopes = GoogleApi.SCOPES.toSet()
    var revoked = false
    val revokedTokens = mutableListOf<String>()
    var calls = 0
    private var counter = 0
    val calendars = mutableListOf(
        GoogleCalendarEntry(email, email, primary = true, accessRole = "owner"),
        GoogleCalendarEntry("rodzina@group.calendar.google.com", "Nowakowie", primary = false, accessRole = "owner"),
        GoogleCalendarEntry("swieta@holiday.calendar.google.com", "Święta w Polsce", primary = false, accessRole = "reader"),
    )

    /** Per calendar: id → (the event, the change number when it last changed). */
    val events = mutableMapOf<String, MutableMap<String, Pair<JsonObject, Int>>>()
    var lastState: String? = null
    var lastHint: String? = null

    private fun cal(id: String) = events.getOrPut(id) { mutableMapOf() }

    fun alive(calendarId: String) = cal(calendarId).values.map { it.first }.filter { it["status"]?.jsonPrimitive?.content != "cancelled" && it["recurringEventId"] == null }

    fun byTitle(calendarId: String, title: String) = alive(calendarId).single { it["summary"]?.jsonPrimitive?.content == title }

    /** A person changes or adds an event in Google (web or phone). */
    fun put(calendarId: String, id: String, event: JsonObject) {
        counter++
        val stamped = JsonObject(event + mapOf(
            "id" to JsonPrimitive(id),
            "etag" to JsonPrimitive("\"$counter\""),
            "status" to JsonPrimitive(event["status"]?.jsonPrimitive?.content ?: "confirmed"),
            "updated" to JsonPrimitive(java.time.Instant.ofEpochMilli(now).toString()),
        ))
        cal(calendarId)[id] = stamped to counter
    }

    fun remove(calendarId: String, id: String) {
        val old = cal(calendarId)[id]?.first ?: return
        put(calendarId, id, JsonObject(old + ("status" to JsonPrimitive("cancelled"))))
    }

    override fun authUrl(state: String, loginHint: String?): String {
        lastState = state
        lastHint = loginHint
        return "https://accounts.google.com/o/oauth2/v2/auth?state=$state"
    }

    override fun exchange(code: String) = GoogleTokens("refresh-$code", "access", 3600, scopes)

    override fun accessToken(refreshToken: String): String {
        if (revoked) throw GoogleAuthException("invalid_grant")
        return "access"
    }

    override fun revoke(refreshToken: String) {
        revokedTokens += refreshToken
    }

    override fun calendars(access: String) = calendars.toList()

    override fun createCalendar(access: String, name: String): GoogleCalendarEntry {
        val entry = GoogleCalendarEntry("new${calendars.size}@group.calendar.google.com", name, primary = false, accessRole = "owner")
        calendars += entry
        return entry
    }

    override fun events(access: String, calendarId: String, syncToken: String?, pageToken: String?): GoogleEventPage {
        calls++
        // Revoked: the access token in hand stops working too.
        if (revoked) throw GoogleAuthException("access token refused")
        if (calendars.none { it.id == calendarId }) throw GoogleHttpException(404, "notFound")
        val since = syncToken?.toInt() ?: 0
        val items = cal(calendarId).values.filter { (event, no) ->
            no > since && (syncToken != null || event["status"]?.jsonPrimitive?.content != "cancelled")
        }.map { it.first }
        return GoogleEventPage(items, null, counter.toString())
    }

    override fun countEvents(access: String, calendarId: String) = alive(calendarId).size

    override fun instances(access: String, calendarId: String, eventId: String, timeMin: String, timeMax: String): List<JsonObject> {
        // Like Google: RFC 3339 with seconds, else 400 (live on TEST 17.12).
        val rfc3339 = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?(Z|[+-]\d{2}:\d{2})""")
        if (!rfc3339.matches(timeMin) || !rfc3339.matches(timeMax)) throw GoogleHttpException(400, "badRequest: Bad Request")
        val master = cal(calendarId)[eventId]?.first ?: return emptyList()
        val from = java.time.OffsetDateTime.parse(timeMin).toLocalDate()
        val to = java.time.OffsetDateTime.parse(timeMax).toLocalDate()
        val start = master["start"]!!.jsonObject
        val allDay = start["date"] != null
        val time = start["dateTime"]?.jsonPrimitive?.content?.substringAfter('T')
        return generateSequence(from) { it.plusDays(1) }.takeWhile { it < to }.map { day ->
            val id = "${eventId}_${day.toString().replace("-", "")}"
            cal(calendarId)[id]?.first ?: buildJsonObject {
                put("id", id)
                put("recurringEventId", eventId)
                put("status", "confirmed")
                putJsonObject("originalStartTime") { if (allDay) put("date", day.toString()) else put("dateTime", "${day}T$time+01:00") }
            }
        }.toList()
    }

    override fun insert(access: String, calendarId: String, event: JsonObject): JsonObject {
        calls++
        if (calendars.none { it.id == calendarId }) throw GoogleHttpException(404, "notFound")
        val id = "g${counter + 1}"
        put(calendarId, id, event)
        return cal(calendarId)[id]!!.first
    }

    override fun update(access: String, calendarId: String, eventId: String, event: JsonObject, ifMatch: String?): JsonObject {
        calls++
        val old = cal(calendarId)[eventId]?.first ?: throw GoogleHttpException(404, "notFound")
        if (old["status"]?.jsonPrimitive?.content == "cancelled") throw GoogleHttpException(410, "deleted")
        if (ifMatch != null && ifMatch != old["etag"]?.jsonPrimitive?.content) throw GoogleHttpException(412, "conditionNotMet")
        put(calendarId, eventId, event)
        return cal(calendarId)[eventId]!!.first
    }

    override fun event(access: String, calendarId: String, eventId: String): JsonObject =
        cal(calendarId)[eventId]?.first ?: throw GoogleHttpException(404, "notFound")

    override fun patch(access: String, calendarId: String, eventId: String, fields: JsonObject): JsonObject {
        calls++
        val old = cal(calendarId)[eventId]?.first ?: run {
            // An instance not changed before: Google makes it from the series.
            val master = eventId.substringBeforeLast('_')
            val day = LocalDate.parse(eventId.substringAfterLast('_'), java.time.format.DateTimeFormatter.BASIC_ISO_DATE)
            instances(access, calendarId, master, pl.ambif.ambify.server.calendar.google.GoogleMapping.instant(day, 0),
                pl.ambif.ambify.server.calendar.google.GoogleMapping.instant(day, 1)).single()
        }
        put(calendarId, eventId, JsonObject(old + fields))
        return cal(calendarId)[eventId]!!.first
    }

    override fun delete(access: String, calendarId: String, eventId: String) {
        calls++
        remove(calendarId, eventId)
    }
}

/** A timed Google event in Warsaw. */
fun googleEvent(title: String, date: String, from: String = "18:00", to: String = "19:30", place: String? = null) = buildJsonObject {
    put("summary", title)
    place?.let { put("location", it) }
    putJsonObject("start") { put("dateTime", "${date}T$from:00+01:00") }
    putJsonObject("end") { put("dateTime", "${date}T$to:00+01:00") }
}
