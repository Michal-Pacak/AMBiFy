package pl.ambif.ambify.server

import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import pl.ambif.ambify.server.accounts.AccessTokens
import pl.ambif.ambify.server.accounts.AccountService
import pl.ambif.ambify.server.accounts.ApiException
import pl.ambif.ambify.server.accounts.UserSession
import pl.ambif.ambify.server.timetable.TimetableService
import pl.ambif.ambify.server.timetable.diary.DiaryException
import pl.ambif.ambify.server.timetable.diary.DiaryLesson
import pl.ambif.ambify.server.timetable.diary.DiaryLink
import pl.ambif.ambify.server.timetable.diary.DiaryPupilData
import pl.ambif.ambify.server.timetable.diary.SchoolDiary
import pl.ambif.ambify.server.timetable.diary.Vault
import pl.ambif.ambify.shared.ChangeKind
import pl.ambif.ambify.shared.DiaryKind
import pl.ambif.ambify.shared.LessonChange
import pl.ambif.ambify.shared.Action
import pl.ambif.ambify.shared.ExtraActivityRequest
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.LoginRequest
import pl.ambif.ambify.shared.Mode
import pl.ambif.ambify.shared.MonthMode
import pl.ambif.ambify.shared.Permissions
import pl.ambif.ambify.shared.Recurrence
import pl.ambif.ambify.shared.Recurrences
import pl.ambif.ambify.shared.RegisterRequest
import pl.ambif.ambify.shared.Reminder
import pl.ambif.ambify.shared.ReminderKind
import pl.ambif.ambify.shared.RoleCreate
import pl.ambif.ambify.shared.SchoolSilence
import pl.ambif.ambify.shared.SetupRequest
import pl.ambif.ambify.shared.SilenceOff
import pl.ambif.ambify.shared.SilenceReport
import pl.ambif.ambify.shared.SilenceCommand
import pl.ambif.ambify.shared.SilenceSchedule
import pl.ambif.ambify.shared.SilenceScheduleRequest
import pl.ambif.ambify.shared.SilenceSchedules
import pl.ambif.ambify.shared.OverrideKind
import pl.ambif.ambify.shared.Lesson
import pl.ambif.ambify.shared.Tokens

class TimetableTest {
    private val tokens = testTokens()
    private val monday = LocalDate.of(2026, 11, 2)

    private fun AccountService.session(issued: Tokens): UserSession {
        val token = tokens.verifier.verify(issued.accessToken)
        return UserSession(token.subject, token.getClaim(AccessTokens.SESSION_CLAIM).asString())
    }

    /**
     * A diary in memory: a grant is the list of pupil keys a parent account sees. [lessons] per pupil key;
     * [failing] makes every call fail (the diary does not answer).
     */
    private class FakeDiary : SchoolDiary {
        val pupils = mutableMapOf<String, DiaryPupilData>()
        val lessons = mutableMapOf<String, List<DiaryLesson>>()
        val disconnected = mutableListOf<String>()
        var failing = false

        fun pupil(key: String, firstName: String, surname: String, clazz: String) {
            pupils[key] = DiaryPupilData(key, firstName, surname, clazz, "SP 1")
        }

        override fun connect(grant: List<String>): DiaryLink {
            if (failing) throw DiaryException("Brak połączenia z eduVulcan.")
            val credential = grant.joinToString(",")
            return DiaryLink(credential, pupils(credential))
        }

        override fun pupils(credential: String): List<DiaryPupilData> {
            if (failing) throw DiaryException("Brak połączenia z eduVulcan.")
            return credential.split(",").mapNotNull { pupils[it] }
        }

        override fun lessons(credential: String, pupilKey: String, from: LocalDate, to: LocalDate) =
            lessons[pupilKey].orEmpty().filter { !it.date.isBefore(from) && !it.date.isAfter(to) }

        override fun disconnect(credential: String) {
            disconnected += credential
        }
    }

    private class World(
        val accounts: AccountService,
        val timetable: TimetableService,
        val diary: FakeDiary,
        val owner: UserSession,
        val user: UserSession,
    )

