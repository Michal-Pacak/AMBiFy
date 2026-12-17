package pl.ambif.ambify.server

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import pl.ambif.ambify.server.accounts.AccessTokens
import pl.ambif.ambify.server.accounts.AccountService
import pl.ambif.ambify.server.accounts.ApiException
import pl.ambif.ambify.server.accounts.UserSession
import pl.ambif.ambify.server.calendar.CalendarService
import pl.ambif.ambify.server.calendar.google.GoogleCalendarService
import pl.ambif.ambify.server.calendar.google.GoogleMapping
import pl.ambif.ambify.server.calendar.google.GoogleSyncLog
import pl.ambif.ambify.server.timetable.diary.Vault
import pl.ambif.ambify.shared.CalendarChange
import pl.ambif.ambify.shared.CalendarChangeKind
import pl.ambif.ambify.shared.CalendarEvent
import pl.ambif.ambify.shared.CalendarStudent
import pl.ambif.ambify.shared.CalendarSyncRequest
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.ExtraActivity
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.GoogleCalendar
import pl.ambif.ambify.shared.GoogleConnectRequest
import pl.ambif.ambify.shared.GoogleProblem
import pl.ambif.ambify.shared.GoogleStartRequest
import pl.ambif.ambify.shared.LoginRequest
import pl.ambif.ambify.shared.MonthMode
import pl.ambif.ambify.shared.OccurrenceException
import pl.ambif.ambify.shared.Recurrence
import pl.ambif.ambify.shared.RegisterRequest
import pl.ambif.ambify.shared.SetupRequest
import pl.ambif.ambify.shared.Tokens

/** 0.8.3: Kalendarz Google grupy (plansza 17) against a Google in memory ([FakeGoogle]). */
class GoogleCalendarTest {
    private val tokens = testTokens()
    private var now = 1_800_000_000_000L
    private var changeNo = 0
    private var activities = listOf<ExtraActivity>()

    private fun AccountService.session(issued: Tokens): UserSession {
        val token = tokens.verifier.verify(issued.accessToken)
        return UserSession(token.subject, token.getClaim(AccessTokens.SESSION_CLAIM).asString())
    }

    private class World(
        val database: org.jetbrains.exposed.v1.jdbc.Database, val accounts: AccountService, val calendar: CalendarService,
        val google: GoogleCalendarService, val fake: FakeGoogle, val owner: UserSession, val user: UserSession,
    )

    private val group = "rodzina@group.calendar.google.com"

    private fun world(): World {
        val database = Db.open(Files.createTempDirectory("ambify-google").resolve("g.db").toString())
        val accounts = AccountService(database, tokens)
        val calendar = CalendarService(database, accounts, clock = { now })
        val fake = FakeGoogle()
        val google = GoogleCalendarService(
            database, accounts, Vault.random(), fake, "ambifytest",
            feed = { activities to listOf(CalendarStudent("s1", "Zosia")) },
            clock = { now }, firstSyncInBackground = false,
        )
        val owner = accounts.session(accounts.setup(SetupRequest("Nowakowie", "Adam", "adam@example.com", "sekretne1", "S24")))
        accounts.register(RegisterRequest(accounts.createInvitation(owner).code, "Kuba", "kuba@example.com", "haslo1234", "X"))
        val user = accounts.session(accounts.login(LoginRequest("kuba@example.com", "haslo1234", "X")))
        return World(database, accounts, calendar, google, fake, owner, user)
    }

    private fun event(title: String, date: String = "2026-12-16", block: EventValues.() -> EventValues = { this }) =
        EventValues(title = title, startDate = date, startTime = "18:00", endDate = date, endTime = "19:30", forAll = true).block()

    private fun World.send(who: UserSession, vararg changes: CalendarChange) = calendar.sync(who, CalendarSyncRequest(0, changes.toList()))

