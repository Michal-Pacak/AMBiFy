package pl.ambif.ambify.server.timetable

import org.jetbrains.exposed.v1.core.Table

// Mirrors of the timetable tables created by V005__roles_timetable.sql and V006__school_diary.sql (the SQL files are the source of truth).

object Students : Table("students") {
    val id = text("id")
    val organizationId = text("organization_id")
    val name = text("name")
    val clazz = text("clazz")
    val memberId = text("member_id").nullable()
    val createdAt = long("created_at")
    /** V019: school silence for the phones of [memberId], and who switched it on (a name). */
    val silent = bool("silent")
    val silencedBy = text("silenced_by").nullable()
    override val primaryKey = PrimaryKey(id)
}

object Lessons : Table("lessons") {
    val studentId = text("student_id")
    val date = text("date")
    val position = integer("position")
    val subject = text("subject")
    val room = text("room")
    val teacher = text("teacher")
    val time = text("time")
    val changeKind = text("change_kind").nullable()
    val changeNote = text("change_note")
    override val primaryKey = PrimaryKey(studentId, date, position)
}

object ExtraActivities : Table("extra_activities") {
    val id = text("id")
    val organizationId = text("organization_id")
    val studentId = text("student_id")
    val name = text("name")
    val place = text("place").nullable()
    val startDate = text("start_date")
    val startTime = text("start_time")
    val endTime = text("end_time")
    val recurrence = text("recurrence")
    val addToCalendar = bool("add_to_calendar")
    val calendars = text("calendars")
    val createdBy = text("created_by")
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

object ActivityReminders : Table("activity_reminders") {
    val activityId = text("activity_id")
    val memberId = text("member_id")
    val kind = text("kind")
    val minutesBefore = integer("minutes_before")
    override val primaryKey = PrimaryKey(activityId, memberId, kind, minutesBefore)
}

object DiaryConnections : Table("diary_connections") {
    val id = text("id")
    val organizationId = text("organization_id")
    val kind = text("kind")
    val addedBy = text("added_by")
    val credential = text("credential")
    val createdAt = long("created_at")
    val lastSyncAt = long("last_sync_at").nullable()
    val lastError = text("last_error").nullable()
    override val primaryKey = PrimaryKey(id)
}

object DiaryPupils : Table("diary_pupils") {
    val connectionId = text("connection_id")
    val pupilKey = text("pupil_key")
    val studentId = text("student_id")
    val school = text("school")
    override val primaryKey = PrimaryKey(connectionId, pupilKey)
}

/** V019: a phone (device session) of a student's account: may AMBiFy silence it, when it last reported. */
object SilencePhones : Table("school_silence_phones") {
    val sessionId = text("session_id")
    val userId = text("user_id")
    val allowed = bool("allowed")
    /** The phone was in the school silence when it reported. */
    val quiet = bool("quiet")
    /** V020: the parent's command (its time) this phone has applied. */
    val appliedAt = long("applied_at").nullable()
    val seenAt = long("seen_at")
    /** V021: why it was quiet (school, a schedule, a parent) and until when. */
    val why = text("why").nullable()
    val quietUntil = long("quiet_until").nullable()
    override val primaryKey = PrimaryKey(sessionId)
}

/** V019: a time the student switched the school silence off on a phone. */
object SilenceOffs : Table("school_silence_offs") {
    val sessionId = text("session_id")
    val userId = text("user_id")
    val offAt = long("off_at")
    val onAt = long("on_at").nullable()
    val untilAt = long("until_at").nullable()
    override val primaryKey = PrimaryKey(sessionId, offAt)
}

/** V020: the latest parent's command per student's account. */
object SilenceOverrides : Table("silence_overrides") {
    val userId = text("user_id")
    val kind = text("kind")
    val at = long("at")
    val untilAt = long("until_at").nullable()
    val byName = text("by_name")
    override val primaryKey = PrimaryKey(userId)
}

/** V021: a silence schedule of a student's phones; [days] "1,2,3" (Monday = 1), [pausedUntil] an ISO date. */
object SilenceScheduleRows : Table("silence_schedules") {
    val id = text("id")
    val studentId = text("student_id")
    val organizationId = text("organization_id")
    val name = text("name")
    val fromMin = integer("from_min")
    val toMin = integer("to_min")
    val days = text("days")
    val enabled = bool("enabled")
    val pausedUntil = text("paused_until").nullable()
    val byName = text("by_name")
    val createdAt = long("created_at")
    /** V024 (0.8.0, B-033): a one-time schedule's ISO date; null = weekly. */
    val onDate = text("on_date").nullable()
    override val primaryKey = PrimaryKey(id)
}