    /** Owner Michał (Platform Admin, timetable granted) and User Bartosz; eduVulcan has Bartosz's and Filip's lessons. */
    private fun world(connect: Boolean = true): World {
        val database = Db.open(Files.createTempDirectory("ambify-timetable").resolve("t.db").toString())
        val accounts = AccountService(database, tokens)
        val diary = FakeDiary()
        val timetable = TimetableService(database, accounts, Vault.random(), mapOf(DiaryKind.VULCAN to diary), today = { monday })
        val owner = accounts.session(accounts.setup(SetupRequest("Pacakowie", "Michał Pacak", "michal@pacak.waw.pl", "sekretne1", "S24")))
        accounts.setGrant(owner, accounts.me(owner).communityId!!, "TIMETABLE", true)
        accounts.register(RegisterRequest(accounts.createInvitation(owner).code, "Bartosz Pacak", "bartosz@pacak.waw.pl", "haslo1234", "X"))
        val user = accounts.session(accounts.login(LoginRequest("bartosz@pacak.waw.pl", "haslo1234", "X")))
        diary.pupil("u1|7", "Bartosz", "Pacak", "6b")
        diary.pupil("u1|8", "Filip", "Pacak", "2a")
        val lessons = (0..4).map { day -> DiaryLesson(monday.plusDays(day.toLong()), 1, "Matematyka", "21", "[nauczyciel]", "08:00-08:45") }
        // Wednesday 4.11 is a day off for Bartosz: no lessons that day.
        diary.lessons["u1|7"] = lessons.filter { it.date != monday.plusDays(2) }
        diary.lessons["u1|8"] = lessons
        if (connect) timetable.connectDiary(owner, DiaryKind.VULCAN, listOf("u1|7", "u1|8"))
        return World(accounts, timetable, diary, owner, user)
    }

    private fun request(vararg studentIds: String, reminders: List<Reminder> = emptyList()) = ExtraActivityRequest(
        studentIds.toList(), "Basen", null, monday.toString(), "16:00", "17:00",
        Recurrence(Frequency.WEEKLY, weekdays = listOf(1, 3), skipSchoolFree = true), reminders,
    )

    @Test
    fun recurrenceRules() {
        val start = LocalDate.of(2026, 11, 4) // a Wednesday
        val weekly2 = Recurrences.occurrences(start, Recurrence(Frequency.WEEKLY, 2, listOf(3, 5)), start, start.plusDays(20))
        assertEquals(listOf("2026-11-04", "2026-11-06", "2026-11-18", "2026-11-20"), weekly2.map { it.toString() })

        val nthWednesday = Recurrences.occurrences(start, Recurrence(Frequency.MONTHLY, monthMode = MonthMode.NTH_WEEKDAY), start, LocalDate.of(2027, 1, 31))
        assertEquals(listOf("2026-11-04", "2026-12-02", "2027-01-06"), nthWednesday.map { it.toString() })

        val threeTimes = Recurrences.occurrences(start, Recurrence(Frequency.DAILY, count = 3), start, start.plusDays(30))
        assertEquals(3, threeTimes.size)
        val untilFriday = Recurrences.occurrences(start, Recurrence(Frequency.DAILY, endDate = "2026-11-06"), start, start.plusDays(30))
        assertEquals(3, untilFriday.size)
    }

    @Test
    fun diaryLessonsShowAndDaysOffAreSkipped() {
        val w = world()
        val bartosz = w.timetable.week(w.owner, monday).students.first { it.name == "Bartosz" }
        w.timetable.addActivities(w.owner, request(bartosz.id))

        val week = w.timetable.week(w.owner, monday.plusDays(3))
        assertEquals(listOf("Bartosz", "Filip"), week.students.map { it.name })
        assertEquals(4, week.lessons.getValue(bartosz.id).size)
        // Monday and Wednesday every week, but Wednesday is a day off in Vulcan.
        assertEquals(listOf(monday.toString()), week.occurrences.map { it.date })
    }

