package pl.ambif.ambify.features.calendar.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.ambif.ambify.shared.CalendarCategory
import pl.ambif.ambify.shared.CalendarChange
import pl.ambif.ambify.shared.CalendarChangeKind
import pl.ambif.ambify.shared.CalendarEvent
import pl.ambif.ambify.shared.CalendarSyncResponse
import pl.ambif.ambify.shared.ChangeResult
import pl.ambif.ambify.shared.EventKind
import pl.ambif.ambify.shared.EventTarget
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.ExtraActivity
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.Member
import pl.ambif.ambify.shared.Recurrence
import pl.ambif.ambify.shared.Region
import pl.ambif.ambify.shared.Role

class CalendarDataTest {
    private var no = 0
    private fun change(kind: CalendarChangeKind, eventId: String? = null, block: CalendarChange.() -> CalendarChange = { this }) =
        CalendarChange("c${no++}", kind, 1000L + no, eventId).block()

    private fun values(title: String, date: String, block: EventValues.() -> EventValues = { this }) =
        EventValues(title = title, startDate = date, startTime = "16:00", endDate = date, endTime = "17:00").block()

    private fun event(id: String, values: EventValues, createdBy: String = "ola") = CalendarEvent(id, values, createdBy = createdBy, createdAt = 0)

    private fun day(data: CalendarData, date: String) = data.days(LocalDate.parse(date), LocalDate.parse(date)).single()

    @Test
    fun `a change made offline shows at once and waits`() {
        val state = CalendarState().withChange(change(CalendarChangeKind.CREATE_EVENT, "e1") { copy(values = values("Kino", "2026-11-27")) })
        assertEquals("Kino", state.view.event("e1")!!.values.title)
        assertEquals(setOf("e1"), state.waitingIds)
        assertTrue(state.base.events.isEmpty())
    }

    @Test
    fun `the server's answer replaces the base and empties the queue, refused changes are told`() {
        val sent = listOf(
            change(CalendarChangeKind.CREATE_EVENT, "e1") { copy(values = values("Kino", "2026-11-27")) },
            change(CalendarChangeKind.CREATE_EVENT, "e2") { copy(values = values("Zakazane", "2026-11-27")) },
        )
        val state = sent.fold(CalendarState()) { s, c -> s.withChange(c) }
        val response = CalendarSyncResponse(
            rev = 5,
            results = listOf(ChangeResult(sent[0].id, ok = true), ChangeResult(sent[1].id, ok = false, message = "Twoja rola nie może")),
            events = listOf(event("e1", values("Kino", "2026-11-27"), createdBy = "adam").copy(rev = 5)),
            eventIds = listOf("e1"),
        )
        val merge = state.merged(sent, response, now = 9)
        assertTrue(merge.state.pending.isEmpty())
        assertEquals(listOf("e1"), merge.state.view.events.map { it.id })
        assertEquals("adam", merge.state.view.event("e1")!!.createdBy)
        assertEquals("Twoja rola nie może", merge.refused.single().message)
        assertEquals(9L, merge.state.syncedAt)
    }

    @Test
    fun `an event no longer visible is forgotten`() {
        val base = CalendarData(rev = 3, events = listOf(event("e1", values("Kino", "2026-11-27"))), version = CalendarData.VERSION)
        val merge = CalendarState(base).merged(emptyList(), CalendarSyncResponse(rev = 4, eventIds = emptyList()), 0)
        assertTrue(merge.state.view.events.isEmpty())
    }

    @Test
    fun `holidays, MEN breaks by region and a school day off`() {
        val dayOff = event("d1", values("Dzień dyrektora", "2026-11-13") { copy(kind = EventKind.SCHOOL_DAY_OFF, allDay = true, startTime = null, endTime = null) })
        val data = CalendarData(events = listOf(dayOff), region = Region.MAZOWIECKIE)
        assertEquals("Święto Niepodległości", day(data, "2026-11-11").holiday!!.name)
        val off = day(data, "2026-11-13")
        assertEquals("Dzień dyrektora", off.breaks.single().name)
        assertTrue(off.events.isEmpty())
        assertEquals("Ferie zimowe", day(data, "2027-02-03").breaks.single().name)
        assertTrue(day(data.copy(region = null), "2027-02-03").breaks.isEmpty())
        assertEquals("Zimowa przerwa świąteczna", day(data, "2026-12-24").breaks.single().name)
        assertEquals("Wigilia", day(data, "2026-12-24").holiday!!.name)
    }

