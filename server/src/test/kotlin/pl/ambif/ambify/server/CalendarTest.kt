package pl.ambif.ambify.server

import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import pl.ambif.ambify.server.accounts.AccessTokens
import pl.ambif.ambify.server.accounts.AccountService
import pl.ambif.ambify.server.accounts.ApiException
import pl.ambif.ambify.server.accounts.UserSession
import pl.ambif.ambify.server.accounts.forLevel
import pl.ambif.ambify.server.calendar.CalendarService
import pl.ambif.ambify.shared.Action
import pl.ambif.ambify.shared.ApiLevels
import pl.ambif.ambify.shared.BreakKind
import pl.ambif.ambify.shared.CalendarCategory
import pl.ambif.ambify.shared.CalendarChange
import pl.ambif.ambify.shared.CalendarChangeKind
import pl.ambif.ambify.shared.CalendarSyncRequest
import pl.ambif.ambify.shared.CalendarSyncResponse
import pl.ambif.ambify.shared.Calendars
import pl.ambif.ambify.shared.Entitlements
import pl.ambif.ambify.shared.EventKind
import pl.ambif.ambify.shared.EventTarget
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.Feature
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.LoginRequest
import pl.ambif.ambify.shared.Mode
import pl.ambif.ambify.shared.PersonColor
import pl.ambif.ambify.shared.PolishHolidays
import pl.ambif.ambify.shared.Recurrence
import pl.ambif.ambify.shared.Region
import pl.ambif.ambify.shared.RegisterRequest
import pl.ambif.ambify.shared.Reminder
import pl.ambif.ambify.shared.ReminderKind
import pl.ambif.ambify.shared.SchoolYears
import pl.ambif.ambify.shared.SetupRequest
import pl.ambif.ambify.shared.Tokens

class CalendarTest {
    // 0.8.3: the whole app is free for now (Entitlements.allFree); these tests keep checking the Premium rules for later.
    @BeforeTest
    fun premiumRulesOn() {
        Entitlements.allFree = false
    }

    @AfterTest
    fun premiumRulesOff() {
        Entitlements.allFree = true
    }

    private val tokens = testTokens()
    private var now = 1_800_000_000_000L
    private var changeNo = 0

    private fun AccountService.session(issued: Tokens): UserSession {
        val token = tokens.verifier.verify(issued.accessToken)
        return UserSession(token.subject, token.getClaim(AccessTokens.SESSION_CLAIM).asString())
    }

    private class World(
        val database: org.jetbrains.exposed.v1.jdbc.Database, val accounts: AccountService, val calendar: CalendarService,
        val owner: UserSession, val user: UserSession, val third: UserSession,
    )

    /** Owner Michał, Users Bartosz and Filip in one community. */
    private fun world(): World {
        val dir = Files.createTempDirectory("ambify-calendar")
        val database = Db.open(dir.resolve("c.db").toString())
        val accounts = AccountService(database, tokens)
        val calendar = CalendarService(database, accounts, clock = { now })
        val owner = accounts.session(accounts.setup(SetupRequest("Pacakowie", "Michał", "michal@example.com", "sekretne1", "S24")))
        fun join(name: String, email: String): UserSession {
            accounts.register(RegisterRequest(accounts.createInvitation(owner).code, name, email, "haslo1234", "X"))
            return accounts.session(accounts.login(LoginRequest(email, "haslo1234", "X")))
        }
        val world = World(database, accounts, calendar, owner, join("Bartosz", "bartosz@example.com"), join("Filip", "filip@example.com"))
        world.setAdmin(false)
        return world
    }

    private fun World.setAdmin(on: Boolean) = org.jetbrains.exposed.v1.jdbc.transactions.transaction(database) {
        pl.ambif.ambify.server.accounts.Users.update({ pl.ambif.ambify.server.accounts.Users.id eq owner.userId }) {
            it[pl.ambif.ambify.server.accounts.Users.platformAdmin] = on
        }
    }

    private fun World.grant(key: String) {
        setAdmin(true)
        accounts.setGrant(owner, accounts.me(owner).communityId!!, key, true)
        setAdmin(false)
    }

    private fun World.userRole() = accounts.permissionTable(owner).roles.last().id

