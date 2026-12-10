package pl.ambif.ambify.shared

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.Serializable

object TimetablePaths {
    /** GET ?week=YYYY-MM-DD (any day of the week): lessons, extra activities and their dates for that week. */
    const val TIMETABLE = "/timetable"
    const val EXTRAS = "/timetable/extras"
    const val STUDENTS = "/timetable/students"
    /** GET: the community's school diary connections; POST …/{id}/sync, DELETE …/{id}. */
    const val DIARY = "/timetable/diary"
    /** POST [DiaryConnectRequest]: connects an eduVulcan parent account. */
    const val DIARY_VULCAN = "/timetable/diary/vulcan"
    /**
     * School silence: GET the students' phones and when the silence was switched off ([StudentSilence]);
     * POST [SilenceReport] from a phone; PUT `/timetable/students/{id}/silence` [SilenceSwitch] switches it.
     */
    const val SILENCE = "/timetable/silence"
    /** 0.7.11: POST [SilenceCommand] — a parent silences the student's phones or gives them their sound back. */
    const val SILENCE_COMMAND = "/timetable/silence/command"
    /** 0.7.11: GET [MySilence] — the student's phone asks what the parents set (after a push or at start). */
    const val SILENCE_MINE = "/timetable/silence/mine"
    /** 0.7.12: POST [SilenceScheduleRequest] adds a schedule; PUT …/{id} changes it, DELETE …/{id} removes it. */
    const val SILENCE_SCHEDULES = "/timetable/silence/schedules"
}

/** A student from the school diary in a community; [memberId] links them to a member's account (optional). */
@Serializable
data class Student(
    val id: String,
    val name: String,
    val clazz: String,
    val memberId: String? = null,
    val avatar: Avatar? = null,
    /** School silence: the phones of [memberId] go fully quiet from the first to the last lesson of the day. */
    val silent: Boolean = false,
    /** Who switched [silent] on (a name), for the student's own phone. */
    val silencedBy: String? = null,
)

/** One lesson; [date] is ISO (2026-11-02), [time] as the diary gives it ("08:00-08:45"). */
@Serializable
data class Lesson(
    val date: String,
    val position: Int,
    val subject: String,
    val room: String,
    val teacher: String,
    val time: String,
    /** A change from the diary: cancelled, a substitute teacher, another room or day. */
    val change: LessonChange? = null,
)

@Serializable
enum class ChangeKind { CANCELLED, SUBSTITUTION, CHANGED }

/** [note]: what the diary says about it ("Nieobecność nauczyciela", "przeniesiona na 5.11"), may be empty. */
@Serializable
data class LessonChange(val kind: ChangeKind, val note: String = "")

@Serializable
enum class Frequency { NONE, DAILY, WEEKLY, MONTHLY, YEARLY }

@Serializable
enum class MonthMode { DAY_OF_MONTH, NTH_WEEKDAY }

/**
 * When an activity repeats: every [interval] days/weeks/months/years from its first date. Weekly on [weekdays]
 * (1 = Monday … 7 = Sunday; empty = the first date's weekday), monthly on the same day of the month or on the
 * same n-th weekday ("1st Wednesday"). Ends on [endDate] (inclusive) or after [count] times, else never.
 * [skipSchoolFree]: no activity on school days without lessons in the timetable (holidays, days off).
 */
@Serializable
data class Recurrence(
    val frequency: Frequency = Frequency.NONE,
    val interval: Int = 1,
    val weekdays: List<Int> = emptyList(),
    val monthMode: MonthMode = MonthMode.DAY_OF_MONTH,
    val endDate: String? = null,
    val count: Int? = null,
    val skipSchoolFree: Boolean = false,
)

@Serializable
enum class ReminderKind { NOTIFICATION, ALARM }

/** A reminder for one member (on their own phones): a notification or an alarm, [minutesBefore] the start. */
@Serializable
data class Reminder(val memberId: String, val kind: ReminderKind, val minutesBefore: Int) {
    companion object {
        /** B-046 (0.8.1): at most 30 days before, in the Calendar and the Timetable alike (the Timetable had 7 days). */
        const val MAX_MINUTES = 30 * 24 * 60
    }
}

@Serializable
data class ExtraActivity(
    val id: String,
    val studentId: String,
    val name: String,
    val place: String? = null,
    val startDate: String,
    val startTime: String,
    val endTime: String,
    val recurrence: Recurrence = Recurrence(),
    val reminders: List<Reminder> = emptyList(),
    val addToCalendar: Boolean = false,
    val calendars: List<String> = emptyList(),
    val createdByName: String = "",
)