    @Test
    fun userAddsForThemselvesButOthersOnlyAsTheTableSays() {
        val w = world()
        val students = w.timetable.week(w.owner, monday).students
        val bartosz = students.first { it.name == "Bartosz" }
        val filip = students.first { it.name == "Filip" }
        val bartoszId = w.accounts.me(w.user).id
        w.timetable.linkStudent(w.owner, bartosz.id, bartoszId)

        val own = w.timetable.addActivities(w.user, request(bartosz.id))
        assertEquals(1, own.activities.size)
        // For someone else: not allowed for the lowest role by default.
        assertEquals("forbidden", assertFailsWith<ApiException> { w.timetable.addActivities(w.user, request(filip.id)) }.code)

        // A reminder for another member: only after approval; the Owner approves and it is saved.
        val ownerId = w.accounts.me(w.owner).id
        val queued = w.timetable.addActivities(w.user, request(bartosz.id, reminders = listOf(Reminder(ownerId, ReminderKind.ALARM, 45))))
        assertNotNull(queued.queued)
        val pending = w.accounts.requests(w.owner).single()
        assertEquals(Action.TIMETABLE_REMIND_OTHERS, pending.action)
        assertTrue(w.accounts.requests(w.user).isEmpty())
        w.accounts.decide(w.owner, pending.id, approve = true)
        assertEquals(2, w.timetable.week(w.owner, monday).activities.size)
    }

    @Test
    fun ownerChangesTheTableAndRoles() {
        val w = world()
        val table = w.accounts.permissionTable(w.owner)
        val user = table.roles.single { it.name == "User" }
        val filip = w.timetable.week(w.owner, monday).students.first { it.name == "Filip" }

        w.accounts.setPermission(w.owner, user.id, Action.TIMETABLE_EXTRA_OTHERS, Mode.ALLOWED)
        assertEquals(1, w.timetable.addActivities(w.user, request(filip.id)).activities.size)
        assertEquals("forbidden", assertFailsWith<ApiException> { w.accounts.setPermission(w.user, user.id, Action.INVITE, Mode.ALLOWED) }.code)
        assertEquals("no_approval", assertFailsWith<ApiException> { w.accounts.setPermission(w.owner, user.id, Action.INVITE, Mode.APPROVAL) }.code)

        // A role between Admin and User starts "in between".
        val roles = w.accounts.createRole(w.owner, RoleCreate("Trener", table.roles.single { it.name == "Admin" }.id))
        assertEquals(listOf("Owner", "Admin", "Trener", "User"), roles.map { it.name })
        val trener = roles.single { it.name == "Trener" }
        assertEquals(Mode.APPROVAL, Permissions.effective(Action.CALENDAR_EDIT_OTHERS, trener, roles, emptyMap()))
        assertEquals(Mode.ALLOWED, Permissions.effective(Action.CALENDAR_ADD_OTHERS, trener, roles, emptyMap()))
        assertEquals(listOf("Owner", "Trener", "Admin", "User"), w.accounts.moveRole(w.owner, trener.id, up = true).map { it.name })
        assertEquals("role_in_use", assertFailsWith<ApiException> { w.accounts.deleteRole(w.owner, user.id) }.code)
        assertEquals(listOf("Owner", "Admin", "User"), w.accounts.deleteRole(w.owner, trener.id).map { it.name })
    }

    @Test
    fun connectingTheDiary() {
        val w = world(connect = false)
        val empty = w.timetable.week(w.user, monday)
        assertEquals(false, empty.diaryConnected)
        assertEquals(listOf("Michał Pacak"), empty.diaryLinkers)
        // The lowest role may not connect it by default.
        assertEquals("forbidden", assertFailsWith<ApiException> { w.timetable.connectDiary(w.user, DiaryKind.VULCAN, listOf("u1|7")) }.code)

        val connection = w.timetable.connectDiary(w.owner, DiaryKind.VULCAN, listOf("u1|7", "u1|8"))
        assertEquals(listOf("Bartosz", "Filip"), connection.pupils.map { it.name })
        assertEquals("Michał Pacak", connection.addedByName)
        assertNotNull(connection.lastSyncAt)
        val userWeek = w.timetable.week(w.user, monday)
        assertTrue(userWeek.diaryConnected)
        // The lowest role sees only its own plan; Bartosz is not linked yet, so no students show for the User.
        assertTrue(userWeek.students.isEmpty())
        val week = w.timetable.week(w.owner, monday)
        assertEquals(5, week.lessons.getValue(connection.pupils.last().studentId).size)
        // B-014 pkt 3: the week says when the diary was last updated.
        assertEquals(connection.lastSyncAt, week.diarySyncedAt)
        assertEquals(null, empty.diarySyncedAt)
    }