    private fun event(title: String, date: String = "2026-11-27", block: EventValues.() -> EventValues = { this }) =
        EventValues(title = title, startDate = date, startTime = "19:30", endDate = date, endTime = "21:30").block()

    private fun change(kind: CalendarChangeKind, eventId: String? = null, block: CalendarChange.() -> CalendarChange = { this }) =
        CalendarChange("c${changeNo++}", kind, now, eventId).block()

    private fun create(id: String, values: EventValues) = change(CalendarChangeKind.CREATE_EVENT, id) { copy(values = values) }

    private fun World.send(who: UserSession, vararg changes: CalendarChange, since: Long = 0): CalendarSyncResponse =
        calendar.sync(who, CalendarSyncRequest(since, changes.toList()))

    private fun CalendarSyncResponse.visible(id: String) = id in eventIds

    @Test
    fun `first sync makes the four starting categories once`() {
        val w = world()
        val first = w.send(w.owner)
        assertEquals(Calendars.STARTING_CATEGORIES.map { it.first }, first.categories.sortedBy { it.position }.map { it.name })
        assertEquals(4, w.send(w.user).categories.size)
        assertTrue(w.send(w.user, since = first.rev).categories.isEmpty())
    }

    @Test
    fun `an event for oneself is seen by the whole circle and changes come incrementally`() {
        val w = world()
        val start = w.send(w.user)
        val sent = w.send(w.user, create("e1", event("Kino")))
        assertTrue(sent.results.single().ok)
        val other = w.send(w.third, since = start.rev)
        assertEquals("Kino", other.events.single().values.title)
        assertEquals("Bartosz", other.events.single().createdByName)
        assertTrue(w.send(w.third, since = other.rev).events.isEmpty())
    }

    @Test
    fun `the same change sent twice is done once`() {
        val w = world()
        val c = create("e1", event("Kino"))
        w.send(w.user, c)
        val again = w.send(w.user, c)
        assertTrue(again.results.single().ok)
        assertEquals(1, again.events.size)
    }

    @Test
    fun `a User adding for others waits for approval and only the approvers see it`() {
        val w = world()
        val filip = w.third.userId
        val sent = w.send(w.user, create("e1", event("Urodziny Janka") { copy(forWho = listOf(EventTarget(userId = filip))) }))
        assertTrue(sent.results.single().queued)
        assertTrue(sent.events.single().pending)
        assertFalse(w.send(w.third).visible("e1"))
        assertTrue(w.send(w.owner).visible("e1"))
        val request = w.accounts.requests(w.owner).single()
        assertEquals(Action.CALENDAR_ADD_OTHERS, request.action)
        assertTrue("Urodziny Janka" in request.summary && "Filip" in request.summary, request.summary)
        w.accounts.decide(w.owner, request.id, approve = true)
        val seen = w.send(w.third)
        assertTrue(seen.visible("e1"))
        assertFalse(seen.events.single { it.id == "e1" }.pending)
    }

    @Test
    fun `a rejected new event goes away`() {
        val w = world()
        w.send(w.user, create("e1", event("Wszyscy na basen") { copy(forAll = true) }))
        w.accounts.decide(w.owner, w.accounts.requests(w.owner).single().id, approve = false)
        val after = w.send(w.user)
        assertFalse(after.visible("e1"))
        assertTrue(after.events.single { it.id == "e1" }.deleted)
    }

    @Test
    fun `adding for others is refused when the role may not`() {
        val w = world()
        w.accounts.setPermission(w.owner, w.userRole(), Action.CALENDAR_ADD_ALL, Mode.DENIED)
        val sent = w.send(w.user, create("e1", event("Dla wszystkich") { copy(forAll = true) }))
        assertFalse(sent.results.single().ok)
        assertTrue(sent.results.single().message!!.startsWith("Twoja rola nie może"))
    }

    @Test
    fun `Kto widzi limits who sees the event`() {
        val w = world()
        val bartosz = w.user.userId
        w.send(w.owner, create("e1", event("Prezent dla Filipa") { copy(viewers = listOf(EventTarget(userId = bartosz))) }))
        assertTrue(w.send(w.user).visible("e1"))
        assertFalse(w.send(w.third).visible("e1"))
    }