/** A new activity (or a change of one): for one or more students at once. */
@Serializable
data class ExtraActivityRequest(
    val studentIds: List<String>,
    val name: String,
    val place: String? = null,
    val startDate: String,
    val startTime: String,
    val endTime: String,
    val recurrence: Recurrence = Recurrence(),
    val reminders: List<Reminder> = emptyList(),
    val addToCalendar: Boolean = false,
    val calendars: List<String> = emptyList(),
)

/** An activity on a given date (one occurrence of its recurrence). */
@Serializable
data class Occurrence(val activityId: String, val date: String)

@Serializable
data class TimetableWeek(
    /** Monday of the week shown. */
    val monday: String,
    val students: List<Student>,
    /** Lessons per student id. */
    val lessons: Map<String, List<Lesson>>,
    val activities: List<ExtraActivity>,
    val occurrences: List<Occurrence>,
    /** The community has a school diary connected (else the empty plan explains how to connect it). */
    val diaryConnected: Boolean = false,
    /** Who may connect the diary (names), for the empty plan of those who may not. */
    val diaryLinkers: List<String> = emptyList(),
    /** B-014 pkt 3: the oldest last good update of the community's diary connections (epoch millis); null = none yet. */
    val diarySyncedAt: Long? = null,
)

/**
 * B-014 pkt 3: the server updates the plans from the diaries at 4:00 and 18:00 (Polish time). The plan is late when
 * its last good update is older than the last update that should have happened, with 30 minutes to do it.
 */
object DiaryUpdates {
    val HOURS: List<Int> = listOf(4, 18)
    private const val SLACK_MINUTES = 30L

    /** The last update that should have finished by [now]. */
    fun lastDue(now: java.time.LocalDateTime): java.time.LocalDateTime {
        val edge = now.minusMinutes(SLACK_MINUTES)
        return listOf(edge.toLocalDate(), edge.toLocalDate().minusDays(1))
            .flatMap { day -> HOURS.map { day.atTime(it, 0) } }
            .filter { !it.isAfter(edge) }
            .max()
    }

    fun late(syncedAt: java.time.LocalDateTime?, now: java.time.LocalDateTime): Boolean =
        syncedAt != null && syncedAt.isBefore(lastDue(now))
}

/** Saved at once ([activities]), or waiting for approval ([queued]) when the role may do it only after approval. */
@Serializable
data class ExtraSaveResult(val activities: List<ExtraActivity> = emptyList(), val queued: RequestQueued? = null)

@Serializable
data class StudentLink(val memberId: String?)

@Serializable
enum class DiaryKind { VULCAN }

/** The one-time tokens from https://eduvulcan.pl/api/ap (one per child, valid about an hour). */
@Serializable
data class DiaryConnectRequest(val tokens: List<String>)

@Serializable
data class DiaryPupil(val studentId: String, val name: String, val clazz: String, val school: String = "")

/** A parent account of a school diary connected to the community; [lastError] when the last update failed. */
@Serializable
data class DiaryConnection(
    val id: String,
    val kind: DiaryKind,
    val addedByName: String,
    val pupils: List<DiaryPupil>,
    val lastSyncAt: Long? = null,
    val lastError: String? = null,
)

object Recurrences {
    private const val MAX_STEPS = 5000

    /**
     * Dates of an activity starting on [start] that fall between [from] and [to] (inclusive).
     * [schoolFree] tells which dates have no lessons although they should (used with [Recurrence.skipSchoolFree]).
     */
    fun occurrences(
        start: LocalDate,
        rule: Recurrence,
        from: LocalDate,
        to: LocalDate,
        schoolFree: (LocalDate) -> Boolean = { false },
    ): List<LocalDate> {
        val end = rule.endDate?.let(LocalDate::parse)
        val result = mutableListOf<LocalDate>()
        var made = 0
        for (date in generate(start, rule)) {
            if (date.isAfter(to) || (end != null && date.isAfter(end))) break
            if (rule.count != null && made >= rule.count) break
            made++
            if (date.isBefore(from)) continue
            if (rule.skipSchoolFree && schoolFree(date)) continue
            result += date
        }
        return result
    }