    @Test
    fun aDiaryUpdateIsLateAfterHalfAnHourPastFourOrSix() {
        val at = { d: Int, h: Int, m: Int -> java.time.LocalDateTime.of(2026, 12, d, h, m) }
        // 7:00: the 4:00 update is due; a plan from yesterday 18:01 is late, one from 4:02 is not.
        assertEquals(at(3, 4, 0), pl.ambif.ambify.shared.DiaryUpdates.lastDue(at(3, 7, 0)))
        assertTrue(pl.ambif.ambify.shared.DiaryUpdates.late(at(2, 18, 1), at(3, 7, 0)))
        assertEquals(false, pl.ambif.ambify.shared.DiaryUpdates.late(at(3, 4, 2), at(3, 7, 0)))
        // 4:20: still within the half hour, yesterday's 18:00 is the last due.
        assertEquals(at(2, 18, 0), pl.ambif.ambify.shared.DiaryUpdates.lastDue(at(3, 4, 20)))
        assertEquals(false, pl.ambif.ambify.shared.DiaryUpdates.late(at(2, 18, 1), at(3, 4, 20)))
        // 1:00 at night: yesterday 18:00. Nothing synced yet: never "late" (the empty plan explains).
        assertEquals(at(2, 18, 0), pl.ambif.ambify.shared.DiaryUpdates.lastDue(at(3, 1, 0)))
        assertEquals(false, pl.ambif.ambify.shared.DiaryUpdates.late(null, at(3, 7, 0)))
    }

    @Test
    fun aParentSilencesTheStudentsPhonesAndSeesWhenTheyWereSwitchedOff() {
        val w = world()
        val students = w.timetable.week(w.owner, monday).students
        val bartosz = students.first { it.name == "Bartosz" }
        val filip = students.first { it.name == "Filip" }
        w.timetable.linkStudent(w.owner, bartosz.id, w.accounts.me(w.user).id)

        // Only a student with an account, and only a role that links students with accounts.
        assertEquals("no_account", assertFailsWith<ApiException> { w.timetable.setSilence(w.owner, filip.id, true) }.code)
        assertEquals("forbidden", assertFailsWith<ApiException> { w.timetable.setSilence(w.user, bartosz.id, true) }.code)
        w.timetable.setSilence(w.owner, bartosz.id, true)

        // The student's own phone learns it from its plan, with who switched it on.
        val mine = w.timetable.week(w.user, monday).students.single()
        assertTrue(mine.silent)
        assertEquals("Michał Pacak", mine.silencedBy)

        // No phone has reported yet; then the phone reports, first without Android's consent, then with it and an off.
        assertEquals(emptyList(), w.timetable.silence(w.owner).single { it.studentId == bartosz.id }.phones)
        w.timetable.reportSilence(w.user, SilenceReport(allowed = false))
        assertEquals(false, w.timetable.silence(w.owner).single { it.studentId == bartosz.id }.phones.single().allowed)
        val off = System.currentTimeMillis() - 60_000
        w.timetable.reportSilence(w.user, SilenceReport(allowed = true, offs = listOf(SilenceOff(off, until = off + 3_600_000))))
        w.timetable.reportSilence(w.user, SilenceReport(allowed = true, quiet = true, offs = listOf(SilenceOff(off, onAt = off + 600_000))))
        val phone = w.timetable.silence(w.owner).single { it.studentId == bartosz.id }.phones.single()
        assertEquals("X", phone.name)
        assertTrue(phone.allowed)
        assertTrue(phone.quiet)
        assertEquals(listOf(SilenceOff(off, onAt = off + 600_000)), phone.offs)
        assertEquals("forbidden", assertFailsWith<ApiException> { w.timetable.silence(w.user) }.code)

        // Unlinking the account switches the silence off for that student.
        w.timetable.linkStudent(w.owner, bartosz.id, null)
        assertTrue(w.timetable.week(w.owner, monday).students.none { it.silent })
        w.timetable.setSilence(w.owner, bartosz.id, false)
    }

