package pl.ambif.ambify.features.calendar.data

import java.time.LocalDate
import pl.ambif.ambify.shared.CalendarEvent
import pl.ambif.ambify.shared.Calendars
import pl.ambif.ambify.shared.EventKind
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.ExtraActivity
import pl.ambif.ambify.shared.PolishHolidays
import pl.ambif.ambify.shared.Recurrences
import pl.ambif.ambify.shared.SchoolBreak
import pl.ambif.ambify.shared.SchoolYears

/**
 * One occurrence of an event: [date] is its original date (the key of "Tylko to"), [values] already with the
 * occurrence's own changes, [start]–[end] the days it covers (several for a multi-day event).
 */
data class EventOccurrence(
    val event: CalendarEvent,
    val date: LocalDate,
    val values: EventValues,
    val start: LocalDate,
    val end: LocalDate,
) {
    val multiDay: Boolean get() = end.isAfter(start)
    val repeated: Boolean get() = event.values.recurrence.frequency != pl.ambif.ambify.shared.Frequency.NONE
}

/** An extra activity on [date] (from the Timetable, edited there). */
data class ActivityOccurrence(val activity: ExtraActivity, val date: LocalDate)

/** A school break or a school day off over a day: from the MEN calendar ([schoolBreak]) or typed in ([dayOff]). */
data class BreakLine(val name: String, val from: LocalDate, val to: LocalDate, val schoolBreak: SchoolBreak? = null, val dayOff: CalendarEvent? = null)

/** What a day shows (kanwa plansza 6): the holiday and breaks on its top line, then the events and activities. */
data class CalendarDay(
    val date: LocalDate,
    val holiday: PolishHolidays.Holiday? = null,
    val breaks: List<BreakLine> = emptyList(),
    val events: List<EventOccurrence> = emptyList(),
    val activities: List<ActivityOccurrence> = emptyList(),
) {
    /** Events and activities, for the dots and the number in the circle (holidays and breaks do not count — B1). */
    val count: Int get() = events.size + activities.size
}

/**
 * Days of the calendar between [from] and [to] (inclusive), computed on the phone from the rules (repeated events are
 * one rule each, so every month works offline). School days off typed in ([EventKind.SCHOOL_DAY_OFF]) are breaks,
 * not events; together with the MEN calendar and holidays they are skipped by rules with "Pomijaj dni wolne".
 */
fun CalendarData.days(from: LocalDate, to: LocalDate): List<CalendarDay> {
    val daysOff = events.filter { it.values.kind == EventKind.SCHOOL_DAY_OFF }
    val ordinary = events.filter { it.values.kind == EventKind.EVENT }
    val offLines = daysOff.flatMap { off -> occurrencesOf(off, from, to, { false }) }
        .map { BreakLine(it.values.title, it.start, it.end, dayOff = it.event) }
    val menLines = SchoolYears.breaks(region, from, to).map { BreakLine(it.name, LocalDate.parse(it.from), LocalDate.parse(it.to), schoolBreak = it) }
    val breaks = menLines + offLines
    val free: (LocalDate) -> Boolean = { date -> SchoolYears.isFree(date, region) || offLines.any { !date.isBefore(it.from) && !date.isAfter(it.to) } }
    val occurrences = ordinary.flatMap { occurrencesOf(it, from, to, free) }
    val activityDates = activities.flatMap { activity ->
        Recurrences.occurrences(LocalDate.parse(activity.startDate), activity.recurrence, from, to, free).map { ActivityOccurrence(activity, it) }
    }
    val holidays = (from.year..to.year).flatMap { PolishHolidays.of(it) }.associateBy { LocalDate.parse(it.date) }
    return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { day ->
        CalendarDay(
            date = day,
            holiday = holidays[day],
            breaks = breaks.filter { !day.isBefore(it.from) && !day.isAfter(it.to) },
            events = occurrences.filter { !day.isBefore(it.start) && !day.isAfter(it.end) }
                .sortedWith(compareBy({ !it.values.allDay }, { it.values.startTime.orEmpty() }, { it.values.title })),
            activities = activityDates.filter { it.date == day }.sortedBy { it.activity.startTime },
        )
    }.toList()
}

/** The occurrences of [event] that touch [from]–[to], with "Tylko to" changes (also moved to another day) applied. */
private fun occurrencesOf(event: CalendarEvent, from: LocalDate, to: LocalDate, free: (LocalDate) -> Boolean): List<EventOccurrence> {
    val first = LocalDate.parse(event.values.startDate)
    val length = LocalDate.parse(event.values.endDate).toEpochDay() - first.toEpochDay()
    val changed = event.exceptions.filter { it.values != null }.associateBy { it.date }
    // A changed occurrence may have moved: look a bit around the range for its original date.
    val dates = Calendars.occurrences(event, from.minusDays(MOVE_MARGIN), to.plusDays(MOVE_MARGIN), free)
    return dates.mapNotNull { date ->
        val own = changed[date.toString()]?.values
        val start = own?.let { LocalDate.parse(it.startDate) } ?: date
        val end = own?.let { LocalDate.parse(it.endDate) } ?: date.plusDays(length)
        val values = own ?: event.values.copy(startDate = date.toString(), endDate = date.plusDays(length).toString())
        EventOccurrence(event, date, values, start, end).takeIf { !end.isBefore(from) && !start.isAfter(to) }
    }
}

private const val MOVE_MARGIN = 62L