    private fun World.create(id: String, values: EventValues, who: UserSession = owner) =
        send(who, CalendarChange("c${changeNo++}", CalendarChangeKind.CREATE_EVENT, now, id, values = values))

    private fun World.edit(id: String, values: EventValues, kind: CalendarChangeKind = CalendarChangeKind.EDIT_EVENT, date: String? = null) =
        send(owner, CalendarChange("c${changeNo++}", kind, now, id, values = values, date = date))

    private fun World.events(): List<CalendarEvent> = send(owner).let { r -> r.events.filter { it.id in r.eventIds } }

    private fun World.ours(title: String) = events().single { it.values.title == title }

    /** Screens 2–3: sign in, list, connect. */
    private fun World.connect(calendarId: String? = group, create: Boolean = false) {
        val start = google.start(owner, GoogleStartRequest("adam@example.com"))
        google.callback(fake.lastState, "code1", null)
        google.calendars(owner, start.authId)
        google.connect(owner, start.authId, GoogleConnectRequest(calendarId, create))
    }

    private fun World.round() {
        now += GoogleCalendarService.PULL_EVERY
        fake.now = now
        google.tick()
    }

    private fun World.log() = transaction(database) { GoogleSyncLog.selectAll().map { it[GoogleSyncLog.direction] to it[GoogleSyncLog.what] } }

    @Test
    fun `signing in lists only writable calendars with their events and the group's count`() {
        val w = world()
        w.create("e1", event("Kino"))
        w.fake.put(group, "x1", googleEvent("Zebranie wspólnoty", "2026-12-16"))
        val start = w.google.start(w.owner, GoogleStartRequest("adam@example.com"))
        assertEquals("adam@example.com", w.fake.lastHint)
        assertEquals("waiting", assertFailsWith<ApiException> { w.google.calendars(w.owner, start.authId) }.code)
        val page = w.google.callback(w.fake.lastState, "code1", null)
        assertTrue("ambifytest://google?auth=${start.authId}&result=ok" in page)
        val list = w.google.calendars(w.owner, start.authId)
        assertEquals("nowakowie@example.com", list.account)
        assertEquals(listOf("nowakowie@example.com", "Nowakowie"), list.calendars.map { it.name })
        assertEquals(1, list.calendars.single { it.id == group }.events)
        assertEquals(1, list.groupEvents)
    }

    @Test
    fun `only those with the permission connect and missing consent is told`() {
        val w = world()
        assertFailsWith<ApiException> { w.google.start(w.user, GoogleStartRequest()) }
        w.fake.scopes = setOf(pl.ambif.ambify.server.calendar.google.GoogleApi.SCOPE_LIST)
        val start = w.google.start(w.owner, GoogleStartRequest())
        assertNull(w.fake.lastHint)
        w.google.callback(w.fake.lastState, "code1", null)
        assertEquals("scopes", assertFailsWith<ApiException> { w.google.calendars(w.owner, start.authId) }.code)
        assertEquals(listOf("refresh-code1"), w.fake.revokedTokens)
        assertFalse(w.google.state(w.user).canManage)
    }

    @Test
    fun `the first connection sends the group's events, takes Google's for everyone and merges the same ones`() {
        val w = world()
        w.create("e1", event("Kino", "2026-12-18"))
        w.create("e2", event("Basen", "2026-12-17"))
        w.fake.put(group, "x1", googleEvent("Zebranie wspólnoty", "2026-12-16", place = "sala na parterze"))
        w.fake.put(group, "x2", googleEvent("basen", "2026-12-17"))
        w.connect()

        val zebranie = w.ours("Zebranie wspólnoty")
        assertEquals(GoogleCalendar.AUTHOR, zebranie.createdBy)
        assertEquals(GoogleCalendar.AUTHOR_NAME, zebranie.createdByName)
        assertTrue(zebranie.values.forAll)
        assertNull(zebranie.values.categoryId)
        assertEquals("sala na parterze", zebranie.values.place)
        assertEquals("18:00", zebranie.values.startTime)
        // "Basen" is in both: one event, linked; AMBiFy's version goes to Google.
        assertEquals(3, w.events().size)
        assertEquals(3, w.fake.alive(group).size)
        val kino = w.fake.byTitle(group, "Kino")
        assertEquals("e1", GoogleMapping.ambifyId(kino))
        assertEquals("Basen", w.fake.byTitle(group, "Basen")["summary"]!!.jsonPrimitive.content)
        val state = w.google.state(w.owner)
        assertTrue(state.connected)
        assertEquals("Nowakowie", state.calendarName)
        assertEquals("Adam", state.connectedByName)
        assertEquals(3, state.events)
        assertNotNull(state.lastSyncAt)
    }