    @Test
    fun aParentSilencesOrGivesTheSoundBackRemotelyAndThePhoneIsWoken() {
        val database = Db.open(Files.createTempDirectory("ambify-push").resolve("t.db").toString())
        val accounts = AccountService(database, tokens)
        val diary = FakeDiary()
        val woken = mutableListOf<String>()
        val timetable = TimetableService(database, accounts, Vault.random(), mapOf(DiaryKind.VULCAN to diary), today = { monday }, wake = { woken += it })
        val owner = accounts.session(accounts.setup(SetupRequest("Pacakowie", "Michał Pacak", "michal@pacak.waw.pl", "sekretne1", "S24")))
        accounts.setGrant(owner, accounts.me(owner).communityId!!, "TIMETABLE", true)
        accounts.register(RegisterRequest(accounts.createInvitation(owner).code, "Bartosz Pacak", "bartosz@pacak.waw.pl", "haslo1234", "X"))
        val user = accounts.session(accounts.login(LoginRequest("bartosz@pacak.waw.pl", "haslo1234", "X")))
        diary.pupil("u1|7", "Bartosz", "Pacak", "6b")
        timetable.connectDiary(owner, DiaryKind.VULCAN, listOf("u1|7"))
        val bartosz = timetable.week(owner, monday).students.single()
        val userId = accounts.me(user).id

        // No account yet: nothing to silence.
        assertEquals("no_account", assertFailsWith<ApiException> { timetable.command(owner, SilenceCommand(bartosz.id, quiet = true)) }.code)
        timetable.linkStudent(owner, bartosz.id, userId)
        assertEquals("forbidden", assertFailsWith<ApiException> { timetable.command(user, SilenceCommand(bartosz.id, quiet = true)) }.code)
        val past = System.currentTimeMillis() - 1000
        assertEquals("bad_time", assertFailsWith<ApiException> { timetable.command(owner, SilenceCommand(bartosz.id, quiet = true, until = past)) }.code)

        // Silence until 21:00: stored for the student's account, the phone woken, the phone sees who and until when.
        val until = System.currentTimeMillis() + 3_600_000
        val after = timetable.command(owner, SilenceCommand(bartosz.id, quiet = true, until = until)).single()
        assertEquals(OverrideKind.QUIET, after.override?.kind)
        assertEquals(listOf(userId), woken)
        val mine = timetable.mine(user).override!!
        assertEquals(until, mine.until)
        assertEquals("Michał Pacak", mine.by)

        // The phone applies it and says so; then the sound back: the latest command replaces the earlier one.
        timetable.reportSilence(user, SilenceReport(allowed = true, quiet = true, appliedAt = mine.at))
        assertEquals(mine.at, timetable.silence(owner).single().phones.single().appliedAt)
        timetable.command(owner, SilenceCommand(bartosz.id, quiet = false, until = until))
        val loud = timetable.mine(user).override!!
        assertEquals(OverrideKind.LOUD, loud.kind)
        assertEquals(null, loud.until)
        assertEquals(2, woken.size)
    }