    @Test
    fun `Pomijaj dni wolne skips holidays, breaks and days off, for events and activities`() {
        val skip = Recurrence(Frequency.WEEKLY, weekdays = listOf(1, 3, 5), skipSchoolFree = true)
        val dayOff = event("d1", values("Dzień dyrektora", "2026-11-13") { copy(kind = EventKind.SCHOOL_DAY_OFF, allDay = true) })
        val basen = ExtraActivity("a1", "s1", "Basen", startDate = "2026-11-02", startTime = "16:00", endTime = "17:00", recurrence = skip)
        val pilka = event("e1", values("Piłka", "2026-11-04") { copy(recurrence = skip) })
        val data = CalendarData(events = listOf(dayOff, pilka), activities = listOf(basen))
        val days = data.days(LocalDate.parse("2026-11-09"), LocalDate.parse("2026-11-15")).associateBy { it.date.toString() }
        assertEquals(1, days.getValue("2026-11-09").activities.size)
        assertEquals(0, days.getValue("2026-11-11").count) // Święto Niepodległości
        assertEquals(0, days.getValue("2026-11-13").count) // dzień wolny w szkole
        assertEquals(2, days.getValue("2026-11-09").count)
        assertEquals(0, day(data, "2026-12-28").count) // przerwa świąteczna
    }

    @Test
    fun `a multi-day event shows on each of its days, once`() {
        val trip = event("e1", values("Wyjazd w góry", "2026-12-27") { copy(allDay = true, startTime = null, endTime = null, endDate = "2026-12-30") })
        val data = CalendarData(events = listOf(trip))
        val days = data.days(LocalDate.parse("2026-12-26"), LocalDate.parse("2026-12-31"))
        assertEquals(listOf(0, 1, 1, 1, 1, 0), days.map { it.count })
        assertTrue(days[1].events.single().multiDay)
    }

    @Test
    fun `Tylko to and To i nastepne on the phone before the server answers`() {
        val weekly = values("Piłka nożna", "2026-11-04") { copy(recurrence = Recurrence(Frequency.WEEKLY)) }
        var data = CalendarData(events = listOf(event("e1", weekly)))
        data = data.applied(change(CalendarChangeKind.DELETE_OCCURRENCE, "e1") { copy(date = "2026-11-11") })
        data = data.applied(change(CalendarChangeKind.EDIT_OCCURRENCE, "e1") { copy(date = "2026-11-18", values = weekly.copy(startDate = "2026-11-19", endDate = "2026-11-19")) })
        data = data.applied(change(CalendarChangeKind.EDIT_FROM, "e1") {
            copy(date = "2026-12-02", newId = "e2", values = weekly.copy(title = "Piłka (hala)", startDate = "2026-12-02", endDate = "2026-12-02"))
        })
        val days = data.days(LocalDate.parse("2026-11-01"), LocalDate.parse("2026-12-10")).filter { it.count > 0 }
        assertEquals(
            listOf("2026-11-04" to "Piłka nożna", "2026-11-19" to "Piłka nożna", "2026-11-25" to "Piłka nożna", "2026-12-02" to "Piłka (hala)", "2026-12-09" to "Piłka (hala)"),
            days.map { it.date.toString() to it.events.single().values.title },
        )
        // The moved one keeps its original date as the key of "Tylko to".
        assertEquals(LocalDate.parse("2026-11-18"), days[1].events.single().date)
        data = data.applied(change(CalendarChangeKind.DELETE_FROM, "e2") { copy(date = "2026-12-02") })
        assertNull(data.event("e2"))
    }

    @Test
    fun `deleting a category leaves its events without one`() {
        val data = CalendarData(
            categories = listOf(CalendarCategory("k1", "Sport", 1, 0)),
            events = listOf(event("e1", values("Mecz", "2026-11-28") { copy(categoryId = "k1") })),
        ).applied(change(CalendarChangeKind.DELETE_CATEGORY) { copy(category = CalendarCategory("k1", "Sport", 1, 0)) })
        assertTrue(data.categories.isEmpty())
        assertNull(data.event("e1")!!.values.categoryId)
    }