    @Test
    fun `changes and deletions go both ways without coming back`() {
        val w = world()
        w.connect()
        w.create("e1", event("Kino"))
        w.round()
        val googleId = w.fake.byTitle(group, "Kino")["id"]!!.jsonPrimitive.content
        w.edit("e1", event("Kino IMAX"))
        w.round()
        assertEquals("Kino IMAX", w.fake.byTitle(group, "Kino IMAX")["summary"]!!.jsonPrimitive.content)

        // Google → AMBiFy
        val inGoogle = w.fake.byTitle(group, "Kino IMAX")
        w.fake.put(group, googleId, kotlinx.serialization.json.JsonObject(inGoogle + ("location" to JsonPrimitive("Arkadia"))))
        w.round()
        assertEquals("Arkadia", w.ours("Kino IMAX").values.place)
        assertEquals(GoogleCalendar.AUTHOR, w.ours("Kino IMAX").changedBy)

        // Nothing goes back and forth: a quiet round changes nothing anywhere.
        val rev = w.send(w.owner).rev
        val calls = w.fake.calls
        w.round()
        assertEquals(rev, w.send(w.owner).rev)
        assertEquals(calls + 1, w.fake.calls) // only the look at Google's changes

        // Deleted in Google → deleted in AMBiFy; deleted in AMBiFy → deleted in Google.
        w.fake.remove(group, googleId)
        w.round()
        assertTrue(w.events().none { it.values.title == "Kino IMAX" })
        w.create("e2", event("Teatr"))
        w.round()
        w.send(w.owner, CalendarChange("c${changeNo++}", CalendarChangeKind.DELETE_EVENT, now, "e2"))
        w.round()
        assertTrue(w.fake.alive(group).none { it["summary"]?.jsonPrimitive?.content == "Teatr" })
    }

    @Test
    fun `a push does not overwrite a later change made in Google meanwhile`() {
        val w = world()
        w.connect()
        w.create("e1", event("Kino"))
        w.round()
        val googleId = w.fake.byTitle(group, "Kino")["id"]!!.jsonPrimitive.content
        // Live on TEST 17.12: AMBiFy changed, Google a second later, then only the push (every 15 s) came.
        now += 1_000
        w.calendarEdit(w, "e1", event("Kino") { copy(place = "Wersja AMBiFy") })
        w.fake.now = now + 1_000
        w.fake.put(group, googleId, kotlinx.serialization.json.JsonObject(w.fake.byTitle(group, "Kino") + ("location" to JsonPrimitive("Wersja Google"))))
        w.google.sync(w.ownerOrganization(), pull = false)
        assertEquals("Wersja Google", w.ours("Kino").values.place)
        assertEquals("Wersja Google", w.fake.byTitle(group, "Kino")["location"]!!.jsonPrimitive.content)
        assertTrue(w.log().any { it.first == GoogleCalendarService.CONFLICT && "w Google" in it.second })

        // The other way: Google first, AMBiFy later — the push still goes through.
        w.fake.now = now
        w.fake.put(group, googleId, kotlinx.serialization.json.JsonObject(w.fake.byTitle(group, "Kino") + ("location" to JsonPrimitive("Google A"))))
        now += 60_000
        w.calendarEdit(w, "e1", event("Kino") { copy(place = "AMBiFy B") })
        w.google.sync(w.ownerOrganization(), pull = false)
        assertEquals("AMBiFy B", w.fake.byTitle(group, "Kino")["location"]!!.jsonPrimitive.content)
        assertEquals("AMBiFy B", w.ours("Kino").values.place)
    }