    @Test
    fun `an event someone may no longer see comes as deleted`() {
        val w = world()
        val start = w.send(w.third)
        w.send(w.owner, create("e1", event("Kino")))
        assertTrue(w.send(w.third, since = start.rev).visible("e1"))
        val bartosz = w.user.userId
        w.send(w.owner, change(CalendarChangeKind.EDIT_EVENT, "e1") { copy(values = event("Kino") { copy(viewers = listOf(EventTarget(userId = bartosz))) }) })
        val later = w.send(w.third, since = start.rev)
        assertFalse(later.visible("e1"))
        assertTrue(later.events.single().deleted)
    }

    @Test
    fun `someone else's event is edited only with the permission`() {
        val w = world()
        w.send(w.owner, create("e1", event("Wywiadówka")))
        val refused = w.send(w.user, change(CalendarChangeKind.EDIT_EVENT, "e1") { copy(values = event("Zmienione")) })
        assertEquals("Nie możesz edytować tego wydarzenia. Skontaktuj się z Ownerem grupy.", refused.results.single().message)
        assertFalse(w.send(w.user, change(CalendarChangeKind.DELETE_EVENT, "e1")).results.single().ok)
        w.accounts.setPermission(w.owner, w.userRole(), Action.CALENDAR_EDIT_OTHERS, Mode.ALLOWED)
        val done = w.send(w.user, change(CalendarChangeKind.EDIT_EVENT, "e1") { copy(values = event("Zmienione")) })
        assertTrue(done.results.single().ok)
        assertEquals("Zmienione", done.events.single().values.title)
    }

    @Test
    fun `Tylko to and To i nastepne on a weekly series`() {
        val w = world()
        val weekly = event("Piłka nożna", "2026-11-04") { copy(recurrence = Recurrence(Frequency.WEEKLY, weekdays = listOf(3))) }
        w.send(w.owner, create("e1", weekly))
        w.send(w.owner, change(CalendarChangeKind.DELETE_OCCURRENCE, "e1") { copy(date = "2026-11-11") })
        w.send(w.owner, change(CalendarChangeKind.EDIT_OCCURRENCE, "e1") { copy(date = "2026-11-18", values = weekly.copy(place = "Hala")) })
        val changed = w.send(w.owner, change(CalendarChangeKind.EDIT_FROM, "e1") {
            copy(date = "2026-12-02", newId = "e2", values = weekly.copy(startDate = "2026-12-02", endDate = "2026-12-02", startTime = "17:00", endTime = "18:00"))
        })
        val old = changed.events.single { it.id == "e1" }
        val new = changed.events.single { it.id == "e2" }
        val november = LocalDate.of(2026, 11, 1) to LocalDate.of(2026, 12, 31)
        assertEquals(
            listOf("2026-11-04", "2026-11-18", "2026-11-25"),
            Calendars.occurrences(old, november.first, november.second).map { it.toString() },
        )
        assertEquals("Hala", old.exceptions.single { it.date == "2026-11-18" }.values!!.place)
        assertEquals("2026-12-01", old.values.recurrence.endDate)
        assertEquals(listOf("2026-12-02", "2026-12-09"), Calendars.occurrences(new, november.first, LocalDate.of(2026, 12, 9)).map { it.toString() })
        assertEquals("17:00", new.values.startTime)
        // Deleting from a later date ends the new series; from its first date deletes it.
        val cut = w.send(w.owner, change(CalendarChangeKind.DELETE_FROM, "e2") { copy(date = "2026-12-16") })
        assertEquals("2026-12-15", cut.events.single { it.id == "e2" }.values.recurrence.endDate)
        val gone = w.send(w.owner, change(CalendarChangeKind.DELETE_FROM, "e2") { copy(date = "2026-12-02") })
        assertFalse(gone.visible("e2"))
    }

    @Test
    fun `a series counted in times becomes a date when cut`() {
        val rule = Recurrence(Frequency.DAILY, count = 10)
        assertEquals(Recurrence(Frequency.DAILY, endDate = "2026-11-04"), Calendars.endBefore(rule, LocalDate.of(2026, 11, 5)))
        val ended = Recurrence(Frequency.DAILY, endDate = "2026-11-03")
        assertEquals("2026-11-03", Calendars.endBefore(ended, LocalDate.of(2026, 11, 5)).endDate)
    }

