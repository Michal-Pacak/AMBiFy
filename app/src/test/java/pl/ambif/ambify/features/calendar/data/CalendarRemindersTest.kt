package pl.ambif.ambify.features.calendar.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.ambif.ambify.shared.CalendarEvent
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.OccurrenceException
import pl.ambif.ambify.shared.Recurrence
import pl.ambif.ambify.shared.Reminder
import pl.ambif.ambify.shared.ReminderKind

/** B-047: reminders of Calendar events are planned on the phone (until 0.8.0 they were only saved). */
class CalendarRemindersTest {
    private val today = LocalDate.of(2026, 12, 10)
    private val zone = ZoneOffset.UTC

    private fun event(id: String, values: EventValues, pending: Boolean = false) =
        CalendarEvent(id, values, createdBy = "ola", createdAt = 0, pending = pending)

    private fun millis(at: LocalDateTime) = at.toInstant(zone).toEpochMilli()

    @Test
    fun timedEventsRingBeforeTheStartOnlyForMe() {
        val meeting = EventValues(
            title = "Wywiadówka", startDate = "2026-12-14", startTime = "17:00", endDate = "2026-12-14", endTime = "18:00", place = "SP385",
            reminders = listOf(Reminder("me", ReminderKind.NOTIFICATION, 15), Reminder("me", ReminderKind.ALARM, 20160), Reminder("ola", ReminderKind.NOTIFICATION, 30)),
        )
        val planned = CalendarReminders.remindersOf(CalendarData(events = listOf(event("e1", meeting))), "me", today, zone).sortedBy { it.at }
        assertEquals("Ola's reminder is planned on her phone, not mine", 2, planned.size)
        val (early, soon) = planned
        assertEquals("2 weeks before", millis(LocalDateTime.of(2026, 11, 30, 17, 0)), early.at)
        assertEquals(ReminderKind.ALARM, early.kind)
        assertEquals("Wywiadówka za 14 dni (14.12)", early.title)
        assertEquals(millis(LocalDateTime.of(2026, 12, 14, 16, 45)), soon.at)
        assertEquals("Wywiadówka za 15 min", soon.title)
        assertEquals("Kalendarz · 17:00–18:00 · SP385", soon.text)
    }

    @Test
    fun allDayEventsCountFromEightOnTheirDay() {
        val trip = EventValues(
            title = "Wycieczka", allDay = true, startDate = "2026-12-12", endDate = "2026-12-13",
            reminders = listOf(Reminder("me", ReminderKind.NOTIFICATION, 0), Reminder("me", ReminderKind.NOTIFICATION, 60), Reminder("me", ReminderKind.NOTIFICATION, 1440)),
        )
        val planned = CalendarReminders.remindersOf(CalendarData(events = listOf(event("e2", trip))), "me", today, zone).sortedBy { it.at }
        assertEquals(
            listOf(LocalDateTime.of(2026, 12, 11, 8, 0), LocalDateTime.of(2026, 12, 12, 7, 0), LocalDateTime.of(2026, 12, 12, 8, 0)).map(::millis),
            planned.map { it.at },
        )
        assertEquals(listOf("Wycieczka jutro", "Wycieczka dziś", "Wycieczka dziś"), planned.map { it.title })
        assertEquals("Kalendarz · 12.12–13.12", planned.first().text)
    }

    @Test
    fun repeatedEventsEachOccurrenceButNotCancelledOnesNorWaitingEvents() {
        val swim = EventValues(
            title = "Basen", startDate = "2026-12-07", startTime = "18:00", endDate = "2026-12-07", endTime = "19:00",
            recurrence = Recurrence(Frequency.WEEKLY, weekdays = listOf(1)),
            reminders = listOf(Reminder("me", ReminderKind.NOTIFICATION, 30)),
        )
        val cancelled = event("e3", swim).copy(exceptions = listOf(OccurrenceException("2026-12-21", cancelled = true)))
        val waiting = event("e4", swim.copy(title = "Czeka"), pending = true)
        val planned = CalendarReminders.remindersOf(CalendarData(events = listOf(cancelled, waiting)), "me", today, zone)
        val days = planned.map { LocalDateTime.ofEpochSecond(it.at / 1000, 0, zone).toLocalDate().toString() }.sorted()
        assertEquals("Mondays in the next 31 days, without 21.12; none for the waiting one", listOf("2026-12-14", "2026-12-28", "2027-01-04"), days)
        assertTrue("every occurrence has its own alarm", planned.map { it.id }.toSet().size == planned.size)
    }
}