    @Test
    fun `the later change wins and the losing one is in the log`() {
        val w = world()
        w.connect()
        w.create("e1", event("Kino"))
        w.round()
        val googleId = w.fake.byTitle(group, "Kino")["id"]!!.jsonPrimitive.content
        // AMBiFy first, Google a minute later: Google wins.
        now += 1_000
        w.calendarEdit(w, "e1", event("Kino o 20"))
        w.fake.now = now + 60_000
        w.fake.put(group, googleId, kotlinx.serialization.json.JsonObject(w.fake.byTitle(group, "Kino") + ("summary" to JsonPrimitive("Kino jutro"))))
        w.google.sync(w.ownerOrganization(), pull = true)
        assertEquals("Kino jutro", w.ours("Kino jutro").values.title)
        assertEquals("Kino jutro", w.fake.alive(group).single()["summary"]!!.jsonPrimitive.content)
        assertTrue(w.log().any { it.first == GoogleCalendarService.CONFLICT && "w Google" in it.second })

        // Google first, AMBiFy later: AMBiFy wins and goes to Google.
        w.fake.now = now
        w.fake.put(group, googleId, kotlinx.serialization.json.JsonObject(w.fake.byTitle(group, "Kino jutro") + ("summary" to JsonPrimitive("Kino A"))))
        now += 60_000
        w.calendarEdit(w, w.ours("Kino jutro").id, event("Kino B"))
        w.google.sync(w.ownerOrganization(), pull = true)
        assertEquals("Kino B", w.ours("Kino B").values.title)
        assertEquals("Kino B", w.fake.alive(group).single()["summary"]!!.jsonPrimitive.content)
        assertTrue(w.log().any { it.first == GoogleCalendarService.CONFLICT && "w AMBiFy" in it.second })
    }

    private fun World.calendarEdit(w: World, id: String, values: EventValues) = w.edit(id, values)

    private fun World.ownerOrganization() = accounts.me(owner).communityId!!

    @Test
    fun `an event waiting for approval goes to Google only when approved`() {
        val w = world()
        w.connect()
        w.create("e1", event("Wycieczka"), who = w.user)
        w.round()
        assertTrue(w.fake.alive(group).isEmpty())
        w.accounts.decide(w.owner, w.accounts.requests(w.owner).single().id, approve = true)
        w.round()
        assertEquals("Wycieczka", w.fake.alive(group).single()["summary"]!!.jsonPrimitive.content)
    }

    @Test
    fun `repeated events and their single changes go both ways`() {
        val w = world()
        w.connect()
        val weekly = event("Basen", "2026-12-16") { copy(recurrence = Recurrence(Frequency.WEEKLY, weekdays = listOf(3), endDate = "2027-01-27")) }
        w.create("e1", weekly)
        w.round()
        val master = w.fake.byTitle(group, "Basen")
        assertEquals("RRULE:FREQ=WEEKLY;BYDAY=WE;UNTIL=20270127T225959Z", (master["recurrence"] as JsonArray).single().jsonPrimitive.content)

        // "Tylko to" in AMBiFy → that instance in Google.
        w.edit("e1", weekly.copy(startDate = "2026-12-23", endDate = "2026-12-23", startTime = "17:00", endTime = "18:00", recurrence = Recurrence()),
            CalendarChangeKind.EDIT_OCCURRENCE, "2026-12-23")
        w.round()
        val instanceId = "${master["id"]!!.jsonPrimitive.content}_20261223"
        assertEquals("2026-12-23T17:00:00", w.fake.events[group]!![instanceId]!!.first["start"]!!.jsonObject["dateTime"]!!.jsonPrimitive.content)

        // An occurrence cancelled in Google → "Tylko to" removed in AMBiFy.
        val other = "${master["id"]!!.jsonPrimitive.content}_20261230"
        w.fake.put(group, other, kotlinx.serialization.json.JsonObject(mapOf(
            "recurringEventId" to master["id"]!!, "status" to JsonPrimitive("cancelled"),
            "originalStartTime" to kotlinx.serialization.json.buildJsonObject { put("dateTime", JsonPrimitive("2026-12-30T18:00:00+01:00")) },
        )))
        w.round()
        assertTrue(OccurrenceException("2026-12-30", cancelled = true) in w.ours("Basen").exceptions)
        assertEquals(Frequency.WEEKLY, w.ours("Basen").values.recurrence.frequency)
    }

