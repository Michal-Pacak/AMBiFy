package pl.ambif.ambify.server.timetable

import io.ktor.http.HttpStatusCode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.between
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import java.util.UUID
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import pl.ambif.ambify.server.accounts.AccountService
import pl.ambif.ambify.server.accounts.ApiException
import pl.ambif.ambify.server.accounts.Membership
import pl.ambif.ambify.server.accounts.Secrets
import pl.ambif.ambify.server.accounts.UserSession
import pl.ambif.ambify.server.accounts.Users
import pl.ambif.ambify.server.accounts.Validate
import pl.ambif.ambify.shared.Action
import pl.ambif.ambify.shared.Avatar
import pl.ambif.ambify.shared.AvatarShape
import pl.ambif.ambify.shared.Avatars
import pl.ambif.ambify.shared.CalendarStudent
import pl.ambif.ambify.shared.ExtraActivity
import pl.ambif.ambify.shared.ExtraActivityRequest
import pl.ambif.ambify.shared.ExtraSaveResult
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.ChangeKind
import pl.ambif.ambify.shared.DiaryConnection
import pl.ambif.ambify.shared.DiaryKind
import pl.ambif.ambify.shared.DiaryPupil
import pl.ambif.ambify.shared.Lesson
import pl.ambif.ambify.shared.LessonChange
import pl.ambif.ambify.shared.Mode
import pl.ambif.ambify.shared.ModuleId
import pl.ambif.ambify.shared.Occurrence
import pl.ambif.ambify.shared.Recurrence
import pl.ambif.ambify.shared.Recurrences
import pl.ambif.ambify.shared.Reminder
import pl.ambif.ambify.shared.ReminderKind
import pl.ambif.ambify.shared.SilenceOff
import pl.ambif.ambify.shared.SilencePhone
import pl.ambif.ambify.shared.SilenceReport
import pl.ambif.ambify.shared.Student
import pl.ambif.ambify.shared.StudentSilence
import pl.ambif.ambify.shared.MySilence
import pl.ambif.ambify.shared.OverrideKind
import pl.ambif.ambify.shared.SilenceCommand
import pl.ambif.ambify.shared.SilenceOverride
import pl.ambif.ambify.shared.SilenceSchedule
import pl.ambif.ambify.shared.SilenceScheduleRequest
import pl.ambif.ambify.shared.SilenceSchedules
import pl.ambif.ambify.server.accounts.Sessions
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.less
import pl.ambif.ambify.shared.TimetableWeek
import pl.ambif.ambify.server.timetable.diary.DiaryException
import pl.ambif.ambify.server.timetable.diary.DiaryPupilData
import pl.ambif.ambify.server.timetable.diary.EduVulcan
import pl.ambif.ambify.server.timetable.diary.SchoolDiary
import pl.ambif.ambify.server.timetable.diary.Vault
import org.jetbrains.exposed.v1.core.neq
import org.slf4j.LoggerFactory

/** What waits for approval when someone may add an activity (or set reminders) only after approval. */
@Serializable
private data class QueuedActivities(val request: ExtraActivityRequest)

/**
 * The timetable: lessons from the school diary (eduVulcan, read by the server itself), the community's students and
 * their extra activities with recurrence and reminders. What a role may do comes from the permission table
 * (Action.TIMETABLE_*). The diary's keys are kept encrypted by [vault].
 */
