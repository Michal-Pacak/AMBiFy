package pl.ambif.ambify.features.calendar.data

import java.time.LocalDate
import kotlinx.serialization.Serializable
import pl.ambif.ambify.shared.CalendarCategory
import pl.ambif.ambify.shared.CalendarChange
import pl.ambif.ambify.shared.CalendarChangeKind
import pl.ambif.ambify.shared.CalendarEvent
import pl.ambif.ambify.shared.CalendarStudent
import pl.ambif.ambify.shared.CalendarSyncResponse
import pl.ambif.ambify.shared.Calendars
import pl.ambif.ambify.shared.ChangeResult
import pl.ambif.ambify.shared.ExtraActivity
import pl.ambif.ambify.shared.OccurrenceException
import pl.ambif.ambify.shared.PersonColor
import pl.ambif.ambify.shared.Region

/**
 * The phone's copy of one circle's calendar (like [pl.ambif.ambify.features.lists.data.ListsState]): [base] as the
 * server last told it, and the person's [pending] changes not confirmed yet. Screens show [view]: the base with the
 * waiting changes on top, so a change is visible at once, also offline (kanwa Kalendarz, plansza 5.4).
 */
@Serializable
data class CalendarState(
    val base: CalendarData = CalendarData(),
    val pending: List<CalendarChange> = emptyList(),
    /** When the server last answered (epoch millis): "kalendarz z 14:02". Null = never. */
    val syncedAt: Long? = null,
) {
    val view: CalendarData get() = pending.fold(base) { data, change -> data.applied(change) }

    /** Events changed on the phone and not sent yet ("czeka na wysłanie"). */
    val waitingIds: Set<String> get() = pending.flatMap { listOfNotNull(it.eventId, it.newId) }.toSet()

    fun withChange(change: CalendarChange): CalendarState = copy(pending = pending + change)

    /** The server's answer to [sent] (the first changes of [pending]): answered changes leave the queue. */
    fun merged(sent: List<CalendarChange>, response: CalendarSyncResponse, now: Long): Merge {
        val answered = response.results.associateBy { it.id }
        val done = sent.filter { it.id in answered }.map { it.id }.toSet()
        val start = if (response.rev < base.rev) CalendarData() else base
        val visible = response.eventIds.toSet()
        val events = (start.events.associateBy { it.id } + response.events.associateBy { it.id })
            .values.filter { !it.deleted && it.id in visible }
        val data = CalendarData(
            rev = response.rev,
            events = events.sortedWith(compareBy({ it.values.startDate }, { it.values.startTime.orEmpty() })),
            categories = (start.categories.associateBy { it.id } + response.categories.associateBy { it.id })
                .values.filter { !it.deleted }.sortedBy { it.position },
            colors = (start.colors.associateBy { it.userId } + response.colors.associateBy { it.userId }).values.toList(),
            activities = response.activities,
            students = response.students,
            region = response.region,
            version = CalendarData.VERSION,
        )
        return Merge(
            state = CalendarState(data, pending.filterNot { it.id in done }, now),
            refused = response.results.filter { !it.ok },
            queued = response.results.filter { it.ok && it.queued },
        )
    }

    data class Merge(val state: CalendarState, val refused: List<ChangeResult>, val queued: List<ChangeResult>)
}