    @Test
    fun `extra activities go one way and holidays do not`() {
        val w = world()
        activities = listOf(ExtraActivity("a1", "s1", "Basen", startDate = "2026-12-16", startTime = "16:00", endTime = "17:00", addToCalendar = true))
        w.connect()
        val inGoogle = w.fake.byTitle(group, "Basen · Zosia")
        assertEquals("a1", GoogleMapping.activityId(inGoogle))
        // Changed in Google: AMBiFy does not take it (it changes in the Timetable).
        w.fake.put(group, inGoogle["id"]!!.jsonPrimitive.content, kotlinx.serialization.json.JsonObject(inGoogle + ("summary" to JsonPrimitive("Basen!"))))
        w.round()
        assertTrue(w.events().isEmpty())
        activities = emptyList()
        w.round()
        assertTrue(w.fake.alive(group).isEmpty())
    }

    @Test
    fun `connecting the same calendar again does not copy the extra activities twice`() {
        val w = world()
        activities = listOf(ExtraActivity("a1", "s1", "Basen", startDate = "2026-12-16", startTime = "16:00", endTime = "17:00", addToCalendar = true))
        w.connect()
        // Live on TEST, 17.12: the calendar changed and back, the old copy stayed in Google; a stray second copy too.
        w.google.disconnect(w.owner)
        w.fake.put(group, "stray", w.fake.byTitle(group, "Basen · Zosia").let { kotlinx.serialization.json.JsonObject(it + ("id" to JsonPrimitive("stray"))) })
        w.connect()
        w.round()
        assertEquals(1, w.fake.alive(group).count { it["summary"]?.jsonPrimitive?.content == "Basen · Zosia" })
        activities = listOf(ExtraActivity("a1", "s1", "Basen", startDate = "2026-12-16", startTime = "17:00", endTime = "18:00", addToCalendar = true))
        w.round()
        assertEquals("2026-12-16T17:00:00", w.fake.byTitle(group, "Basen · Zosia")["start"]!!.let { it as kotlinx.serialization.json.JsonObject }["dateTime"]!!.jsonPrimitive.content.take(19))
    }

    @Test
    fun `a new calendar takes the name the person gave, the group's name only suggested`() {
        val w = world()
        w.connect(calendarId = null, create = true)
        assertEquals("Nowakowie", w.google.state(w.owner).calendarName)
        w.google.disconnect(w.owner)
        val start = w.google.start(w.owner, GoogleStartRequest("adam@example.com"))
        w.google.callback(w.fake.lastState, "code1", null)
        w.google.connect(w.owner, start.authId, GoogleConnectRequest(create = true, name = "  Dom Nowaków "))
        assertEquals("Dom Nowaków", w.google.state(w.owner).calendarName)
        val again = w.google.start(w.owner, GoogleStartRequest("adam@example.com"))
        w.google.callback(w.fake.lastState, "code1", null)
        assertFailsWith<ApiException> { w.google.connect(w.owner, again.authId, GoogleConnectRequest(create = true, name = "x".repeat(101))) }
    }