    /** All dates of the rule in order, from [start] on (without the end and the skipped days). */
    private fun generate(start: LocalDate, rule: Recurrence): Sequence<LocalDate> = sequence {
        val step = rule.interval.coerceAtLeast(1).toLong()
        when (rule.frequency) {
            Frequency.NONE -> yield(start)
            Frequency.DAILY -> for (i in 0 until MAX_STEPS) yield(start.plusDays(i * step))
            Frequency.WEEKLY -> {
                val days = rule.weekdays.filter { it in 1..7 }.ifEmpty { listOf(start.dayOfWeek.value) }.sorted()
                val firstMonday = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                for (week in 0 until MAX_STEPS) {
                    val monday = firstMonday.plusWeeks(week * step)
                    for (day in days) {
                        val date = monday.plusDays(day - 1L)
                        if (!date.isBefore(start)) yield(date)
                    }
                }
            }
            Frequency.MONTHLY -> {
                val nth = (start.dayOfMonth - 1) / 7 + 1
                for (i in 0 until MAX_STEPS) {
                    val month = start.withDayOfMonth(1).plusMonths(i * step)
                    val date = when (rule.monthMode) {
                        MonthMode.DAY_OF_MONTH -> if (start.dayOfMonth <= month.lengthOfMonth()) month.withDayOfMonth(start.dayOfMonth) else null
                        MonthMode.NTH_WEEKDAY -> month.with(TemporalAdjusters.dayOfWeekInMonth(nth, start.dayOfWeek))
                            .takeIf { it.month == month.month }
                    }
                    if (date != null && !date.isBefore(start)) yield(date)
                }
            }
            Frequency.YEARLY -> for (i in 0 until MAX_STEPS) {
                val year = start.plusYears(i * step)
                if (year.dayOfMonth == start.dayOfMonth) yield(year)
            }
        }
    }

    /** Monday of the week [date] is in. */
    fun mondayOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}

@Serializable
data class SilenceSwitch(val enabled: Boolean)

/**
 * The student switched the school silence off on a phone at [offAt]; [onAt] when they put it back on, else it stayed
 * off until [until] (the end of that day's lessons).
 */
@Serializable
data class SilenceOff(val offAt: Long, val onAt: Long? = null, val until: Long? = null)

/**
 * What a phone tells the server: whether Android lets AMBiFy silence it, whether it is in the school silence now
 * ([quiet]; sent at every change), and the recent times it was switched off.
 */
@Serializable
data class SilenceReport(
    val allowed: Boolean,
    val quiet: Boolean = false,
    val offs: List<SilenceOff> = emptyList(),
    /** 0.7.11: the [SilenceOverride.at] this phone has applied (the parent sees whether the command arrived). */
    val appliedAt: Long? = null,
    /** 0.7.12: why it is quiet now ("Szkoła", a schedule's name, or the parent's name) and until when. */
    val why: String? = null,
    val until: Long? = null,
)

/** One phone of a student's account: its name, whether it may be silenced, when it last reported, the last 7 days' offs. */
@Serializable
data class SilencePhone(
    val name: String,
    val allowed: Boolean,
    val seenAt: Long,
    val offs: List<SilenceOff> = emptyList(),
    val quiet: Boolean = false,
    val appliedAt: Long? = null,
    val why: String? = null,
    val until: Long? = null,
)

@Serializable
data class StudentSilence(
    val studentId: String,
    val phones: List<SilencePhone> = emptyList(),
    val override: SilenceOverride? = null,
    /** 0.7.12: the student's silence schedules. */
    val schedules: List<SilenceSchedule> = emptyList(),
)

/**
 * 0.7.12: a silence schedule of a student's phones — [from] to [to] in minutes of the day (past midnight when [to] is
 * earlier), on [days] (1 = Monday … 7 = Sunday; the day it starts). [enabled]: the switch. [pausedUntil]: an ISO date —
 * the periods starting on or before it are skipped ([SilenceSchedules.FOREVER]: until resumed). [by]: who set it.
 * 0.8.0 (B-033, plansza 15b): [date] — an ISO date: a one-time schedule, only on that day ([days] do not count).
 */
@Serializable
data class SilenceSchedule(
    val id: String,
    val studentId: String,
    val name: String,
    val from: Int,
    val to: Int,
    val days: List<Int>,
    val enabled: Boolean = true,
    val pausedUntil: String? = null,
    val by: String = "",
    val date: String? = null,
) {
    /** A one-time schedule whose day is over (its period may still run past midnight into today). */
    fun over(today: LocalDate): Boolean = date != null && date < (if (to < from) today.minusDays(1) else today).toString()
}