    @Test
    fun `a multi-day event shows in a range that starts after its first day`() {
        val w = world()
        w.send(w.owner, create("e1", event("Wyjazd w góry", "2026-12-27") { copy(allDay = true, endDate = "2026-12-30") }))
        val trip = w.send(w.owner).events.single { it.id == "e1" }
        assertNull(trip.values.startTime)
        assertEquals(listOf(LocalDate.of(2026, 12, 27)), Calendars.occurrences(trip, LocalDate.of(2026, 12, 29), LocalDate.of(2026, 12, 29)))
    }

    @Test
    fun `categories belong to Owners and Admins, deleting one leaves its events without a category`() {
        val w = world()
        val categories = w.send(w.owner).categories
        val sport = categories.single { it.name == "Sport" }
        w.send(w.user, create("e1", event("Mecz") { copy(categoryId = sport.id) }))
        assertFalse(w.send(w.user, change(CalendarChangeKind.SAVE_CATEGORY) { copy(category = CalendarCategory("k1", "Wakacje", 1, 0)) }).results.single().ok)
        val taken = w.send(w.owner, change(CalendarChangeKind.SAVE_CATEGORY) { copy(category = CalendarCategory("k1", "Wakacje", 6, 0)) })
        assertEquals("Ten kolor ma już kategoria „Zdrowie”.", taken.results.single().message)
        assertTrue(w.send(w.owner, change(CalendarChangeKind.SAVE_CATEGORY) { copy(category = CalendarCategory("k1", "Wakacje", 1, 0)) }).results.single().ok)
        val duplicate = w.send(w.owner, change(CalendarChangeKind.SAVE_CATEGORY) { copy(category = CalendarCategory("k2", "sport", 1, 0)) })
        assertEquals("Kategoria „sport” już jest.", duplicate.results.single().message)
        val after = w.send(w.owner, change(CalendarChangeKind.DELETE_CATEGORY) { copy(category = sport) })
        assertTrue(after.categories.single { it.id == sport.id }.deleted)
        assertNull(after.events.single { it.id == "e1" }.values.categoryId)
    }

    @Test
    fun `a circle has at most eight categories`() {
        val w = world()
        w.send(w.owner)
        // 4 starting ones (colours 0, 3, 6, 2); the free colours 1, 4, 5, 7, then one more.
        val results = listOf(1, 4, 5, 7, 1).mapIndexed { n, color ->
            w.send(w.owner, change(CalendarChangeKind.SAVE_CATEGORY) { copy(category = CalendarCategory("k$n", "Kategoria $n", color, 0)) }).results.single()
        }
        assertTrue(results.take(4).all { it.ok })
        assertEquals("Grupa może mieć najwyżej 8 kategorii.", results.last().message)
    }

    @Test
    fun `reminders need Premium and reminders for others need the permission`() {
        val w = world()
        val me = w.user.userId
        val filip = w.third.userId
        val mine = event("Dentysta") { copy(reminders = listOf(Reminder(me, ReminderKind.NOTIFICATION, 30))) }
        assertEquals("Przypomnienia w Kalendarzu są w Premium.", w.send(w.user, create("e1", mine)).results.single().message)
        w.grant(Feature.CALENDAR_REMINDERS.name)
        assertTrue(w.send(w.user, create("e2", mine)).results.single().ok)
        val forFilip = mine.copy(reminders = listOf(Reminder(filip, ReminderKind.ALARM, 60)))
        // A User (board 5.3: "po zatwierdzeniu") waits for approval; the Owner sets it at once.
        val waiting = w.send(w.user, create("e3", forFilip)).results.single()
        assertTrue(waiting.queued)
        assertEquals(Action.CALENDAR_REMIND_OTHERS, w.accounts.requests(w.owner).single().action)
        assertTrue(w.send(w.owner, create("e4", forFilip)).results.single().let { it.ok && !it.queued })
        w.accounts.setPermission(w.owner, w.userRole(), Action.CALENDAR_REMIND_OTHERS, Mode.DENIED)
        assertFalse(w.send(w.user, create("e5", forFilip)).results.single().ok)
    }

