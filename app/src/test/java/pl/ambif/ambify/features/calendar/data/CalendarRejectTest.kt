package pl.ambif.ambify.features.calendar.data

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.ambif.ambify.shared.CalendarEvent
import pl.ambif.ambify.shared.CalendarSyncResponse
import pl.ambif.ambify.shared.EventValues

/** Plansza 5.2: a new event waiting for approval that an approver turns down goes away with a short notice. */
class CalendarRejectTest {
    private val values = EventValues(title = "Urodziny Janka", startDate = "2026-12-12", startTime = "15:00", endDate = "2026-12-12", endTime = "18:00")
    private val waiting = CalendarEvent("e1", values, createdBy = "ula", createdAt = 0, pending = true, rev = 1)

    private fun repo(vararg answers: CalendarSyncResponse): CalendarRepository {
        val queue = ArrayDeque(answers.toList())
        val file = File.createTempFile("calendar", ".json").also { it.delete(); it.deleteOnExit() }
        return CalendarRepository(file, { queue.removeFirst() })
    }

    @Test
    fun `a rejected waiting event is told to its author`() = runBlocking {
        val repo = repo(
            CalendarSyncResponse(rev = 1, events = listOf(waiting), eventIds = listOf("e1")),
            CalendarSyncResponse(rev = 2, events = listOf(waiting.copy(deleted = true, rev = 2)), eventIds = emptyList()),
        )
        assertTrue(repo.sync().isEmpty())
        val told = repo.sync()
        assertEquals(1, told.size)
        assertEquals(CalendarNotice.Kind.REJECTED, told[0].kind)
        assertEquals("ula", told[0].by)
        assertEquals("„Urodziny Janka” nie trafi do kalendarza kręgu.", told[0].text)
    }

    @Test
    fun `an approved waiting event says nothing`() = runBlocking {
        val repo = repo(
            CalendarSyncResponse(rev = 1, events = listOf(waiting), eventIds = listOf("e1")),
            CalendarSyncResponse(rev = 2, events = listOf(waiting.copy(pending = false, rev = 2)), eventIds = listOf("e1")),
        )
        repo.sync()
        assertTrue(repo.sync().isEmpty())
    }
}