    @Test
    fun parentsSetSilenceSchedulesAndTheStudentsPhoneGetsThem() {
        val database = Db.open(Files.createTempDirectory("ambify-sched").resolve("t.db").toString())
        val accounts = AccountService(database, tokens)
        val diary = FakeDiary()
        val woken = mutableListOf<String>()
        val timetable = TimetableService(database, accounts, Vault.random(), mapOf(DiaryKind.VULCAN to diary), today = { monday }, wake = { woken += it })
        val owner = accounts.session(accounts.setup(SetupRequest("Pacakowie", "Michał Pacak", "michal@pacak.waw.pl", "sekretne1", "S24")))
        accounts.setGrant(owner, accounts.me(owner).communityId!!, "TIMETABLE", true)
        accounts.register(RegisterRequest(accounts.createInvitation(owner).code, "Bartosz Pacak", "bartosz@pacak.waw.pl", "haslo1234", "X"))
        val user = accounts.session(accounts.login(LoginRequest("bartosz@pacak.waw.pl", "haslo1234", "X")))
        diary.pupil("u1|7", "Bartosz", "Pacak", "6b")
        timetable.connectDiary(owner, DiaryKind.VULCAN, listOf("u1|7"))
        val bartosz = timetable.week(owner, monday).students.single()
        val night = SilenceScheduleRequest(bartosz.id, " Noc ", 21 * 60, 6 * 60, (1..7).toList())

        assertEquals("no_account", assertFailsWith<ApiException> { timetable.saveSchedule(owner, null, night) }.code)
        timetable.linkStudent(owner, bartosz.id, accounts.me(user).id)
        assertEquals("forbidden", assertFailsWith<ApiException> { timetable.saveSchedule(user, null, night) }.code)
        assertEquals("bad_name", assertFailsWith<ApiException> { timetable.saveSchedule(owner, null, night.copy(name = " ")) }.code)
        assertEquals("bad_time", assertFailsWith<ApiException> { timetable.saveSchedule(owner, null, night.copy(to = 21 * 60)) }.code)
        assertEquals("bad_days", assertFailsWith<ApiException> { timetable.saveSchedule(owner, null, night.copy(days = emptyList())) }.code)
        assertEquals("bad_date", assertFailsWith<ApiException> { timetable.saveSchedule(owner, null, night.copy(days = emptyList(), date = "28.01")) }.code)

        val saved = timetable.saveSchedule(owner, null, night).single().schedules.single()
        assertEquals("Noc", saved.name)
        assertEquals("Michał Pacak", saved.by)
        assertEquals(listOf(accounts.me(user).id), woken)
        assertEquals(listOf(saved), timetable.mine(user).schedules)

        // Paused until Friday: kept, the phone sees the pause; then removed.
        timetable.saveSchedule(owner, saved.id, night.copy(pausedUntil = "2026-11-06"))
        assertEquals("2026-11-06", timetable.mine(user).schedules.single().pausedUntil)
        assertEquals("bad_date", assertFailsWith<ApiException> { timetable.saveSchedule(owner, saved.id, night.copy(pausedUntil = "jutro")) }.code)
        assertTrue(timetable.deleteSchedule(owner, saved.id).single().schedules.isEmpty())
        assertEquals(3, woken.size)

        // B-033: a one-time schedule keeps its date, has no days and cannot be paused.
        val once = timetable.saveSchedule(owner, null, night.copy(name = "Egzamin", days = emptyList(), date = "2027-01-28", pausedUntil = "2027-01-01"))
            .single().schedules.single()
        assertEquals("2027-01-28", once.date)
        assertEquals(emptyList(), once.days)
        assertEquals(null, once.pausedUntil)
        assertEquals(listOf(once), timetable.mine(user).schedules)
        timetable.deleteSchedule(owner, once.id)

        // The phone says why it is quiet.
        timetable.reportSilence(user, SilenceReport(allowed = true, quiet = true, why = "Noc", until = 42L))
        val phone = timetable.silence(owner).single().phones.single()
        assertEquals("Noc", phone.why)
        assertEquals(42L, phone.until)
    }

    @Test
    fun aSchedulesPeriodsCrossMidnightAndSkipThePausedDays() {
        val night = SilenceSchedule("n", "s", "Noc", 21 * 60, 6 * 60, listOf(5))
        val friday = LocalDate.of(2026, 11, 6)
        val periods = SilenceSchedules.periods(listOf(night), monday, monday.plusDays(13))
        assertEquals(listOf(friday.atTime(21, 0), friday.plusDays(7).atTime(21, 0)), periods.map { it.start })
        assertEquals(friday.plusDays(1).atTime(6, 0), periods.first().end)
        assertEquals(listOf(friday.plusDays(7).atTime(21, 0)), SilenceSchedules.periods(listOf(night.copy(pausedUntil = "2026-11-06")), monday, monday.plusDays(13)).map { it.start })
        assertTrue(SilenceSchedules.periods(listOf(night.copy(pausedUntil = SilenceSchedules.FOREVER)), monday, monday.plusDays(13)).isEmpty())
        assertTrue(SilenceSchedules.periods(listOf(night.copy(enabled = false)), monday, monday.plusDays(13)).isEmpty())
        assertEquals("pn–pt", SilenceSchedules.daysText(listOf(5, 4, 3, 2, 1)))
        assertEquals("21:00", SilenceSchedules.clock(21 * 60))
    }