@Serializable
data class CalendarData(
    val rev: Long = 0,
    val events: List<CalendarEvent> = emptyList(),
    /** The circle's categories without deleted ones, in their order. */
    val categories: List<CalendarCategory> = emptyList(),
    val colors: List<PersonColor> = emptyList(),
    /** Extra activities put in the circle's calendar (from the Timetable). */
    val activities: List<ExtraActivity> = emptyList(),
    val students: List<CalendarStudent> = emptyList(),
    /** The circle's voivodeship (winter holidays); null = not chosen yet. */
    val region: Region? = null,
    /** Which app made this copy; an older one asks the server for everything once. */
    val version: Int = 0,
) {
    companion object {
        /** 1 = 0.8.0. Raise it when the phone must take everything again after an update. */
        const val VERSION = 1
    }

    val since: Long get() = if (version < VERSION) 0 else rev

    fun event(id: String?): CalendarEvent? = events.firstOrNull { it.id == id }

    fun category(id: String?): CalendarCategory? = categories.firstOrNull { it.id == id }

    /**
     * [change] as the phone shows it before the server answers; the server's rules (who may, approval) are not
     * guessed here: a refused change comes back and is taken away with the reason shown.
     */
    fun applied(change: CalendarChange): CalendarData = when (change.kind) {
        CalendarChangeKind.CREATE_EVENT -> {
            val values = change.values
            val id = change.eventId
            if (values == null || id == null || events.any { it.id == id }) this
            else copy(events = events + CalendarEvent(id, values, createdBy = "", createdAt = change.madeAt))
        }
        CalendarChangeKind.EDIT_EVENT -> mapEvent(change.eventId) { event ->
            change.values?.let { event.copy(values = it.copy(kind = event.values.kind), changedAt = change.madeAt) } ?: event
        }
        CalendarChangeKind.DELETE_EVENT -> copy(events = events.filterNot { it.id == change.eventId })
        CalendarChangeKind.EDIT_OCCURRENCE -> mapEvent(change.eventId) { event ->
            val date = change.date ?: return@mapEvent event
            val values = change.values?.copy(recurrence = pl.ambif.ambify.shared.Recurrence(), kind = event.values.kind) ?: return@mapEvent event
            event.copy(exceptions = event.exceptions.filterNot { it.date == date } + OccurrenceException(date, values = values))
        }
        CalendarChangeKind.DELETE_OCCURRENCE -> mapEvent(change.eventId) { event ->
            val date = change.date ?: return@mapEvent event
            event.copy(exceptions = event.exceptions.filterNot { it.date == date } + OccurrenceException(date, cancelled = true))
        }
        CalendarChangeKind.EDIT_FROM, CalendarChangeKind.DELETE_FROM -> {
            val event = event(change.eventId)
            val date = change.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            when {
                event == null || date == null -> this
                // From the first date: the whole event changes or goes.
                !date.isAfter(LocalDate.parse(event.values.startDate)) ->
                    if (change.kind == CalendarChangeKind.DELETE_FROM) copy(events = events - event)
                    else applied(change.copy(kind = CalendarChangeKind.EDIT_EVENT))
                else -> {
                    val cut = event.copy(
                        values = event.values.copy(recurrence = Calendars.endBefore(event.values.recurrence, date)),
                        exceptions = event.exceptions.filter { LocalDate.parse(it.date).isBefore(date) },
                    )
                    val next = change.values?.takeIf { change.kind == CalendarChangeKind.EDIT_FROM && change.newId != null }
                        ?.let { CalendarEvent(change.newId!!, it.copy(kind = event.values.kind), createdBy = "", createdAt = change.madeAt) }
                    copy(events = events.map { if (it.id == event.id) cut else it } + listOfNotNull(next).filter { n -> events.none { it.id == n.id } })
                }
            }
        }
        CalendarChangeKind.SAVE_CATEGORY -> change.category?.let { category ->
            val old = category(category.id)
            val saved = category.copy(name = category.name.trim(), position = old?.position ?: ((categories.maxOfOrNull { it.position } ?: -1) + 1))
            copy(categories = (categories.filterNot { it.id == category.id } + saved).sortedBy { it.position })
        } ?: this
        CalendarChangeKind.DELETE_CATEGORY -> change.category?.id?.let { id ->
            copy(
                categories = categories.filterNot { it.id == id },
                events = events.map { event ->
                    event.copy(
                        values = if (event.values.categoryId == id) event.values.copy(categoryId = null) else event.values,
                        exceptions = event.exceptions.map { e ->
                            e.copy(values = e.values?.let { v -> if (v.categoryId == id) v.copy(categoryId = null) else v })
                        },
                    )
                },
            )
        } ?: this
        CalendarChangeKind.SET_PERSON_COLOR -> change.color?.let { color ->
            copy(colors = colors.filterNot { it.userId == color.userId } + color)
        } ?: this
        CalendarChangeKind.SET_REGION -> copy(region = change.region)
    }

    private fun mapEvent(id: String?, block: (CalendarEvent) -> CalendarEvent) = copy(events = events.map { if (it.id == id) block(it) else it })
}