@Serializable
data class SilenceScheduleRequest(
    val studentId: String,
    val name: String,
    val from: Int,
    val to: Int,
    val days: List<Int>,
    val enabled: Boolean = true,
    val pausedUntil: String? = null,
    /** 0.8.0: a one-time schedule on this ISO date; null = weekly on [days]. */
    val date: String? = null,
)

/** One period of a schedule: local start and end. */
data class SchedulePeriod(val schedule: SilenceSchedule, val start: java.time.LocalDateTime, val end: java.time.LocalDateTime)

object SilenceSchedules {
    const val FOREVER = "9999-12-31"
    const val MAX_PER_STUDENT = 10
    const val MAX_NAME = 40

    /** The periods starting from [first] to [last] (dates), switched off and paused ones left out. */
    fun periods(schedules: List<SilenceSchedule>, first: LocalDate, last: LocalDate): List<SchedulePeriod> {
        val out = mutableListOf<SchedulePeriod>()
        var day = first
        while (!day.isAfter(last)) {
            for (schedule in schedules) {
                if (!schedule.enabled) continue
                if (schedule.date != null) {
                    if (day.toString() != schedule.date) continue
                } else {
                    if (day.dayOfWeek.value !in schedule.days) continue
                    if (schedule.pausedUntil != null && day.toString() <= schedule.pausedUntil) continue
                }
                val start = day.atStartOfDay().plusMinutes(schedule.from.toLong())
                val end = (if (schedule.to > schedule.from) day else day.plusDays(1)).atStartOfDay().plusMinutes(schedule.to.toLong())
                out += SchedulePeriod(schedule, start, end)
            }
            day = day.plusDays(1)
        }
        return out.sortedBy { it.start }
    }

    /** "21:00" from minutes of the day. */
    fun clock(minutes: Int) = "${minutes / 60}:%02d".format(minutes % 60)

    /** "pn–pt", "codziennie", "sb, nd", "pn, śr, pt". */
    fun daysText(days: List<Int>): String {
        val names = listOf("pn", "wt", "śr", "cz", "pt", "sb", "nd")
        val sorted = days.distinct().sorted()
        return when {
            sorted.size == 7 -> "codziennie"
            sorted == listOf(1, 2, 3, 4, 5) -> "pn–pt"
            sorted == listOf(6, 7) -> "weekend"
            else -> sorted.joinToString(", ") { names[it - 1] }
        }
    }
}

/**
 * 0.7.11: what a parent set from the app, the latest one per student's account. QUIET: the phone is silent from [at]
 * until [until] (null: until a parent gives the sound back). LOUD: the silences going on at [at] end (a school day's
 * silence until the end of that day). [by]: the parent's name.
 */
@Serializable
data class SilenceOverride(val kind: OverrideKind, val at: Long, val until: Long? = null, val by: String = "")

@Serializable
enum class OverrideKind { QUIET, LOUD }

/** A parent's command: [quiet] true = silence until [until] (null: until given back), false = sound back now. */
@Serializable
data class SilenceCommand(val studentId: String, val quiet: Boolean, val until: Long? = null)

/** 0.7.12: what the student's own phone needs: the parents' latest command and the schedules. */
@Serializable
data class MySilence(val override: SilenceOverride? = null, val schedules: List<SilenceSchedule> = emptyList())

/** The school silence of one day: from the start of the first lesson that takes place to the end of the last one. */
object SchoolSilence {
    /** Phones that have not reported for this long are shown as "not heard from". */
    const val QUIET_AFTER_MILLIS = 3L * 24 * 60 * 60 * 1000

    fun window(lessons: List<Lesson>, date: String): Pair<java.time.LocalTime, java.time.LocalTime>? {
        val spans = lessons.filter { it.date == date && it.change?.kind != ChangeKind.CANCELLED }.mapNotNull { span(it.time) }
        if (spans.isEmpty()) return null
        return spans.minOf { it.first } to spans.maxOf { it.second }
    }

    /** "08:00-08:45" → 8:00 and 8:45; null when the diary sent something else. */
    fun span(time: String): Pair<java.time.LocalTime, java.time.LocalTime>? = runCatching {
        val (from, to) = time.split("-", "–").map { java.time.LocalTime.parse(it.trim().padStart(5, '0')) }
        from to to
    }.getOrNull()
}