    @Test
    fun aOneTimeScheduleSilencesOnlyItsDayAndOlderAppsDoNotGetIt() {
        // B-033: 28.01.2027 22:00–2:00 — one period, into the next day; the days of the week and the pause do not count.
        val once = SilenceSchedule("o", "s", "Wesele", 22 * 60, 2 * 60, emptyList(), pausedUntil = SilenceSchedules.FOREVER, date = "2027-01-28")
        val day = LocalDate.of(2027, 1, 28)
        val periods = SilenceSchedules.periods(listOf(once), day.minusDays(10), day.plusDays(10))
        assertEquals(listOf(day.atTime(22, 0)), periods.map { it.start })
        assertEquals(day.plusDays(1).atTime(2, 0), periods.single().end)
        assertTrue(SilenceSchedules.periods(listOf(once.copy(enabled = false)), day, day).isEmpty())
        // "minął": not on its day nor the morning after (past midnight), yes two days later.
        assertTrue(!once.over(day) && !once.over(day.plusDays(1)) && once.over(day.plusDays(2)))
        assertTrue(once.copy(to = 23 * 60).over(day.plusDays(1)))

        val weekly = once.copy(id = "w", date = null, days = listOf(5))
        val list = listOf(pl.ambif.ambify.shared.StudentSilence("s", schedules = listOf(weekly, once)))
        assertEquals(listOf("w"), pl.ambif.ambify.shared.ApiLevels.silence(2, list).single().schedules.map { it.id })
        assertEquals(listOf("w", "o"), pl.ambif.ambify.shared.ApiLevels.silence(3, list).single().schedules.map { it.id })
    }

    @Test
    fun aPhonesPushAddressIsKeptPerSignedInPhone() {
        val database = Db.open(Files.createTempDirectory("ambify-push2").resolve("t.db").toString())
        val accounts = AccountService(database, tokens)
        val owner = accounts.session(accounts.setup(SetupRequest("Pacakowie", "Michał Pacak", "michal@pacak.waw.pl", "sekretne1", "S24")))
        val push = pl.ambif.ambify.server.push.Push(database)
        push.saveToken(owner, "token-1")
        push.saveToken(owner, "token-2")
        assertEquals(listOf(owner.sessionId to "token-2"), push.tokensOf(owner.userId))
        assertEquals("invalid_request", assertFailsWith<ApiException> { push.saveToken(owner, " ") }.code)
    }

    @Test
    fun theSilenceLastsFromTheFirstToTheLastLessonThatTakesPlace() {
        fun lesson(position: Int, time: String, cancelled: Boolean = false) = Lesson(
            "2026-11-02", position, "Matematyka", "21", "", time,
            if (cancelled) LessonChange(ChangeKind.CANCELLED) else null,
        )
        val day = listOf(lesson(1, "08:00-08:45", cancelled = true), lesson(2, "8:50-9:35"), lesson(5, "11:50-12:35"), lesson(6, "12:45-13:30", cancelled = true))
        assertEquals(java.time.LocalTime.of(8, 50) to java.time.LocalTime.of(12, 35), SchoolSilence.window(day, "2026-11-02"))
        assertEquals(null, SchoolSilence.window(day, "2026-11-03"))
        assertEquals(null, SchoolSilence.window(listOf(lesson(1, "08:00-08:45", cancelled = true)), "2026-11-02"))
    }