class TimetableService(
    private val database: Database,
    private val accounts: AccountService,
    private val vault: Vault = Vault.random(),
    private val diaries: Map<DiaryKind, SchoolDiary> = mapOf(DiaryKind.VULCAN to EduVulcan()),
    private val clock: () -> Long = System::currentTimeMillis,
    private val today: () -> LocalDate = LocalDate::now,
    /** 0.7.11: wakes a user's phones (push), after a parent's command. */
    private val wake: (userId: String) -> Unit = {},
) {
    private val log = LoggerFactory.getLogger(TimetableService::class.java)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    init {
        val runApproved: (String, String, String) -> Unit = { organizationId, requesterId, payload ->
            insertActivities(organizationId, requesterId, json.decodeFromString<QueuedActivities>(payload).request)
        }
        accounts.approvalHandlers[Action.TIMETABLE_EXTRA_OTHERS] = runApproved
        accounts.approvalHandlers[Action.TIMETABLE_REMIND_OTHERS] = runApproved
    }

    // --- the school diary ---

    /**
     * Connects a parent account of the diary with its one-time grant (eduVulcan: the tokens from /api/ap), takes its
     * pupils into the community and reads their lessons at once. A pupil already in the community (from another
     * parent account, or a student of that first name) stays the same student, with their member link and activities.
     * An older connection seeing only these pupils (connecting again after an error) is replaced.
     */
    fun connectDiary(session: UserSession, kind: DiaryKind, grant: List<String>): DiaryConnection {
        val membership = transaction(database) { linker(session) }
        val diary = diaries.getValue(kind)
        val link = try {
            diary.connect(grant)
        } catch (e: DiaryException) {
            throw ApiException(HttpStatusCode.BadGateway, "diary", e.message.orEmpty())
        }
        val connectionId = Secrets.id()
        val replaced = transaction(database) {
            val organizationId = membership.organizationId
            DiaryConnections.insert {
                it[id] = connectionId
                it[DiaryConnections.organizationId] = organizationId
                it[DiaryConnections.kind] = kind.name
                it[addedBy] = membership.user[Users.id]
                it[credential] = vault.seal(link.credential)
                it[createdAt] = clock()
            }
            link.pupils.forEach { addPupil(organizationId, connectionId, it) }
            val keys = link.pupils.map { it.key }.toSet()
            DiaryConnections.selectAll()
                .where { (DiaryConnections.organizationId eq organizationId) and (DiaryConnections.id neq connectionId) }
                .filter { row -> pupilKeys(row[DiaryConnections.id]).let { it.isNotEmpty() && keys.containsAll(it) } }
                .map { row -> row[DiaryConnections.credential].also { DiaryConnections.deleteWhere { id eq row[DiaryConnections.id] } } }
        }
        replaced.forEach { runCatching { diary.disconnect(vault.open(it)) } }
        sync(connectionId)
        return transaction(database) { connection(connectionId) }
    }

    fun diaryConnections(session: UserSession): List<DiaryConnection> = transaction(database) {
        val membership = linker(session)
        DiaryConnections.selectAll().where { DiaryConnections.organizationId eq membership.organizationId }
            .orderBy(DiaryConnections.createdAt).map { connection(it[DiaryConnections.id]) }
    }

    /** "Odśwież teraz": the connection's lessons read again at once. */
    fun syncDiary(session: UserSession, connectionId: String): DiaryConnection {
        transaction(database) { ownConnection(linker(session), connectionId) }
        sync(connectionId)
        return transaction(database) { connection(connectionId) }
    }

    /** Forgets the connection (the diary is told, if it answers); its students and their lessons stay. */
    fun disconnectDiary(session: UserSession, connectionId: String) {
        val row = transaction(database) {
            ownConnection(linker(session), connectionId).also { DiaryConnections.deleteWhere { id eq connectionId } }
        }
        runCatching { diaries.getValue(DiaryKind.valueOf(row[DiaryConnections.kind])).disconnect(vault.open(row[DiaryConnections.credential])) }
    }

    /** The update of every connection (4:00 and 18:00, [DiarySchedule]). */
    fun syncAllDiaries() {
        val ids = transaction(database) { DiaryConnections.selectAll().map { it[DiaryConnections.id] } }
        ids.forEach { runCatching { sync(it) }.onFailure { e -> log.warn("Diary update of {} failed", it, e) } }
    }

    /**
     * Reads the pupils (a new one appears, e.g. after a new school year) and their lessons from a week ago to four
     * weeks ahead; the lessons in that range are replaced. A failure is kept as the connection's last error.
     */
    private fun sync(connectionId: String) {
        val row = transaction(database) { DiaryConnections.selectAll().where { DiaryConnections.id eq connectionId }.singleOrNull() } ?: return
        val diary = diaries.getValue(DiaryKind.valueOf(row[DiaryConnections.kind]))
        val from = Recurrences.mondayOf(today()).minusWeeks(1)
        val to = Recurrences.mondayOf(today()).plusWeeks(5).minusDays(1)
        try {
            val credential = vault.open(row[DiaryConnections.credential])
            val pupils = diary.pupils(credential)
            val lessons = pupils.associate { it.key to diary.lessons(credential, it.key, from, to) }
            transaction(database) {
                val organizationId = row[DiaryConnections.organizationId]
                val known = DiaryPupils.selectAll().where { DiaryPupils.connectionId eq connectionId }
                    .associate { it[DiaryPupils.pupilKey] to it[DiaryPupils.studentId] }
                for (pupil in pupils) {
                    val studentId = known[pupil.key] ?: addPupil(organizationId, connectionId, pupil)
                    if (pupil.clazz.isNotBlank()) Students.update({ Students.id eq studentId }) { it[clazz] = pupil.clazz }
                    Lessons.deleteWhere { (Lessons.studentId eq studentId) and (date.between(from.toString(), to.toString())) }
                    lessons[pupil.key].orEmpty().forEach { lesson ->
                        Lessons.insert {
                            it[Lessons.studentId] = studentId
                            it[date] = lesson.date.toString()
                            it[position] = lesson.position
                            it[subject] = lesson.subject
                            it[room] = lesson.room
                            it[teacher] = lesson.teacher
                            it[time] = lesson.time
                            it[changeKind] = lesson.change?.kind?.name
                            it[changeNote] = lesson.change?.note.orEmpty()
                        }
                    }
                }
                DiaryConnections.update({ DiaryConnections.id eq connectionId }) {
                    it[lastSyncAt] = clock()
                    it[lastError] = null
                }
            }
        } catch (e: DiaryException) {
            transaction(database) { DiaryConnections.update({ DiaryConnections.id eq connectionId }) { it[lastError] = e.message } }
        }
    }

    /** The student a pupil of the diary is: the same pupil seen by another account, a free student of that first name, or a new one. */
    private fun addPupil(organizationId: String, connectionId: String, pupil: DiaryPupilData): String {
        val community = DiaryPupils.join(DiaryConnections, org.jetbrains.exposed.v1.core.JoinType.INNER, DiaryPupils.connectionId, DiaryConnections.id)
            .selectAll().where { DiaryConnections.organizationId eq organizationId }.toList()
        val studentId = community.firstOrNull { it[DiaryPupils.pupilKey] == pupil.key }?.get(DiaryPupils.studentId) ?: run {
            val taken = community.map { it[DiaryPupils.studentId] }.toSet()
            val sameName = Students.selectAll().where { (Students.organizationId eq organizationId) and (Students.name eq pupil.firstName) }.singleOrNull()
            when {
                sameName == null -> upsertStudent(organizationId, pupil.firstName, pupil.clazz)
                sameName[Students.id] !in taken -> sameName[Students.id]
                else -> upsertStudent(organizationId, "${pupil.firstName} ${pupil.surname.take(1)}.".trim(), pupil.clazz)
            }
        }
        DiaryPupils.deleteWhere { (DiaryPupils.connectionId eq connectionId) and (pupilKey eq pupil.key) }
        DiaryPupils.insert {
            it[DiaryPupils.connectionId] = connectionId
            it[pupilKey] = pupil.key
            it[DiaryPupils.studentId] = studentId
            it[school] = pupil.school
        }
        return studentId
    }

    private fun pupilKeys(connectionId: String): Set<String> =
        DiaryPupils.selectAll().where { DiaryPupils.connectionId eq connectionId }.map { it[DiaryPupils.pupilKey] }.toSet()

    private fun connection(connectionId: String): DiaryConnection {
        val row = DiaryConnections.selectAll().where { DiaryConnections.id eq connectionId }.single()
        val addedBy = Users.selectAll().where { Users.id eq row[DiaryConnections.addedBy] }.singleOrNull()?.get(Users.name).orEmpty()
        val pupils = DiaryPupils.join(Students, org.jetbrains.exposed.v1.core.JoinType.INNER, DiaryPupils.studentId, Students.id).selectAll()
            .where { DiaryPupils.connectionId eq connectionId }.orderBy(Students.createdAt)
            .map { DiaryPupil(it[Students.id], it[Students.name], it[Students.clazz], it[DiaryPupils.school]) }
        return DiaryConnection(connectionId, DiaryKind.valueOf(row[DiaryConnections.kind]), addedBy, pupils, row[DiaryConnections.lastSyncAt], row[DiaryConnections.lastError])
    }

    private fun ownConnection(membership: Membership, connectionId: String): ResultRow =
        DiaryConnections.selectAll()
            .where { (DiaryConnections.id eq connectionId) and (DiaryConnections.organizationId eq membership.organizationId) }
            .singleOrNull() ?: throw ApiException(HttpStatusCode.NotFound, "not_found", "Nie znaleziono.")

    private fun linker(session: UserSession): Membership {
        accounts.requireModule(session, ModuleId.TIMETABLE)
        return accounts.requireAction(session, Action.TIMETABLE_LINK_VULCAN)
    }

    /** The week of [day] (Monday to Sunday): every student's lessons, the activities and their dates in that week. */
    fun week(session: UserSession, day: LocalDate): TimetableWeek = transaction(database) {
        val membership = viewer(session)
        val monday = Recurrences.mondayOf(day)
        val sunday = monday.plusDays(6)
        val me = membership.user[Users.id]
        // "View all" shows every student; otherwise only students linked to the caller's own account.
        val students = students(membership.organizationId).let { all -> if (seesAll(membership)) all else all.filter { it.memberId == me } }
        val lessons = students.associate { student ->
            student.id to Lessons.selectAll()
                .where { (Lessons.studentId eq student.id) and (Lessons.date.between(monday.toString(), sunday.toString())) }
                .orderBy(Lessons.date).orderBy(Lessons.position)
                .map {
                    val change = it[Lessons.changeKind]?.let { kind -> LessonChange(ChangeKind.valueOf(kind), it[Lessons.changeNote]) }
                    Lesson(it[Lessons.date], it[Lessons.position], it[Lessons.subject], it[Lessons.room], it[Lessons.teacher], it[Lessons.time], change)
                }
        }
        val visible = students.map { it.id }.toSet()
        val activities = activities(membership.organizationId).filter { it.studentId in visible }
        val occurrences = activities.flatMap { activity ->
            val schoolDays = lessons[activity.studentId].orEmpty().map { it.date }.toSet()
            // A weekday without lessons in a week that has lessons on other days: a holiday or a day off.
            val schoolFree = { date: LocalDate ->
                schoolDays.isNotEmpty() && date.dayOfWeek <= DayOfWeek.FRIDAY && date.toString() !in schoolDays
            }
            Recurrences.occurrences(LocalDate.parse(activity.startDate), activity.recurrence, monday, sunday, schoolFree)
                .map { Occurrence(activity.id, it.toString()) }
        }
        val connections = DiaryConnections.selectAll().where { DiaryConnections.organizationId eq membership.organizationId }.toList()
        val connected = connections.isNotEmpty()
        val linkers = if (connected) emptyList() else accounts.membersAllowed(membership.organizationId, Action.TIMETABLE_LINK_VULCAN)
        // B-014 pkt 3: the oldest good update — one late diary is enough for the plan to be possibly old.
        val syncedAt = connections.mapNotNull { it[DiaryConnections.lastSyncAt] }.minOrNull()
        TimetableWeek(monday.toString(), students, lessons, activities, occurrences, connected, linkers, syncedAt)
    }

    /**
     * Adds an activity for each chosen student. For oneself (a student linked to the caller's account) the role needs
     * "for oneself"; for others "for other people"; reminders for other members need "reminders for others".
     * All allowed: saved at once. Some only after approval: the whole request waits. Any not allowed: refused.
     */
    fun addActivities(session: UserSession, request: ExtraActivityRequest): ExtraSaveResult = transaction(database) {
        val membership = viewer(session)
        validate(request)
        val students = students(membership.organizationId).associateBy { it.id }
        if (request.studentIds.isEmpty() || request.studentIds.any { it !in students }) {
            throw ApiException(HttpStatusCode.BadRequest, "no_student", "Wybierz, dla kogo są zajęcia.")
        }
        val me = membership.user[Users.id]
        val needed = buildList {
            if (request.studentIds.any { students[it]?.memberId == me }) add(Action.TIMETABLE_EXTRA_SELF)
            if (request.studentIds.any { students[it]?.memberId != me }) add(Action.TIMETABLE_EXTRA_OTHERS)
            if (request.reminders.any { it.memberId != me }) add(Action.TIMETABLE_REMIND_OTHERS)
        }
        val modes = needed.associateWith { accounts.can(membership, it) }
        when {
            modes.values.any { it == Mode.DENIED } -> throw ApiException(
                HttpStatusCode.Forbidden, "forbidden",
                "Twoja rola nie może dodawać tych zajęć (" + modes.filterValues { it == Mode.DENIED }.keys.joinToString { it.label.lowercase() + " " + it.scope } + ").",
            )
            modes.values.any { it == Mode.APPROVAL } -> {
                val names = request.studentIds.mapNotNull { students[it]?.name }.joinToString()
                val summary = "${request.name} dla: $names, ${describe(request.recurrence, request.startDate)}, ${request.startTime}–${request.endTime}"
                ExtraSaveResult(queued = accounts.queueRequest(membership, modes.filterValues { it == Mode.APPROVAL }.keys.first(), json.encodeToString(QueuedActivities(request)), summary))
            }
            else -> ExtraSaveResult(activities = insertActivities(membership.organizationId, me, request))
        }
    }

    /** Changes one activity (its student stays); needs the same rights as adding it. */
    fun updateActivity(session: UserSession, activityId: String, request: ExtraActivityRequest): ExtraActivity = transaction(database) {
        val membership = viewer(session)
        validate(request)
        val row = activityRow(membership.organizationId, activityId)
        requireEdit(membership, row)
        ExtraActivities.update({ ExtraActivities.id eq activityId }) { it.fill(request) }
        saveReminders(activityId, request.reminders)
        activities(membership.organizationId).single { it.id == activityId }
    }

    fun deleteActivity(session: UserSession, activityId: String) {
        transaction(database) {
            val membership = viewer(session)
            requireEdit(membership, activityRow(membership.organizationId, activityId))
            ExtraActivities.deleteWhere { id eq activityId }
        }
    }

    /** Links a student from the diary with a member's account (null: unlinks). */
    fun linkStudent(session: UserSession, studentId: String, memberId: String?): List<Student> = transaction(database) {
        val membership = accounts.requireAction(session, Action.TIMETABLE_LINK_VULCAN)
        if (Students.selectAll().where { (Students.id eq studentId) and (Students.organizationId eq membership.organizationId) }.count() == 0L) {
            throw ApiException(HttpStatusCode.NotFound, "not_found", "Nie znaleziono.")
        }
        if (memberId != null && accounts.membersOf(membership.organizationId).none { it[Users.id] == memberId }) {
            throw ApiException(HttpStatusCode.BadRequest, "not_member", "Ta osoba nie należy do grupy.")
        }
        val before = Students.selectAll().where { Students.id eq studentId }.single()[Students.memberId]
        Students.update({ Students.id eq studentId }) {
            it[Students.memberId] = memberId
            // Another account: the school silence was set for the old one's phones, so it starts switched off.
            if (before != memberId) {
                it[silent] = false
                it[silencedBy] = null
            }
        }
        students(membership.organizationId)
    }

    /**
     * School silence on or off for a student; needs the same right as linking students with accounts, and the
     * student must have an account (the silence works on that account's phones).
     */
    fun setSilence(session: UserSession, studentId: String, enabled: Boolean): List<Student> = transaction(database) {
        val membership = accounts.requireAction(session, Action.TIMETABLE_LINK_VULCAN)
        val row = Students.selectAll().where { (Students.id eq studentId) and (Students.organizationId eq membership.organizationId) }
            .singleOrNull() ?: throw ApiException(HttpStatusCode.NotFound, "not_found", "Nie znaleziono.")
        if (enabled && row[Students.memberId] == null) {
            throw ApiException(HttpStatusCode.BadRequest, "no_account", "Najpierw przypisz uczniowi konto AMBiFy.")
        }
        Students.update({ Students.id eq studentId }) {
            it[silent] = enabled
            it[silencedBy] = if (enabled) membership.user[Users.name] else null
        }
        students(membership.organizationId)
    }

    /** The phones of the students' accounts that reported, with the last 7 days' offs (for the timetable settings). */
    fun silence(session: UserSession): List<StudentSilence> = transaction(database) {
        val membership = accounts.requireAction(session, Action.TIMETABLE_LINK_VULCAN)
        val weekAgo = clock() - 7L * 24 * 60 * 60 * 1000
        students(membership.organizationId).filter { it.memberId != null }.map { student ->
            // Only phones still signed in: a phone signed out (or forgotten after 90 days) drops off the list.
            val phones = SilencePhones.join(Sessions, org.jetbrains.exposed.v1.core.JoinType.INNER, SilencePhones.sessionId, Sessions.id)
                .selectAll().where { SilencePhones.userId eq student.memberId!! }
                .orderBy(Sessions.createdAt)
                .map { phone ->
                    val offs = SilenceOffs.selectAll()
                        .where { (SilenceOffs.sessionId eq phone[SilencePhones.sessionId]) and (SilenceOffs.offAt greaterEq weekAgo) }
                        .orderBy(SilenceOffs.offAt, org.jetbrains.exposed.v1.core.SortOrder.DESC)
                        .map { SilenceOff(it[SilenceOffs.offAt], it[SilenceOffs.onAt], it[SilenceOffs.untilAt]) }
                    SilencePhone(
                        phone[Sessions.deviceName], phone[SilencePhones.allowed], phone[SilencePhones.seenAt], offs,
                        phone[SilencePhones.quiet], phone[SilencePhones.appliedAt],
                        phone[SilencePhones.why], phone[SilencePhones.quietUntil],
                    )
                }
            StudentSilence(student.id, phones, overrideOf(student.memberId!!), schedulesOf(listOf(student.id)))
        }
    }

    /** A phone reports whether it may be silenced and when the student switched the silence off (kept 30 days). */
    fun reportSilence(session: UserSession, report: SilenceReport) {
        transaction(database) {
            val now = clock()
            val updated = SilencePhones.update({ SilencePhones.sessionId eq session.sessionId }) {
                it[allowed] = report.allowed
                it[quiet] = report.quiet
                it[appliedAt] = report.appliedAt
                it[seenAt] = now
                it[why] = report.why?.take(60)
                it[quietUntil] = report.until
            }
            if (updated == 0) SilencePhones.insert {
                it[sessionId] = session.sessionId
                it[userId] = session.userId
                it[allowed] = report.allowed
                it[quiet] = report.quiet
                it[appliedAt] = report.appliedAt
                it[seenAt] = now
                it[why] = report.why?.take(60)
                it[quietUntil] = report.until
            }
            for (off in report.offs.take(50)) {
                val changed = SilenceOffs.update({ (SilenceOffs.sessionId eq session.sessionId) and (SilenceOffs.offAt eq off.offAt) }) {
                    it[onAt] = off.onAt
                    it[untilAt] = off.until
                }
                if (changed == 0) SilenceOffs.insert {
                    it[sessionId] = session.sessionId
                    it[userId] = session.userId
                    it[offAt] = off.offAt
                    it[onAt] = off.onAt
                    it[untilAt] = off.until
                }
            }
            val monthAgo = now - 30L * 24 * 60 * 60 * 1000
            SilenceOffs.deleteWhere { offAt less monthAgo }
        }
    }

    /**
     * 0.7.11: a parent silences a student's phones (until a time, or until given back) or gives them their sound back.
     * The same right as switching the school silence; the student needs an account. The phones are woken by push.
     */
    fun command(session: UserSession, command: SilenceCommand): List<StudentSilence> {
        val memberId = transaction(database) {
            val membership = accounts.requireAction(session, Action.TIMETABLE_LINK_VULCAN)
            val row = Students.selectAll().where { (Students.id eq command.studentId) and (Students.organizationId eq membership.organizationId) }
                .singleOrNull() ?: throw ApiException(HttpStatusCode.NotFound, "not_found", "Nie znaleziono.")
            val memberId = row[Students.memberId]
                ?: throw ApiException(HttpStatusCode.BadRequest, "no_account", "Najpierw przypisz uczniowi konto AMBiFy.")
            val now = clock()
            val asked = command.until
            if (command.quiet && asked != null && asked <= now) {
                throw ApiException(HttpStatusCode.BadRequest, "bad_time", "Wybierz godzinę w przyszłości.")
            }
            val kind = if (command.quiet) OverrideKind.QUIET else OverrideKind.LOUD
            val until = if (command.quiet) command.until else null
            val by = membership.user[Users.name]
            val updated = SilenceOverrides.update({ SilenceOverrides.userId eq memberId }) {
                it[SilenceOverrides.kind] = kind.name; it[at] = now; it[untilAt] = until; it[byName] = by
            }
            if (updated == 0) SilenceOverrides.insert {
                it[userId] = memberId; it[SilenceOverrides.kind] = kind.name; it[at] = now; it[untilAt] = until; it[byName] = by
            }
            memberId
        }
        wake(memberId)
        return silence(session)
    }

    /** 0.7.11: what the parents set for the caller's own phones (asked after a push and at every start). */
    fun mine(session: UserSession): MySilence = transaction(database) {
        // Every community where a student is linked with this account (the phone does not care which).
        val students = Students.selectAll().where { Students.memberId eq session.userId }.map { it[Students.id] }
        MySilence(overrideOf(session.userId), schedulesOf(students))
    }

    /**
     * 0.7.12: adds ([id] null) or changes a silence schedule of a student; the same right as switching the school
     * silence, the student needs an account. The student's phones are woken by push and fetch the schedules.
     */
    fun saveSchedule(session: UserSession, id: String?, request: SilenceScheduleRequest): List<StudentSilence> {
        val memberId = transaction(database) {
            val membership = accounts.requireAction(session, Action.TIMETABLE_LINK_VULCAN)
            val student = Students.selectAll().where { (Students.id eq request.studentId) and (Students.organizationId eq membership.organizationId) }
                .singleOrNull() ?: throw ApiException(HttpStatusCode.NotFound, "not_found", "Nie znaleziono.")
            val memberId = student[Students.memberId]
                ?: throw ApiException(HttpStatusCode.BadRequest, "no_account", "Najpierw przypisz uczniowi konto AMBiFy.")
            val name = request.name.trim()
            when {
                name.isEmpty() -> throw ApiException(HttpStatusCode.BadRequest, "bad_name", "Wpisz nazwę.")
                name.length > SilenceSchedules.MAX_NAME -> throw ApiException(HttpStatusCode.BadRequest, "bad_name", "Nazwa jest za długa.")
                request.from !in 0 until 24 * 60 || request.to !in 0 until 24 * 60 ->
                    throw ApiException(HttpStatusCode.BadRequest, "bad_time", "Wybierz godzinę.")
                request.from == request.to -> throw ApiException(HttpStatusCode.BadRequest, "bad_time", "Godzina końca musi być inna niż początku.")
                request.date == null && request.days.none { it in 1..7 } ->
                    throw ApiException(HttpStatusCode.BadRequest, "bad_days", "Wybierz co najmniej jeden dzień.")
                request.date != null && runCatching { LocalDate.parse(request.date) }.isFailure ->
                    throw ApiException(HttpStatusCode.BadRequest, "bad_date", "Wybierz dzień.")
            }
            request.pausedUntil?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: request.pausedUntil?.let { throw ApiException(HttpStatusCode.BadRequest, "bad_date", "Zła data.") }
            val days = if (request.date != null) "" else request.days.filter { it in 1..7 }.distinct().sorted().joinToString(",")
            // One-time: nothing to pause.
            val paused = if (request.date != null) null else request.pausedUntil
            val by = membership.user[Users.name]
            if (id == null) {
                val count = SilenceScheduleRows.selectAll().where { SilenceScheduleRows.studentId eq request.studentId }.count()
                if (count >= SilenceSchedules.MAX_PER_STUDENT) {
                    throw ApiException(HttpStatusCode.BadRequest, "too_many", "Uczeń może mieć najwyżej ${SilenceSchedules.MAX_PER_STUDENT} harmonogramów.")
                }
                SilenceScheduleRows.insert {
                    it[SilenceScheduleRows.id] = UUID.randomUUID().toString()
                    it[studentId] = request.studentId
                    it[organizationId] = membership.organizationId
                    it[SilenceScheduleRows.name] = name
                    it[fromMin] = request.from
                    it[toMin] = request.to
                    it[SilenceScheduleRows.days] = days
                    it[enabled] = request.enabled
                    it[pausedUntil] = paused
                    it[byName] = by
                    it[createdAt] = clock()
                    it[onDate] = request.date
                }
            } else {
                val updated = SilenceScheduleRows.update({
                    (SilenceScheduleRows.id eq id) and (SilenceScheduleRows.studentId eq request.studentId) and
                        (SilenceScheduleRows.organizationId eq membership.organizationId)
                }) {
                    it[SilenceScheduleRows.name] = name
                    it[fromMin] = request.from
                    it[toMin] = request.to
                    it[SilenceScheduleRows.days] = days
                    it[enabled] = request.enabled
                    it[pausedUntil] = paused
                    it[byName] = by
                    it[onDate] = request.date
                }
                if (updated == 0) throw ApiException(HttpStatusCode.NotFound, "not_found", "Nie znaleziono.")
            }
            memberId
        }
        wake(memberId)
        return silence(session)
    }

    /** 0.7.12: removes a silence schedule (the same right); the phones follow at once. */
    fun deleteSchedule(session: UserSession, id: String): List<StudentSilence> {
        val memberId = transaction(database) {
            val membership = accounts.requireAction(session, Action.TIMETABLE_LINK_VULCAN)
            val row = SilenceScheduleRows.selectAll()
                .where { (SilenceScheduleRows.id eq id) and (SilenceScheduleRows.organizationId eq membership.organizationId) }
                .singleOrNull() ?: throw ApiException(HttpStatusCode.NotFound, "not_found", "Nie znaleziono.")
            SilenceScheduleRows.deleteWhere { SilenceScheduleRows.id eq id }
            Students.selectAll().where { Students.id eq row[SilenceScheduleRows.studentId] }.singleOrNull()?.get(Students.memberId)
        }
        memberId?.let(wake)
        return silence(session)
    }

    private fun schedulesOf(studentIds: List<String>): List<SilenceSchedule> =
        if (studentIds.isEmpty()) emptyList()
        else SilenceScheduleRows.selectAll().where { SilenceScheduleRows.studentId inList studentIds }
            .orderBy(SilenceScheduleRows.createdAt).map {
                SilenceSchedule(
                    it[SilenceScheduleRows.id], it[SilenceScheduleRows.studentId], it[SilenceScheduleRows.name],
                    it[SilenceScheduleRows.fromMin], it[SilenceScheduleRows.toMin],
                    it[SilenceScheduleRows.days].split(",").mapNotNull(String::toIntOrNull),
                    it[SilenceScheduleRows.enabled], it[SilenceScheduleRows.pausedUntil], it[SilenceScheduleRows.byName],
                    it[SilenceScheduleRows.onDate],
                )
            }

    private fun overrideOf(userId: String): SilenceOverride? =
        SilenceOverrides.selectAll().where { SilenceOverrides.userId eq userId }.singleOrNull()?.let {
            SilenceOverride(OverrideKind.valueOf(it[SilenceOverrides.kind]), it[SilenceOverrides.at], it[SilenceOverrides.untilAt], it[SilenceOverrides.byName])
        }

    /** AMBiFy TEST: the timetable granted to the test Owner's community; the lessons come from connecting eduVulcan. */
    fun seedDemo(owner: UserSession) {
        // The demo Owner is the Platform Admin; the timetable is premium, so the demo community gets it granted.
        accounts.setGrant(owner, accounts.me(owner).communityId!!, ModuleId.TIMETABLE.name, true)
    }

    // --- helpers; all run inside a transaction ---

    /** Has access to the timetable: the module and at least "view own" (else nothing to show). */
    private fun viewer(session: UserSession): Membership {
        accounts.requireModule(session, ModuleId.TIMETABLE)
        val membership = accounts.membership(session)
        val canView = accounts.can(membership, Action.TIMETABLE_VIEW_ALL) == Mode.ALLOWED ||
            accounts.can(membership, Action.TIMETABLE_VIEW_SELF) == Mode.ALLOWED
        if (!canView) throw ApiException(HttpStatusCode.Forbidden, "forbidden", "Twoja rola nie może przeglądać planu.")
        return membership
    }

    /** Whether the caller sees every student's plan (else only students linked to their own account). */
    private fun seesAll(membership: Membership): Boolean =
        accounts.can(membership, Action.TIMETABLE_VIEW_ALL) == Mode.ALLOWED

    private fun upsertStudent(organizationId: String, name: String, clazz: String): String {
        val existing = Students.selectAll().where { (Students.organizationId eq organizationId) and (Students.name eq name) }.singleOrNull()
        if (existing != null) {
            if (clazz.isNotBlank()) Students.update({ Students.id eq existing[Students.id] }) { it[Students.clazz] = clazz }
            return existing[Students.id]
        }
        val studentId = Secrets.id()
        Students.insert {
            it[id] = studentId
            it[Students.organizationId] = organizationId
            it[Students.name] = name
            it[Students.clazz] = clazz
            it[createdAt] = clock()
        }
        return studentId
    }

    /** Students of a community; a linked student wears the member's icon, the others a circle in a color from the name. */
    private fun students(organizationId: String): List<Student> {
        val members = accounts.membersOf(organizationId).associateBy { it[Users.id] }
        return Students.selectAll().where { Students.organizationId eq organizationId }.orderBy(Students.createdAt).map { row ->
            val member = row[Students.memberId]?.let(members::get)
            val avatar = member?.let { with(accounts) { it.memberAvatar(it[Users.name]) } }
                ?: Avatar(Avatars.initials(row[Students.name]), Avatars.PALETTE[Math.floorMod(row[Students.name].hashCode(), Avatars.PALETTE.size)], AvatarShape.CIRCLE)
            Student(
                row[Students.id], row[Students.name], row[Students.clazz], member?.get(Users.id), avatar,
                silent = row[Students.silent] && member != null, silencedBy = row[Students.silencedBy],
            )
        }
    }

    /**
     * 0.8.0, for the Calendar: extra activities put in the circle's calendar ("Dodaj do kalendarza: Kalendarz kręgu")
     * and the students (for the school breaks), while the Timetable is on. Must run in a transaction.
     */
    internal fun calendarFeed(organizationId: String): Pair<List<ExtraActivity>, List<CalendarStudent>> {
        if (ModuleId.TIMETABLE !in accounts.enabledModules(organizationId)) return emptyList<ExtraActivity>() to emptyList()
        val schools = DiaryPupils.selectAll().associate { it[DiaryPupils.studentId] to it[DiaryPupils.school] }
        val students = Students.selectAll().where { Students.organizationId eq organizationId }.orderBy(Students.name).map {
            CalendarStudent(it[Students.id], it[Students.name], it[Students.memberId], schools[it[Students.id]].orEmpty())
        }
        return activities(organizationId).filter { it.addToCalendar && COMMUNITY_CALENDAR in it.calendars } to students
    }

    private fun activities(organizationId: String): List<ExtraActivity> {
        val names = accounts.membersOf(organizationId).associate { it[Users.id] to it[Users.name] }
        return ExtraActivities.selectAll().where { ExtraActivities.organizationId eq organizationId }.orderBy(ExtraActivities.createdAt).map { row ->
            val activityId = row[ExtraActivities.id]
            ExtraActivity(
                id = activityId,
                studentId = row[ExtraActivities.studentId],
                name = row[ExtraActivities.name],
                place = row[ExtraActivities.place],
                startDate = row[ExtraActivities.startDate],
                startTime = row[ExtraActivities.startTime],
                endTime = row[ExtraActivities.endTime],
                recurrence = json.decodeFromString(row[ExtraActivities.recurrence]),
                reminders = ActivityReminders.selectAll().where { ActivityReminders.activityId eq activityId }.map {
                    Reminder(it[ActivityReminders.memberId], ReminderKind.valueOf(it[ActivityReminders.kind]), it[ActivityReminders.minutesBefore])
                },
                addToCalendar = row[ExtraActivities.addToCalendar],
                calendars = json.decodeFromString(row[ExtraActivities.calendars]),
                createdByName = names[row[ExtraActivities.createdBy]].orEmpty(),
            )
        }
    }

    private fun insertActivities(organizationId: String, createdBy: String, request: ExtraActivityRequest): List<ExtraActivity> {
        val ids = request.studentIds.map { studentId ->
            val activityId = Secrets.id()
            ExtraActivities.insert {
                it[id] = activityId
                it[ExtraActivities.organizationId] = organizationId
                it[ExtraActivities.studentId] = studentId
                it[ExtraActivities.createdBy] = createdBy
                it[createdAt] = clock()
                it.fill(request)
            }
            saveReminders(activityId, request.reminders)
            activityId
        }
        return activities(organizationId).filter { it.id in ids }
    }

    private fun org.jetbrains.exposed.v1.core.statements.UpdateBuilder<*>.fill(request: ExtraActivityRequest) {
        this[ExtraActivities.name] = request.name.trim()
        this[ExtraActivities.place] = request.place?.trim()?.ifEmpty { null }
        this[ExtraActivities.startDate] = request.startDate
        this[ExtraActivities.startTime] = request.startTime
        this[ExtraActivities.endTime] = request.endTime
        this[ExtraActivities.recurrence] = json.encodeToString(request.recurrence)
        this[ExtraActivities.addToCalendar] = request.addToCalendar
        this[ExtraActivities.calendars] = json.encodeToString(request.calendars)
    }

    private fun saveReminders(activityId: String, reminders: List<Reminder>) {
        ActivityReminders.deleteWhere { ActivityReminders.activityId eq activityId }
        reminders.distinct().forEach { reminder ->
            ActivityReminders.insert {
                it[ActivityReminders.activityId] = activityId
                it[memberId] = reminder.memberId
                it[kind] = reminder.kind.name
                it[minutesBefore] = reminder.minutesBefore
            }
        }
    }

    private fun activityRow(organizationId: String, activityId: String): ResultRow =
        ExtraActivities.selectAll().where { (ExtraActivities.id eq activityId) and (ExtraActivities.organizationId eq organizationId) }
            .singleOrNull() ?: throw ApiException(HttpStatusCode.NotFound, "not_found", "Nie znaleziono.")

    /** One's own activity (for a student linked to oneself) needs "for oneself"; anyone else's "for other people". */
    private fun requireEdit(membership: Membership, row: ResultRow) {
        val me = membership.user[Users.id]
        val own = Students.selectAll().where { Students.id eq row[ExtraActivities.studentId] }.single()[Students.memberId] == me
        val action = if (own) Action.TIMETABLE_EXTRA_SELF else Action.TIMETABLE_EXTRA_OTHERS
        if (accounts.can(membership, action) != Mode.ALLOWED) {
            throw ApiException(HttpStatusCode.Forbidden, "forbidden", "Nie możesz zmieniać tych zajęć.")
        }
    }

    private fun validate(request: ExtraActivityRequest) {
        Validate.name(request.name, "Nazwa zajęć")
        val start = runCatching { LocalTime.parse(request.startTime) }.getOrNull()
        val end = runCatching { LocalTime.parse(request.endTime) }.getOrNull()
        if (start == null || end == null || !end.isAfter(start)) {
            throw ApiException(HttpStatusCode.BadRequest, "bad_time", "Podaj godziny od–do, np. 16:00–17:00.")
        }
        if (runCatching { LocalDate.parse(request.startDate) }.isFailure || request.recurrence.endDate?.let { runCatching { LocalDate.parse(it) }.isFailure } == true) {
            throw ApiException(HttpStatusCode.BadRequest, "bad_date", "Nieprawidłowa data.")
        }
        if (request.recurrence.interval !in 1..52 || request.reminders.any { it.minutesBefore !in 0..Reminder.MAX_MINUTES }) {
            throw ApiException(HttpStatusCode.BadRequest, "bad_rule", "Nieprawidłowe powtarzanie albo przypomnienie.")
        }
    }

    private fun describe(rule: Recurrence, startDate: String): String = when (rule.frequency) {
        Frequency.NONE -> "jednorazowo $startDate"
        Frequency.DAILY -> if (rule.interval == 1) "codziennie" else "co ${rule.interval} dni"
        Frequency.WEEKLY -> (if (rule.interval == 1) "co tydzień" else "co ${rule.interval} tygodnie") +
            rule.weekdays.joinToString(prefix = " (", postfix = ")") { listOf("Pn", "Wt", "Śr", "Czw", "Pt", "So", "Nd")[it - 1] }
        Frequency.MONTHLY -> if (rule.interval == 1) "co miesiąc" else "co ${rule.interval} miesiące"
        Frequency.YEARLY -> "co roku"
    }
}

/** The circle's own calendar in [ExtraActivity.calendars] (the app writes the same word). */
internal const val COMMUNITY_CALENDAR = "community"