    @Test
    fun `a calendar of another group is greyed out and cannot be taken`() {
        val w = world()
        w.connect()
        val other = w.accounts.session(w.accounts.register(RegisterRequest(null, "Ola", "ola@example.com", "haslo1234", "X")))
        val second = w.accounts.createCommunity(other, "Drużyna").id
        val olaThere = other.copy(communityId = second)
        val start = w.google.start(olaThere, GoogleStartRequest())
        w.google.callback(w.fake.lastState, "code2", null)
        assertEquals("Nowakowie", w.google.calendars(olaThere, start.authId).calendars.single { it.id == group }.takenBy)
        assertEquals("taken", assertFailsWith<ApiException> { w.google.connect(olaThere, start.authId, GoogleConnectRequest(group)) }.code)
        // A new calendar on the same account is fine.
        w.google.connect(olaThere, start.authId, GoogleConnectRequest(create = true))
        assertEquals("Drużyna", w.google.state(olaThere).calendarName)
    }

    @Test
    fun `a revoked sign-in stops the sync and says so, disconnecting keeps Google's copy`() {
        val w = world()
        w.connect()
        w.create("e1", event("Kino"))
        w.round()
        w.fake.revoked = true
        w.create("e2", event("Teatr"))
        w.round() // the access token in hand is refused
        w.round() // a new one is refused too: the person must connect again
        assertEquals(GoogleProblem.EXPIRED, w.google.state(w.owner).problem)
        w.fake.revoked = false
        w.google.disconnect(w.owner)
        assertFalse(w.google.state(w.owner).connected)
        assertEquals(1, w.fake.alive(group).size)
        assertEquals(listOf("refresh-code1"), w.fake.revokedTokens)
    }

    @Test
    fun `rules go to Google and back`() {
        fun roundTrip(values: EventValues): Recurrence {
            val rule = GoogleMapping.rrule(values)!!
            val (back, supported) = GoogleMapping.parseRecurrence(JsonArray(listOf(JsonPrimitive(rule))), java.time.LocalDate.parse(values.startDate), values.allDay)
            assertTrue(supported, rule)
            return back
        }
        val base = event("x", "2026-12-16")
        val weekly = Recurrence(Frequency.WEEKLY, interval = 2, weekdays = listOf(1, 3), count = 10)
        assertEquals(weekly, roundTrip(base.copy(recurrence = weekly)))
        val nth = Recurrence(Frequency.MONTHLY, monthMode = MonthMode.NTH_WEEKDAY, endDate = "2027-06-30")
        assertEquals("RRULE:FREQ=MONTHLY;BYDAY=3WE;UNTIL=20270630T215959Z", GoogleMapping.rrule(base.copy(recurrence = nth)))
        assertEquals(nth, roundTrip(base.copy(recurrence = nth)))
        val allDay = base.copy(allDay = true, startTime = null, endTime = null, recurrence = Recurrence(Frequency.YEARLY, endDate = "2030-12-16"))
        assertEquals("RRULE:FREQ=YEARLY;UNTIL=20301216", GoogleMapping.rrule(allDay))
        assertEquals(allDay.recurrence, roundTrip(allDay))
        // "The last Friday" AMBiFy cannot say: simplified, and said so.
        assertFalse(GoogleMapping.parseRecurrence(JsonArray(listOf(JsonPrimitive("RRULE:FREQ=MONTHLY;BYDAY=-1FR"))), java.time.LocalDate.parse("2026-12-25"), false).second)
        // An all-day event ends the day after in Google.
        val trip = GoogleMapping.toGoogle("e1", base.copy(allDay = true, startTime = null, endTime = null, endDate = "2026-12-18"))
        assertEquals("2026-12-19", trip["end"]!!.jsonObject["date"]!!.jsonPrimitive.content)
        assertEquals("2026-12-18", GoogleMapping.times(trip)!!.endDate)
    }
}