    @Test
    fun aRoleSeesOnlyItsOwnPlanUntilAllowedToSeeAll() {
        val w = world()
        val bartosz = w.timetable.week(w.owner, monday).students.first { it.name == "Bartosz" }
        w.timetable.linkStudent(w.owner, bartosz.id, w.accounts.me(w.user).id)

        // The lowest role (User) sees only the student linked to their account.
        assertEquals(listOf("Bartosz"), w.timetable.week(w.user, monday).students.map { it.name })

        // Allowed to see all: every student shows.
        val user = w.accounts.permissionTable(w.owner).roles.single { it.name == "User" }
        w.accounts.setPermission(w.owner, user.id, Action.TIMETABLE_VIEW_ALL, Mode.ALLOWED)
        assertEquals(listOf("Bartosz", "Filip"), w.timetable.week(w.user, monday).students.map { it.name })

        // Denied both "own" and "all": no access to the timetable at all.
        w.accounts.setPermission(w.owner, user.id, Action.TIMETABLE_VIEW_ALL, Mode.DENIED)
        w.accounts.setPermission(w.owner, user.id, Action.TIMETABLE_VIEW_SELF, Mode.DENIED)
        assertEquals("forbidden", assertFailsWith<ApiException> { w.timetable.week(w.user, monday) }.code)
    }

    @Test
    fun theSamePupilStaysTheSameStudent() {
        val w = world()
        val bartosz = w.timetable.week(w.owner, monday).students.first { it.name == "Bartosz" }
        w.timetable.linkStudent(w.owner, bartosz.id, w.accounts.me(w.user).id)
        w.timetable.addActivities(w.owner, request(bartosz.id))

        // A second parent account sees Bartosz too and a pupil of the same first name from another school.
        w.diary.pupil("u2|3", "Filip", "Nowak", "1a")
        val second = w.timetable.connectDiary(w.owner, DiaryKind.VULCAN, listOf("u1|7", "u2|3"))
        assertEquals(listOf("Bartosz", "Filip N."), second.pupils.map { it.name })
        assertEquals(bartosz.id, second.pupils.first().studentId)
        assertEquals(2, w.timetable.diaryConnections(w.owner).size)
        val week = w.timetable.week(w.owner, monday)
        assertEquals(listOf("Bartosz", "Filip", "Filip N."), week.students.map { it.name })
        assertEquals(w.accounts.me(w.user).id, week.students.first().memberId)
        assertEquals(1, week.activities.size)
    }

    @Test
    fun connectingAgainReplacesTheOldConnection() {
        val w = world()
        val old = w.timetable.diaryConnections(w.owner).single()
        w.timetable.connectDiary(w.owner, DiaryKind.VULCAN, listOf("u1|7", "u1|8"))
        val now = w.timetable.diaryConnections(w.owner).single()
        assertTrue(old.id != now.id)
        assertEquals(listOf("u1|7,u1|8"), w.diary.disconnected)
    }

    @Test
    fun updatesReplaceLessonsAndKeepErrors() {
        val w = world()
        val connection = w.timetable.diaryConnections(w.owner).single()
        val filip = connection.pupils.last().studentId
        w.diary.lessons["u1|8"] = listOf(
            DiaryLesson(monday, 1, "Matematyka", "21", "Anna Nowak", "08:00-08:45", LessonChange(ChangeKind.SUBSTITUTION, "Nieobecność nauczyciela")),
        )
        w.timetable.syncDiary(w.owner, connection.id)
        val lessons = w.timetable.week(w.owner, monday).lessons.getValue(filip)
        assertEquals(1, lessons.size)
        assertEquals(ChangeKind.SUBSTITUTION, lessons.single().change?.kind)

        w.diary.failing = true
        val failed = w.timetable.syncDiary(w.owner, connection.id)
        assertEquals("Brak połączenia z eduVulcan.", failed.lastError)
        assertEquals(1, w.timetable.week(w.owner, monday).lessons.getValue(filip).size)
        assertEquals("diary", assertFailsWith<ApiException> { w.timetable.connectDiary(w.owner, DiaryKind.VULCAN, listOf("u1|7")) }.code)

        w.diary.failing = false
        w.timetable.disconnectDiary(w.owner, connection.id)
        assertTrue(w.timetable.diaryConnections(w.owner).isEmpty())
        // The students and their lessons stay.
        assertEquals(1, w.timetable.week(w.owner, monday).lessons.getValue(filip).size)
    }
}