    @Test
    fun `a school day off is typed by an Owner for the whole circle`() {
        val w = world()
        val dayOff = event("Dzień wolny dyrektora", "2026-11-12") { copy(kind = EventKind.SCHOOL_DAY_OFF, startTime = "08:00") }
        assertFalse(w.send(w.user, create("e1", dayOff)).results.single().ok)
        val sent = w.send(w.owner, create("e2", dayOff))
        val saved = sent.events.single { it.id == "e2" }.values
        assertTrue(saved.allDay && saved.forAll)
        assertNull(saved.startTime)
        assertTrue(w.send(w.third).visible("e2"))
    }

    @Test
    fun `colours and the region are the circle's settings`() {
        val w = world()
        val filip = w.third.userId
        assertFalse(w.send(w.user, change(CalendarChangeKind.SET_PERSON_COLOR) { copy(color = PersonColor(filip, 3)) }).results.single().ok)
        val set = w.send(w.owner,
            change(CalendarChangeKind.SET_PERSON_COLOR) { copy(color = PersonColor(filip, 3)) },
            change(CalendarChangeKind.SET_REGION) { copy(region = Region.MAZOWIECKIE) },
        )
        assertEquals(3, set.colors.single().color)
        assertEquals(Region.MAZOWIECKIE, w.send(w.third).region)
    }

    @Test
    fun `wrong values are refused with words`() {
        val w = world()
        val noTitle = w.send(w.owner, create("e1", event("  ")))
        assertEquals("Wpisz tytuł.", noTitle.results.single().message)
        val backwards = w.send(w.owner, create("e2", event("X") { copy(endTime = "18:00") }))
        assertEquals("Koniec nie może być przed początkiem.", backwards.results.single().message)
        val stranger = w.send(w.owner, create("e3", event("X") { copy(forWho = listOf(EventTarget(userId = "nobody"))) }))
        assertEquals("Tej osoby albo roli nie ma w grupie.", stranger.results.single().message)
    }

    @Test
    fun `apps before the Calendar do not get its new enum values`() {
        val w = world()
        w.grant(Feature.CALENDAR_REMINDERS.name)
        val table = w.accounts.permissionTable(w.owner)
        assertTrue(table.cells.any { it.action == Action.CALENDAR_CATEGORIES })
        assertFalse(table.forLevel(1).cells.any { it.action == Action.CALENDAR_CATEGORIES || it.action == Action.CALENDAR_SCHOOL_DAYS })
        assertTrue(table.forLevel(ApiLevels.CURRENT).cells.any { it.action == Action.CALENDAR_REMIND_OTHERS })
        val modules = w.accounts.modules(w.owner)
        assertTrue(Feature.CALENDAR_REMINDERS in modules.features)
        assertFalse(Feature.CALENDAR_REMINDERS in modules.forLevel(1).features)
        // "me": 0.7.12 crashed on CALENDAR_CATEGORIES in its permissions.
        val me = w.accounts.me(w.owner)
        assertTrue(Action.CALENDAR_CATEGORIES in me.permissions)
        assertFalse(me.forLevel(1).permissions.keys.any { it == Action.CALENDAR_CATEGORIES || it == Action.CALENDAR_SCHOOL_DAYS || it == Action.CALENDAR_REMIND_OTHERS })
        assertTrue(Action.CALENDAR_CATEGORIES in me.forLevel(ApiLevels.CURRENT).permissions)
    }

    @Test
    fun `Polish holidays and the MEN school year`() {
        assertEquals(LocalDate.of(2027, 3, 28), PolishHolidays.easter(2027))
        assertEquals(LocalDate.of(2026, 4, 5), PolishHolidays.easter(2026))
        val holidays2027 = PolishHolidays.of(2027).associate { it.date to it.name }
        assertEquals("Boże Ciało", holidays2027["2027-05-27"])
        assertEquals("Wigilia", holidays2027["2027-12-24"])
        assertEquals(14, holidays2027.size)
        val winter = SchoolYears.breaks(Region.MAZOWIECKIE, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 31))
        assertEquals(listOf(BreakKind.WINTER, BreakKind.EASTER), winter.map { it.kind })
        assertEquals("2027-02-01" to "2027-02-14", winter.first().from to winter.first().to)
        assertTrue(SchoolYears.breaks(null, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 2, 28)).isEmpty())
        assertTrue(SchoolYears.isFree(LocalDate.of(2026, 12, 28), null))
        assertFalse(SchoolYears.isFree(LocalDate.of(2026, 12, 22), null))
    }
}
