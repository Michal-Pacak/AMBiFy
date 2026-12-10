package pl.ambif.ambify.features.calendar.data

import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import pl.ambif.ambify.features.lists.data.ListPeople
import pl.ambif.ambify.modules.timetable.PlannedReminder
import pl.ambif.ambify.modules.timetable.ReminderScheduler
import pl.ambif.ambify.shared.Feature

/**
 * B-047 (0.8.1): reminders of Calendar events (premium CALENDAR_REMINDERS). Until 0.8.0 they were only saved — nothing
 * planned them on the phone. Now every copy of a circle's calendar plans the reminders set for me, for the occurrences
 * of the next [DAYS_AHEAD] days (reminders reach at most 30 days back), in its own slot of [ReminderScheduler]; it runs
 * whenever the copy is saved (a change on the phone, every sync — also the background one every ~15 minutes).
 * All-day events: "X przed" counts from [ALL_DAY_AT] on the event's day (Michał's decision 10.12.2026).
 */
object CalendarReminders {
    val ALL_DAY_AT: LocalTime = LocalTime.of(8, 0)
    private const val DAYS_AHEAD = 31L
    private const val SLOT = "planned-calendar-"

    fun slot(communityId: String) = SLOT + communityId

    fun plan(context: Context, communityId: String, state: CalendarState, people: ListPeople) {
        val me = people.me
        val reminders = if (me == null || Feature.CALENDAR_REMINDERS !in people.features) emptyList()
        else remindersOf(state.view, me, LocalDate.now())
        ReminderScheduler.plan(context, reminders, slot(communityId))
    }

    /** Signing out: nothing of this circle rings any more. */
    fun cancel(context: Context, communityId: String) = ReminderScheduler.plan(context, emptyList(), slot(communityId))

    internal fun remindersOf(data: CalendarData, me: String, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<PlannedReminder> {
        // Waiting for approval = not in the circle's calendar yet: no reminder until it is.
        val shown = data.copy(events = data.events.filter { !it.deleted && !it.pending }, activities = emptyList())
        val occurrences = shown.days(today, today.plusDays(DAYS_AHEAD)).flatMap { it.events }.distinctBy { it.event.id to it.date }
        return occurrences.flatMap { occurrence ->
            val values = occurrence.values
            val day = occurrence.start
            val startTime = values.startTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
            val allDay = values.allDay || startTime == null
            val start = LocalDateTime.of(day, if (allDay) ALL_DAY_AT else startTime)
            val hours = if (allDay) {
                if (occurrence.multiDay) "${day.dayOfMonth}.${day.monthValue}–${occurrence.end.dayOfMonth}.${occurrence.end.monthValue}" else "cały dzień"
            } else listOfNotNull(values.startTime, values.endTime).joinToString("–")
            values.reminders.filter { it.memberId == me }.map { reminder ->
                val at = start.minusMinutes(reminder.minutesBefore.toLong())
                PlannedReminder(
                    id = "cal:${occurrence.event.id}|${occurrence.date}|${reminder.kind}|${reminder.minutesBefore}".hashCode(),
                    at = at.atZone(zone).toInstant().toEpochMilli(),
                    kind = reminder.kind,
                    title = "${values.title} ${whenText(at, start, allDay)}",
                    text = listOfNotNull("Kalendarz", hours, values.place?.ifBlank { null }).joinToString(" · "),
                )
            }
        }
    }

    /** "za 15 min", "za 2 godz.", "jutro", "za 14 dni (24.12)"; an all-day event: "dziś" / "jutro" / "za N dni". */
    internal fun whenText(at: LocalDateTime, start: LocalDateTime, allDay: Boolean): String {
        val days = ChronoUnit.DAYS.between(at.toLocalDate(), start.toLocalDate())
        val minutes = ChronoUnit.MINUTES.between(at, start)
        return when {
            allDay || minutes >= 24 * 60 -> when (days) {
                0L -> "dziś"
                1L -> "jutro"
                else -> "za $days dni (${start.dayOfMonth}.${start.monthValue})"
            }
            minutes <= 0 -> "teraz"
            minutes % 60 == 0L -> "za ${minutes / 60} godz."
            minutes > 60 -> "za ${minutes / 60} godz. ${minutes % 60} min"
            else -> "za $minutes min"
        }
    }
}