    @Test
    fun `the Pokaz filter by people, roles and categories`() {
        val parent = Role("r1", "Rodzic", 100)
        val child = Role("r2", "Dziecko", 50)
        val ola = Member("ola", "Ola", parent)
        val kuba = Member("kuba", "Kuba", child)
        val members = listOf(ola, kuba)
        val forKuba = values("Mecz", "2026-11-28") { copy(forWho = listOf(EventTarget(userId = "kuba")), categoryId = "sport") }
        val occurrence = CalendarData(events = listOf(event("e1", forKuba))).days(LocalDate.parse("2026-11-28"), LocalDate.parse("2026-11-28")).single().events.single()
        assertTrue(CalendarFilter().shows(occurrence, members))
        assertFalse(CalendarFilter(hiddenPeople = setOf("kuba")).shows(occurrence, members))
        assertFalse(CalendarFilter(hiddenRoles = setOf("r2")).shows(occurrence, members))
        assertFalse(CalendarFilter(hiddenCategories = setOf("sport")).shows(occurrence, members))
        assertTrue(CalendarFilter(hiddenPeople = setOf("ola")).shows(occurrence, members))
        val forAll = occurrence.copy(values = occurrence.values.copy(forAll = true, forWho = emptyList()))
        assertTrue(CalendarFilter(hiddenPeople = setOf("kuba")).shows(forAll, members))
    }
}

class CalendarBarsTest {
    private fun trip(id: String, from: String, to: String) = CalendarEvent(
        id, EventValues(title = id, allDay = true, startDate = from, endDate = to), createdBy = "ola", createdAt = 0,
    )

    private fun week(vararg events: CalendarEvent) =
        CalendarData(events = events.toList()).days(LocalDate.parse("2026-11-09"), LocalDate.parse("2026-11-15"))

    @Test
    fun `two trips get two lanes, the earlier one lower`() {
        val pieces = barPieces(week(trip("mazury", "2026-11-10", "2026-11-13"), trip("szkola", "2026-11-12", "2026-11-15")), emptyList())
        assertEquals(listOf("mazury" to 0, "szkola" to 1), pieces.map { it.occurrence.event.id to it.lane })
        assertEquals(1 to 4, pieces[0].from to pieces[0].to)
        assertEquals(3 to 6, pieces[1].from to pieces[1].to)
    }

    @Test
    fun `three trips - two on the bars, by start, then by the choice`() {
        val days = week(trip("mazury", "2026-11-10", "2026-11-13"), trip("szkola", "2026-11-12", "2026-11-15"), trip("delegacja", "2026-11-12", "2026-11-14"))
        // Default: the earliest, and at a tie the longer (zielona szkoła 12–15 before delegacja 12–14).
        assertEquals(setOf("mazury", "szkola"), barPieces(days, emptyList()).map { it.occurrence.event.id }.toSet())
        // Picked by hand: delegacja instead of the school — the school has no bar on any of its days (1e.3).
        val picked = barPieces(days, listOf("mazury", "delegacja"))
        assertEquals(setOf("mazury", "delegacja"), picked.map { it.occurrence.event.id }.toSet())
        assertTrue(picked.groupBy { it.lane }.keys.all { it < MAX_LANES })
    }

    @Test
    fun `an event is mine when it is for me, my role, everyone, or mine with nobody chosen`() {
        val me = Viewer("ola", "rodzic")
        fun occ(values: EventValues, by: String = "adam") = CalendarData(events = listOf(CalendarEvent("e", values, createdBy = by, createdAt = 0)))
            .days(LocalDate.parse("2026-11-27"), LocalDate.parse("2026-11-27")).single().events.single()
        val base = EventValues(title = "x", startDate = "2026-11-27", endDate = "2026-11-27", allDay = true)
        assertTrue(occ(base.copy(forAll = true)).isFor(me))
        assertTrue(occ(base.copy(forWho = listOf(EventTarget(roleId = "rodzic")))).isFor(me))
        assertFalse(occ(base.copy(forWho = listOf(EventTarget(userId = "kuba")))).isFor(me))
        assertTrue(occ(base, by = "ola").isFor(me))
        assertFalse(occ(base).isFor(me))
    }
}
