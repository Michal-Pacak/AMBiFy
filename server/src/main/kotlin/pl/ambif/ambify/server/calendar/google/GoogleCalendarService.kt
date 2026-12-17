package pl.ambif.ambify.server.calendar.google

import io.ktor.http.HttpStatusCode
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.slf4j.LoggerFactory
import pl.ambif.ambify.server.accounts.AccountService
import pl.ambif.ambify.server.accounts.ApiException
import pl.ambif.ambify.server.accounts.Organizations
import pl.ambif.ambify.server.accounts.UserSession
import pl.ambif.ambify.server.accounts.Users
import pl.ambif.ambify.server.calendar.CalendarEvents
import pl.ambif.ambify.server.calendar.CalendarRevisions
import pl.ambif.ambify.server.timetable.diary.Vault
import pl.ambif.ambify.shared.Action
import pl.ambif.ambify.shared.CalendarStudent
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.ExtraActivity
import pl.ambif.ambify.shared.GoogleCalendar
import pl.ambif.ambify.shared.GoogleCalendarChoice
import pl.ambif.ambify.shared.GoogleCalendars
import pl.ambif.ambify.shared.GoogleConnectRequest
import pl.ambif.ambify.shared.GoogleProblem
import pl.ambif.ambify.shared.GoogleStart
import pl.ambif.ambify.shared.GoogleStartRequest
import pl.ambif.ambify.shared.GoogleState
import pl.ambif.ambify.shared.Mode
import pl.ambif.ambify.shared.ModuleId
import pl.ambif.ambify.shared.OccurrenceException

/**
 * 0.8.3: Kalendarz Google grupy (plansza 17). A group connects one Google calendar; from then on it is the same as
 * the group's calendar both ways (decisions 16.12):
 *  - AMBiFy → Google: every event whose calendar rev is newer than the connection's pushed_rev ([push]), checked every
 *    [PUSH_EVERY] and right after [Synchronizuj teraz]; events waiting for approval go only after the approval.
 *  - Google → AMBiFy: Google's changes since the sync token every [PULL_EVERY] ([pull]). New events are "dla
 *    wszystkich", "Bez kategorii", author "Kalendarz Google". Deleting in one deletes in the other.
 *  - The later change wins; the losing version goes to google_sync_log (server only).
 *  - 3a: extra activities of the Timetable ("Dodaj do kalendarza") go one way, holidays and breaks do not.
 * Google is never called inside a database transaction.
 */
class GoogleCalendarService(
    private val database: Database,
    private val accounts: AccountService,
    private val vault: Vault,
    /** Null = no OAuth client configured on this server: connecting says so. */
    private val api: GoogleApi?,
    /** The app's address scheme for coming back from the browser ("ambify", the TEST app "ambifytest"). */
    private val returnScheme: String = "ambify",
    /** Extra activities in the group's calendar and the students, from the Timetable. Runs in a transaction. */
    private val feed: (organizationId: String) -> Pair<List<ExtraActivity>, List<CalendarStudent>> = { emptyList<ExtraActivity>() to emptyList() },
    private val clock: () -> Long = System::currentTimeMillis,
    /** The first round after connecting in the background (false in the tests: at once). */
    private val firstSyncInBackground: Boolean = true,
) {
    private val log = LoggerFactory.getLogger(GoogleCalendarService::class.java)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val locks = ConcurrentHashMap<String, Any>()
    private val access = ConcurrentHashMap<String, Pair<String, Long>>()
    private val lastPull = ConcurrentHashMap<String, Long>()

    // --- screens 1–4 ---

    fun state(session: UserSession): GoogleState = transaction(database) {
        val membership = accounts.membership(session)
        stateOf(membership.organizationId, accounts.can(membership, Action.CALENDAR_GOOGLE_GROUP) == Mode.ALLOWED)
    }

    /** Screen 2 → [Dalej]: Google's sign-in address for the person's choice of account. */
    fun start(session: UserSession, request: GoogleStartRequest): GoogleStart {
        val google = api ?: throw notConfigured()
        accounts.requireModule(session, ModuleId.CALENDAR)
        val authId = UUID.randomUUID().toString()
        val state = UUID.randomUUID().toString() + UUID.randomUUID().toString().take(8)
        transaction(database) {
            val membership = accounts.requireAction(session, Action.CALENDAR_GOOGLE_GROUP)
            GoogleAuths.deleteWhere { GoogleAuths.createdAt less clock() - AUTH_TTL }
            GoogleAuths.insert {
                it[id] = authId
                it[organizationId] = membership.organizationId
                it[userId] = session.userId
                it[GoogleAuths.state] = state
                it[createdAt] = clock()
            }
        }
        return GoogleStart(authId, google.authUrl(state, request.email?.trim()?.ifEmpty { null }))
    }

    /**
     * Google's return in the browser: keeps the account's sign-in for this attempt and sends the person back to the
     * app. Returns the page to show (it opens the app at once).
     */
    fun callback(state: String?, code: String?, error: String?): String {
        val google = api ?: return page("Kalendarz Google", "Na tym serwerze Kalendarz Google nie jest jeszcze włączony.", null)
        val auth = state?.let { s -> transaction(database) { GoogleAuths.selectAll().where { GoogleAuths.state eq s }.singleOrNull() } }
            ?: return page("Logowanie wygasło", "Wróć do AMBiFy i spróbuj jeszcze raz.", null)
        val authId = auth[GoogleAuths.id]
        if (clock() - auth[GoogleAuths.createdAt] > AUTH_TTL) return finish(authId, RESULT_ERROR, "Logowanie wygasło", "Wróć do AMBiFy i spróbuj jeszcze raz.")
        if (code == null) {
            return finish(authId, RESULT_CANCELLED, "Anulowano", "Nie połączono kalendarza. Wróć do AMBiFy.".takeIf { error != null } ?: "Wróć do AMBiFy.")
        }
        return try {
            val tokens = google.exchange(code)
            if (!tokens.scopes.containsAll(listOf(GoogleApi.SCOPE_EVENTS, GoogleApi.SCOPE_LIST))) {
                tokens.refreshToken?.let { google.revoke(it) }
                return finish(authId, RESULT_SCOPES, "Brakuje zgody", "Przy logowaniu w Google zaznacz wszystkie pola zgody. Wróć do AMBiFy i spróbuj jeszcze raz.")
            }
            val refresh = tokens.refreshToken ?: return finish(authId, RESULT_ERROR, "Nie udało się", "Google nie dał stałego dostępu. Wróć do AMBiFy i spróbuj jeszcze raz.")
            // The primary calendar's id is the account's e-mail.
            val email = google.calendars(tokens.accessToken).firstOrNull { it.primary }?.id ?: ""
            transaction(database) {
                GoogleAuths.update({ GoogleAuths.id eq authId }) {
                    it[token] = vault.seal(refresh)
                    it[GoogleAuths.email] = email
                    it[result] = RESULT_OK
                }
            }
            page("Zalogowano", "Wracamy do AMBiFy, gdzie wybierzesz kalendarz.", returnLink(authId, RESULT_OK))
        } catch (e: Exception) {
            log.warn("Google sign-in failed: {}", e.message)
            finish(authId, RESULT_ERROR, "Nie udało się", "Google nie potwierdził logowania. Wróć do AMBiFy i spróbuj jeszcze raz.")
        }
    }

    /** Screen 3: the account's calendars the person may change, with how many events each has. */
    fun calendars(session: UserSession, authId: String): GoogleCalendars {
        val google = api ?: throw notConfigured()
        val (auth, organizationId) = signedIn(session, authId)
        val accessToken = tokenFor(auth)
        val calendars = google.calendars(accessToken).filter { it.writable }
        return transaction(database) {
            val taken = GoogleConnections.selectAll().where { GoogleConnections.organizationId neq organizationId }
                .associate { it[GoogleConnections.calendarId] to communityName(it[GoogleConnections.organizationId]) }
            val groupEvents = CalendarEvents.selectAll().where {
                (CalendarEvents.organizationId eq organizationId) and (CalendarEvents.deleted eq false) and (CalendarEvents.pending eq false)
            }.count().toInt()
            Triple(taken, groupEvents, auth[GoogleAuths.email].orEmpty())
        }.let { (taken, groupEvents, email) ->
            GoogleCalendars(
                account = email,
                calendars = calendars.sortedWith(compareByDescending<GoogleCalendarEntry> { it.primary }.thenBy { it.name.lowercase() }).map { calendar ->
                    GoogleCalendarChoice(
                        id = calendar.id,
                        name = calendar.name,
                        primary = calendar.primary,
                        events = if (calendar.id in taken) 0 else runCatching { google.countEvents(accessToken, calendar.id) }.getOrDefault(0),
                        takenBy = taken[calendar.id],
                    )
                },
                groupEvents = groupEvents,
            )
        }
    }

    /** Screen 3 → [Połącz] (or [+ Utwórz nowy kalendarz w Google]): the group's connection from now on. */
    fun connect(session: UserSession, authId: String, request: GoogleConnectRequest): GoogleState {
        val google = api ?: throw notConfigured()
        val (auth, organizationId) = signedIn(session, authId)
        val accessToken = tokenFor(auth)
        val calendar = if (request.create) {
            // Michał 17.12: the group's name is only suggested — the person may call it otherwise.
            val name = request.name?.trim()?.takeIf { it.isNotEmpty() } ?: transaction(database) { communityName(organizationId) }
            if (name.length > NAME_MAX) throw ApiException(HttpStatusCode.BadRequest, "invalid_request", "Nazwa kalendarza może mieć najwyżej $NAME_MAX znaków.")
            google.createCalendar(accessToken, name)
        } else {
            val id = request.calendarId ?: throw ApiException(HttpStatusCode.BadRequest, "invalid_request", "Wybierz kalendarz.")
            google.calendars(accessToken).firstOrNull { it.id == id && it.writable }
                ?: throw ApiException(HttpStatusCode.BadRequest, "not_writable", "Tego kalendarza nie możesz zmieniać na tym koncie Google.")
        }
        val old = transaction(database) {
            val taken = GoogleConnections.selectAll()
                .where { (GoogleConnections.calendarId eq calendar.id) and (GoogleConnections.organizationId neq organizationId) }.singleOrNull()
            if (taken != null) {
                throw ApiException(HttpStatusCode.Conflict, "taken", "Ten kalendarz jest już kalendarzem grupy „${communityName(taken[GoogleConnections.organizationId])}”. Wybierz inny.")
            }
            val old = GoogleConnections.selectAll().where { GoogleConnections.organizationId eq organizationId }.singleOrNull()
            // "Zmień kalendarz": the old copy in Google stays as it is, it just stops changing.
            GoogleConnections.deleteWhere { GoogleConnections.organizationId eq organizationId }
            GoogleEventLinks.deleteWhere { GoogleEventLinks.organizationId eq organizationId }
            GoogleConnections.insert {
                it[GoogleConnections.organizationId] = organizationId
                it[email] = auth[GoogleAuths.email].orEmpty()
                it[token] = auth[GoogleAuths.token]!!
                it[calendarId] = calendar.id
                it[calendarName] = calendar.name
                it[connectedBy] = session.userId
                it[connectedAt] = clock()
                it[pushedRev] = 0
            }
            GoogleAuths.deleteWhere { GoogleAuths.id eq authId }
            note(organizationId, CONNECTION, null, "połączono: ${calendar.name} (${auth[GoogleAuths.email]})")
            old
        }
        access.remove(organizationId)
        lastPull.remove(organizationId)
        old?.let { releaseToken(it) }
        // The first round (both ways, with merging) runs in the background; screen 4 shows it when done.
        if (firstSyncInBackground) {
            thread(isDaemon = true, name = "google-first-sync") { runCatching { sync(organizationId, pull = true) } }
        } else {
            sync(organizationId, pull = true)
        }
        return transaction(database) { stateOf(organizationId, canManage = true) }
    }

    /** [Synchronizuj teraz]: Google's changes and ours, now. */
    fun syncNow(session: UserSession): GoogleState {
        val organizationId = transaction(database) { accounts.requireAction(session, Action.CALENDAR_GOOGLE_GROUP).organizationId }
        sync(organizationId, pull = true)
        return transaction(database) { stateOf(organizationId, canManage = true) }
    }

    /** [Odłącz kalendarz]: nothing goes to Google any more; the copy in Google stays as it was. */
    fun disconnect(session: UserSession): GoogleState {
        val (organizationId, old) = transaction(database) {
            val organizationId = accounts.requireAction(session, Action.CALENDAR_GOOGLE_GROUP).organizationId
            val old = GoogleConnections.selectAll().where { GoogleConnections.organizationId eq organizationId }.singleOrNull()
            GoogleConnections.deleteWhere { GoogleConnections.organizationId eq organizationId }
            GoogleEventLinks.deleteWhere { GoogleEventLinks.organizationId eq organizationId }
            if (old != null) note(organizationId, CONNECTION, null, "odłączono: ${old[GoogleConnections.calendarName]}")
            organizationId to old
        }
        access.remove(organizationId)
        old?.let { releaseToken(it) }
        return transaction(database) { stateOf(organizationId, canManage = true) }
    }

    // --- the rounds ---

    /** Checks the connections every [PUSH_EVERY]: sends AMBiFy's changes at once, takes Google's every [PULL_EVERY]. */
    fun startBackground() {
        if (api == null) return
        thread(isDaemon = true, name = "google-sync") {
            while (true) {
                Thread.sleep(PUSH_EVERY)
                runCatching { tick() }.onFailure { log.warn("Google sync round failed", it) }
            }
        }
    }

    /** One look at every connection (public for the tests). */
    fun tick() {
        val due = transaction(database) {
            GoogleAuths.deleteWhere { GoogleAuths.createdAt less clock() - AUTH_TTL }
            GoogleConnections.selectAll().where { GoogleConnections.problem.isNull() }.map { row ->
                val organizationId = row[GoogleConnections.organizationId]
                val pull = clock() - (lastPull[organizationId] ?: 0) >= PULL_EVERY
                Triple(organizationId, pull, pull || CalendarRevisions.current(organizationId) > row[GoogleConnections.pushedRev])
            }
        }
        due.filter { it.third }.forEach { (organizationId, pull, _) -> runCatching { sync(organizationId, pull) } }
    }

    /** One round for a group: Google's changes first (when [pull]), then ours, then the extra activities. */
    fun sync(organizationId: String, pull: Boolean) {
        val google = api ?: return
        synchronized(locks.getOrPut(organizationId) { Any() }) {
            val connection = transaction(database) {
                GoogleConnections.selectAll().where { GoogleConnections.organizationId eq organizationId }.singleOrNull()
            } ?: return
            if (connection[GoogleConnections.problem] != null) return
            try {
                val token = accessToken(google, organizationId, connection)
                val calendarId = connection[GoogleConnections.calendarId]
                if (pull || connection[GoogleConnections.syncToken] == null) {
                    pull(google, token, organizationId, calendarId, connection[GoogleConnections.syncToken])
                    activities(google, token, organizationId, calendarId)
                    lastPull[organizationId] = clock()
                }
                push(google, token, organizationId, calendarId)
                transaction(database) {
                    GoogleConnections.update({ GoogleConnections.organizationId eq organizationId }) { it[lastSyncAt] = clock() }
                }
            } catch (e: GoogleAuthException) {
                access.remove(organizationId)
                // A refused access token is tried once more with a new one; a refused sign-in needs the person.
                if (e.message == "access token refused") return
                problem(organizationId, GoogleProblem.EXPIRED, "Google odrzucił dostęp: ${e.message}")
            } catch (e: GoogleHttpException) {
                if (e.status == 404 || (e.status == 403 && !e.transient)) {
                    problem(organizationId, GoogleProblem.CALENDAR_GONE, "kalendarza nie ma albo nie można go zmieniać: ${e.message}")
                } else {
                    log.info("Google sync of {} waits: {} {}", organizationId, e.status, e.message)
                }
            }
        }
    }

    // --- Google → AMBiFy ---

    private fun pull(google: GoogleApi, token: String, organizationId: String, calendarId: String, syncToken: String?) {
        val items = mutableListOf<JsonObject>()
        var next: String? = null
        var newToken: String? = null
        try {
            do {
                val page = google.events(token, calendarId, syncToken, next)
                items += page.items
                next = page.nextPageToken
                if (next == null) newToken = page.nextSyncToken
            } while (next != null)
        } catch (e: GoogleHttpException) {
            if (e.status == 410 && syncToken != null) {
                // Google forgot the mark: list everything again.
                transaction(database) { note(organizationId, FROM_GOOGLE, null, "pełna synchronizacja (Google unieważnił znacznik)") }
                return pull(google, token, organizationId, calendarId, null)
            }
            throw e
        }
        // Series first, their changed occurrences after (they need the series).
        val (instances, masters) = items.partition { it.text("recurringEventId") != null }
        // Copies of extra activities left from an earlier connection to this calendar go away (one way, AMBiFy's own).
        val strays = mutableListOf<String>()
        masters.forEach { item -> transaction(database) { applyMaster(organizationId, item)?.let(strays::add) } }
        strays.forEach { id ->
            google.delete(token, calendarId, id)
            transaction(database) { note(organizationId, FROM_GOOGLE, null, "zajęcia: usunięto zbędną kopię z wcześniejszego połączenia") }
        }
        instances.forEach { item -> transaction(database) { applyInstance(organizationId, item) } }
        if (syncToken == null) {
            // A full list: what is linked but not there any more was deleted in Google meanwhile.
            val seen = masters.map { it.text("id") }.toSet()
            transaction(database) {
                GoogleEventLinks.selectAll().where { (GoogleEventLinks.organizationId eq organizationId) and (GoogleEventLinks.activity eq false) }
                    .filter { it[GoogleEventLinks.googleId] !in seen }
                    .forEach { link -> deleteFromGoogle(organizationId, link) }
            }
        }
        transaction(database) {
            GoogleConnections.update({ GoogleConnections.organizationId eq organizationId }) { it[GoogleConnections.syncToken] = newToken }
        }
    }

    /**
     * A series or a single event from Google. Must run in a transaction. Returns the Google id of an extra activity
     * copy to delete (left from an earlier connection while the activity already has its copy).
     */
    private fun applyMaster(organizationId: String, item: JsonObject): String? {
        val googleId = item.text("id") ?: return null
        val link = linkByGoogle(organizationId, googleId)
        if (item.text("status") == "cancelled") {
            if (link != null) {
                if (link[GoogleEventLinks.activity]) {
                    // One way: an extra activity deleted in Google comes back with the next round.
                    GoogleEventLinks.deleteWhere { (GoogleEventLinks.organizationId eq organizationId) and (GoogleEventLinks.googleId eq googleId) }
                } else {
                    deleteFromGoogle(organizationId, link)
                }
            }
            return null
        }
        if (link?.get(GoogleEventLinks.activity) == true) return null
        GoogleMapping.activityId(item)?.let { activityId -> return adoptActivity(organizationId, activityId, googleId, item) }
        if (link != null) {
            val row = eventRow(link[GoogleEventLinks.eventId])
            if (row == null) {
                unlink(organizationId, link[GoogleEventLinks.eventId])
            } else {
                // A deleted one goes away from Google in the push of this round.
                if (!row[CalendarEvents.deleted]) applyChange(organizationId, item, row, link)
                return null
            }
        }
        // Not linked yet: ours from an earlier connection to this calendar, or the same event in both, or a new one.
        val known = GoogleMapping.ambifyId(item)?.let { eventRow(it) }
            ?.takeIf { it[CalendarEvents.organizationId] == organizationId && !it[CalendarEvents.deleted] && linkByEvent(organizationId, it[CalendarEvents.id]) == null }
        val converted = GoogleMapping.fromGoogle(item, known?.let { values(it) }) ?: run {
            note(organizationId, FROM_GOOGLE, null, "pominięte (nieczytelny czas): ${item.text("summary")}")
            return null
        }
        val twin = known ?: twin(organizationId, converted.values)
        if (twin != null) {
            // Merged (decision 3a): AMBiFy's version goes to Google with the next push (synced_rev 0).
            link(organizationId, twin[CalendarEvents.id], googleId, syncedRev = 0, etag = item.text("etag"))
            note(organizationId, FROM_GOOGLE, twin[CalendarEvents.id], "połączone z wydarzeniem AMBiFy: ${converted.values.title}")
            return null
        }
        val eventId = UUID.randomUUID().toString()
        val exdates = GoogleMapping.exdates(item.array("recurrence")).map { OccurrenceException(it, cancelled = true) }
        val rev = CalendarRevisions.next(organizationId)
        CalendarEvents.insert {
            it[id] = eventId
            it[CalendarEvents.organizationId] = organizationId
            it[kind] = converted.values.kind.name
            it[values] = json.encodeToString(converted.values)
            it[exceptions] = json.encodeToString(exdates)
            it[createdBy] = GoogleCalendar.AUTHOR
            it[createdAt] = clock()
            it[pending] = false
            it[deleted] = false
            it[CalendarEvents.rev] = rev
        }
        link(organizationId, eventId, googleId, syncedRev = rev, etag = item.text("etag"))
        if (!converted.supported) note(organizationId, FROM_GOOGLE, eventId, "uproszczone powtarzanie: ${item.array("recurrence")}")
        return null
    }

    /** A linked event changed in Google: the later change wins. Must run in a transaction. */
    private fun applyChange(organizationId: String, item: JsonObject, row: ResultRow, link: ResultRow) {
        val eventId = row[CalendarEvents.id]
        if (item.text("etag") != null && item.text("etag") == link[GoogleEventLinks.etag]) return
        val current = values(row)
        val converted = GoogleMapping.fromGoogle(item, current) ?: return
        val localChanged = row[CalendarEvents.rev] > link[GoogleEventLinks.syncedRev]
        if (localChanged) {
            val localAt = row[CalendarEvents.changedAt] ?: row[CalendarEvents.createdAt]
            if (GoogleMapping.updatedAt(item) < localAt) {
                note(organizationId, CONFLICT, eventId, "wygrała zmiana w AMBiFy, wersja z Google odrzucona", item.toString())
                setLink(organizationId, eventId, etag = item.text("etag"))
                return
            }
            note(organizationId, CONFLICT, eventId, "wygrała zmiana w Google, wersja z AMBiFy odrzucona", json.encodeToString(current))
        }
        val exdates = GoogleMapping.exdates(item.array("recurrence"))
        val exceptions = exceptions(row).let { list -> list + exdates.filter { d -> list.none { it.date == d } }.map { OccurrenceException(it, cancelled = true) } }
        if (GoogleMapping.same(converted.values, current) && exceptions == exceptions(row)) {
            setLink(organizationId, eventId, etag = item.text("etag"), syncedRev = row[CalendarEvents.rev].takeIf { !localChanged })
            return
        }
        val rev = CalendarRevisions.next(organizationId)
        CalendarEvents.update({ CalendarEvents.id eq eventId }) {
            it[values] = json.encodeToString(converted.values.copy(kind = current.kind))
            it[CalendarEvents.exceptions] = json.encodeToString(exceptions)
            it[changedBy] = GoogleCalendar.AUTHOR
            it[changedAt] = clock()
            it[CalendarEvents.rev] = rev
        }
        setLink(organizationId, eventId, etag = item.text("etag"), syncedRev = rev)
        if (!converted.supported) note(organizationId, FROM_GOOGLE, eventId, "uproszczone powtarzanie: ${item.array("recurrence")}")
    }

    /** One occurrence of a series changed or cancelled in Google ("Tylko to"). Must run in a transaction. */
    private fun applyInstance(organizationId: String, item: JsonObject) {
        val link = linkByGoogle(organizationId, item.text("recurringEventId") ?: return) ?: return
        if (link[GoogleEventLinks.activity]) return
        val row = eventRow(link[GoogleEventLinks.eventId])?.takeIf { !it[CalendarEvents.deleted] } ?: return
        val date = GoogleMapping.originalDate(item) ?: return
        val current = exceptions(row)
        val wanted = if (item.text("status") == "cancelled") {
            OccurrenceException(date, cancelled = true)
        } else {
            val converted = GoogleMapping.fromGoogle(item, values(row), recurrence = false) ?: return
            OccurrenceException(date, values = converted.values)
        }
        val existing = current.firstOrNull { it.date == date }
        val same = existing != null && existing.cancelled == wanted.cancelled &&
            (wanted.values?.let { w -> existing.values?.let { GoogleMapping.same(it, w) } == true } ?: true)
        if (same) return
        val wasSynced = row[CalendarEvents.rev] <= link[GoogleEventLinks.syncedRev]
        val rev = CalendarRevisions.next(organizationId)
        CalendarEvents.update({ CalendarEvents.id eq row[CalendarEvents.id] }) {
            it[exceptions] = json.encodeToString(current.filter { e -> e.date != date } + wanted)
            it[changedBy] = GoogleCalendar.AUTHOR
            it[changedAt] = clock()
            it[CalendarEvents.rev] = rev
        }
        // Our own unsent change stays to be sent; else this one counts as already in Google.
        if (wasSynced) setLink(organizationId, row[CalendarEvents.id], syncedRev = rev)
    }

    /** Deleted in Google → deleted in AMBiFy (decision 16.12, 1:1). Must run in a transaction. */
    private fun deleteFromGoogle(organizationId: String, link: ResultRow) {
        val eventId = link[GoogleEventLinks.eventId]
        val row = eventRow(eventId)
        if (row != null && !row[CalendarEvents.deleted]) {
            val rev = CalendarRevisions.next(organizationId)
            CalendarEvents.update({ CalendarEvents.id eq eventId }) {
                it[deleted] = true
                it[changedBy] = GoogleCalendar.AUTHOR
                it[changedAt] = clock()
                it[CalendarEvents.rev] = rev
            }
            note(organizationId, FROM_GOOGLE, eventId, "usunięte w Google: ${values(row).title}")
        }
        unlink(organizationId, eventId)
    }

    // --- AMBiFy → Google ---

    private fun push(google: GoogleApi, token: String, organizationId: String, calendarId: String) {
        val (from, rows) = transaction(database) {
            val from = GoogleConnections.selectAll().where { GoogleConnections.organizationId eq organizationId }.single()[GoogleConnections.pushedRev]
            from to CalendarEvents.selectAll()
                .where { (CalendarEvents.organizationId eq organizationId) and (CalendarEvents.rev greater from) }
                .orderBy(CalendarEvents.rev).toList()
        }
        var done = from
        for (row in rows) {
            try {
                pushOne(google, token, organizationId, calendarId, row)
            } catch (e: GoogleHttpException) {
                // Busy Google or no network: the rest waits for the next round (pushed_rev stays here). 404 left
                // here (an update falls back to an insert) means the calendar itself is gone.
                if (e.transient || e.status == 404) throw e
                transaction(database) { note(organizationId, TO_GOOGLE, row[CalendarEvents.id], "Google nie przyjął: ${e.status} ${e.message}") }
            }
            done = row[CalendarEvents.rev]
            transaction(database) {
                GoogleConnections.update({ GoogleConnections.organizationId eq organizationId }) { it[pushedRev] = done }
            }
        }
    }

    private fun pushOne(google: GoogleApi, token: String, organizationId: String, calendarId: String, row: ResultRow) {
        val eventId = row[CalendarEvents.id]
        val link = transaction(database) { linkByEvent(organizationId, eventId) }
        if (link != null && link[GoogleEventLinks.syncedRev] >= row[CalendarEvents.rev]) return
        if (row[CalendarEvents.deleted]) {
            if (link != null) {
                google.delete(token, calendarId, link[GoogleEventLinks.googleId])
                transaction(database) { unlink(organizationId, eventId) }
            }
            return
        }
        // Waiting for approval: it goes to Google when approved (the approval gives it a new rev).
        if (row[CalendarEvents.pending]) return
        val values = values(row)
        val body = GoogleMapping.toGoogle(eventId, values)
        val saved = if (link != null) {
            val googleId = link[GoogleEventLinks.googleId]
            try {
                // Only over the version AMBiFy last saw: a change made in Google since then is not overwritten blindly.
                google.update(token, calendarId, googleId, body, ifMatch = link[GoogleEventLinks.etag])
            } catch (e: GoogleHttpException) {
                when (e.status) {
                    // Deleted in Google meanwhile and changed in AMBiFy later: the later change wins, it comes back.
                    404, 410 -> google.insert(token, calendarId, body)
                    // Changed in both since the last round: the later change wins (the same rule as when taking from Google).
                    412 -> {
                        val current = google.event(token, calendarId, googleId)
                        val googleWon = transaction(database) {
                            val fresh = eventRow(eventId) ?: return@transaction true
                            val freshLink = linkByEvent(organizationId, eventId) ?: return@transaction true
                            applyChange(organizationId, current, fresh, freshLink)
                            val after = linkByEvent(organizationId, eventId)
                            after != null && after[GoogleEventLinks.syncedRev] >= (eventRow(eventId)?.get(CalendarEvents.rev) ?: 0)
                        }
                        if (googleWon) return
                        google.update(token, calendarId, googleId, body)
                    }
                    else -> throw e
                }
            }
        } else {
            google.insert(token, calendarId, body)
        }
        val googleId = saved.text("id")!!
        exceptions(row).forEach { exception -> pushOccurrence(google, token, calendarId, googleId, exception) }
        transaction(database) {
            if (linkByEvent(organizationId, eventId) == null) {
                link(organizationId, eventId, googleId, syncedRev = row[CalendarEvents.rev], etag = saved.text("etag"))
            } else {
                GoogleEventLinks.update({ (GoogleEventLinks.organizationId eq organizationId) and (GoogleEventLinks.eventId eq eventId) }) {
                    it[GoogleEventLinks.googleId] = googleId
                    it[syncedRev] = row[CalendarEvents.rev]
                    it[etag] = saved.text("etag")
                }
            }
        }
    }

    /** "Tylko to" in Google: the occurrence of that day changed or cancelled. */
    private fun pushOccurrence(google: GoogleApi, token: String, calendarId: String, googleId: String, exception: OccurrenceException) {
        val day = java.time.LocalDate.parse(exception.date)
        val instance = google.instances(token, calendarId, googleId, GoogleMapping.instant(day, -1), GoogleMapping.instant(day, 2))
            .firstOrNull { GoogleMapping.originalDate(it) == exception.date } ?: return
        val instanceId = instance.text("id") ?: return
        when {
            exception.cancelled -> if (instance.text("status") != "cancelled") {
                google.patch(token, calendarId, instanceId, buildJsonObject { put("status", "cancelled") })
            }
            else -> exception.values?.let { google.patch(token, calendarId, instanceId, GoogleMapping.occurrence(it)) }
        }
    }

    /** 3a: extra activities with "Dodaj do kalendarza" go to Google one way; changed ones again, removed ones away. */
    private fun activities(google: GoogleApi, token: String, organizationId: String, calendarId: String) {
        val (activities, links) = transaction(database) {
            val (activities, students) = feed(organizationId)
            val names = students.associate { it.id to it.name }
            activities.map { it to names[it.studentId] } to GoogleEventLinks.selectAll()
                .where { (GoogleEventLinks.organizationId eq organizationId) and (GoogleEventLinks.activity eq true) }
                .associateBy { it[GoogleEventLinks.eventId] }
        }
        for ((activity, student) in activities) {
            val hash = hash(json.encodeToString(activity.copy(createdByName = "")) + student)
            val link = links[activity.id]
            if (link?.get(GoogleEventLinks.activityHash) == hash) continue
            val body = GoogleMapping.activity(activity, student)
            val saved = try {
                link?.let { google.update(token, calendarId, it[GoogleEventLinks.googleId], body) } ?: google.insert(token, calendarId, body)
            } catch (e: GoogleHttpException) {
                if (e.transient) throw e
                if (link != null && (e.status == 404 || e.status == 410)) google.insert(token, calendarId, body) else {
                    transaction(database) { note(organizationId, TO_GOOGLE, activity.id, "zajęcia: Google nie przyjął: ${e.status} ${e.message}") }
                    continue
                }
            }
            transaction(database) {
                unlink(organizationId, activity.id)
                GoogleEventLinks.insert {
                    it[GoogleEventLinks.organizationId] = organizationId
                    it[eventId] = activity.id
                    it[googleId] = saved.text("id")!!
                    it[GoogleEventLinks.activity] = true
                    it[syncedRev] = 0
                    it[etag] = saved.text("etag")
                    it[activityHash] = hash
                }
            }
        }
        val current = activities.map { it.first.id }.toSet()
        links.values.filter { it[GoogleEventLinks.eventId] !in current }.forEach { link ->
            google.delete(token, calendarId, link[GoogleEventLinks.googleId])
            transaction(database) { unlink(organizationId, link[GoogleEventLinks.eventId]) }
        }
    }

    /**
     * An extra activity's copy found in Google but not linked (an earlier connection to the same calendar): it becomes
     * the activity's copy (the next push rewrites it), or, when the activity already has one, it is to be deleted.
     * Must run in a transaction.
     */
    private fun adoptActivity(organizationId: String, activityId: String, googleId: String, item: JsonObject): String? {
        if (linkByEvent(organizationId, activityId) != null) return googleId
        GoogleEventLinks.insert {
            it[GoogleEventLinks.organizationId] = organizationId
            it[eventId] = activityId
            it[GoogleEventLinks.googleId] = googleId
            it[activity] = true
            it[syncedRev] = 0
            it[etag] = item.text("etag")
            it[activityHash] = ""
        }
        return null
    }

    // --- helpers ---

    private fun stateOf(organizationId: String, canManage: Boolean): GoogleState {
        val row = GoogleConnections.selectAll().where { GoogleConnections.organizationId eq organizationId }.singleOrNull()
            ?: return GoogleState(connected = false, canManage = canManage)
        val by = row[GoogleConnections.connectedBy]
        return GoogleState(
            connected = true,
            canManage = canManage,
            account = row[GoogleConnections.email],
            calendarName = row[GoogleConnections.calendarName],
            connectedByName = Users.selectAll().where { Users.id eq by }.singleOrNull()?.get(Users.name),
            connectedAt = row[GoogleConnections.connectedAt],
            lastSyncAt = row[GoogleConnections.lastSyncAt],
            events = GoogleEventLinks.selectAll().where {
                (GoogleEventLinks.organizationId eq organizationId) and (GoogleEventLinks.activity eq false)
            }.count().toInt(),
            problem = row[GoogleConnections.problem]?.let { p -> GoogleProblem.entries.firstOrNull { it.name == p } },
        )
    }

    /** The finished sign-in of [authId], the person's own, in the current group. */
    private fun signedIn(session: UserSession, authId: String): Pair<ResultRow, String> = transaction(database) {
        val membership = accounts.requireAction(session, Action.CALENDAR_GOOGLE_GROUP)
        val auth = GoogleAuths.selectAll().where {
            (GoogleAuths.id eq authId) and (GoogleAuths.userId eq session.userId) and (GoogleAuths.organizationId eq membership.organizationId)
        }.singleOrNull() ?: throw ApiException(HttpStatusCode.NotFound, "expired", "Logowanie wygasło. Zacznij jeszcze raz.")
        when (auth[GoogleAuths.result]) {
            null -> throw ApiException(HttpStatusCode.Conflict, "waiting", "Dokończ logowanie w Google.")
            RESULT_CANCELLED -> throw ApiException(HttpStatusCode.BadRequest, "cancelled", "Logowanie w Google anulowano.")
            RESULT_SCOPES -> throw ApiException(HttpStatusCode.BadRequest, "scopes", "Przy logowaniu w Google zaznacz wszystkie pola zgody.")
            RESULT_OK -> Unit
            else -> throw ApiException(HttpStatusCode.BadRequest, "google_error", "Google nie potwierdził logowania. Spróbuj jeszcze raz.")
        }
        auth to membership.organizationId
    }

    private fun tokenFor(auth: ResultRow): String = try {
        api!!.accessToken(vault.open(auth[GoogleAuths.token]!!))
    } catch (e: GoogleAuthException) {
        throw ApiException(HttpStatusCode.BadRequest, "google_error", "Google nie potwierdził logowania. Spróbuj jeszcze raz.")
    }

    private fun accessToken(google: GoogleApi, organizationId: String, connection: ResultRow): String {
        access[organizationId]?.takeIf { it.second > clock() }?.let { return it.first }
        val token = google.accessToken(vault.open(connection[GoogleConnections.token]))
        access[organizationId] = token to clock() + 50 * 60_000
        return token
    }

    /** A sign-in no longer used: Google forgets it, unless another group uses the same account (it would lose it too). */
    private fun releaseToken(old: ResultRow) {
        val email = old[GoogleConnections.email]
        val shared = transaction(database) { GoogleConnections.selectAll().where { GoogleConnections.email eq email }.any() }
        if (!shared) runCatching { api?.revoke(vault.open(old[GoogleConnections.token])) }
    }

    private fun problem(organizationId: String, problem: GoogleProblem, what: String) {
        transaction(database) {
            GoogleConnections.update({ GoogleConnections.organizationId eq organizationId }) { it[GoogleConnections.problem] = problem.name }
            note(organizationId, CONNECTION, null, what)
        }
        log.warn("Google calendar of {}: {}", organizationId, what)
    }

    /** Two events the same for a person: title and start (decision 3a: no duplicate on the first connection). */
    private fun twin(organizationId: String, values: EventValues): ResultRow? {
        val linked = GoogleEventLinks.selectAll().where { GoogleEventLinks.organizationId eq organizationId }.map { it[GoogleEventLinks.eventId] }.toSet()
        return CalendarEvents.selectAll().where {
            (CalendarEvents.organizationId eq organizationId) and (CalendarEvents.deleted eq false) and (CalendarEvents.pending eq false)
        }.firstOrNull { row ->
            row[CalendarEvents.id] !in linked && values(row).let {
                it.title.trim().equals(values.title.trim(), ignoreCase = true) && it.startDate == values.startDate &&
                    it.allDay == values.allDay && (it.allDay || it.startTime == values.startTime)
            }
        }
    }

    private fun eventRow(eventId: String): ResultRow? = CalendarEvents.selectAll().where { CalendarEvents.id eq eventId }.singleOrNull()

    private fun linkByGoogle(organizationId: String, googleId: String): ResultRow? =
        GoogleEventLinks.selectAll().where { (GoogleEventLinks.organizationId eq organizationId) and (GoogleEventLinks.googleId eq googleId) }.singleOrNull()

    private fun linkByEvent(organizationId: String, eventId: String): ResultRow? =
        GoogleEventLinks.selectAll().where { (GoogleEventLinks.organizationId eq organizationId) and (GoogleEventLinks.eventId eq eventId) }.singleOrNull()

    private fun link(organizationId: String, eventId: String, googleId: String, syncedRev: Long, etag: String?) {
        GoogleEventLinks.insert {
            it[GoogleEventLinks.organizationId] = organizationId
            it[GoogleEventLinks.eventId] = eventId
            it[GoogleEventLinks.googleId] = googleId
            it[activity] = false
            it[GoogleEventLinks.syncedRev] = syncedRev
            it[GoogleEventLinks.etag] = etag
        }
    }

    private fun setLink(organizationId: String, eventId: String, etag: String? = null, syncedRev: Long? = null) {
        GoogleEventLinks.update({ (GoogleEventLinks.organizationId eq organizationId) and (GoogleEventLinks.eventId eq eventId) }) {
            if (etag != null) it[GoogleEventLinks.etag] = etag
            if (syncedRev != null) it[GoogleEventLinks.syncedRev] = syncedRev
        }
    }

    private fun unlink(organizationId: String, eventId: String) {
        GoogleEventLinks.deleteWhere { (GoogleEventLinks.organizationId eq organizationId) and (GoogleEventLinks.eventId eq eventId) }
    }

    private fun values(row: ResultRow): EventValues = json.decodeFromString(row[CalendarEvents.values])

    private fun exceptions(row: ResultRow): List<OccurrenceException> = json.decodeFromString(row[CalendarEvents.exceptions])

    private fun communityName(organizationId: String): String =
        Organizations.selectAll().where { Organizations.id eq organizationId }.singleOrNull()?.get(Organizations.name).orEmpty()

    /** A line of the server's log of the synchronization. Must run in a transaction. */
    private fun note(organizationId: String, direction: String, eventId: String?, what: String, lost: String? = null) {
        GoogleSyncLog.insert {
            it[GoogleSyncLog.organizationId] = organizationId
            it[at] = clock()
            it[GoogleSyncLog.direction] = direction
            it[GoogleSyncLog.eventId] = eventId
            it[GoogleSyncLog.what] = what.take(1000)
            it[GoogleSyncLog.lost] = lost?.take(20_000)
        }
    }

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun finish(authId: String, result: String, title: String, text: String): String {
        transaction(database) { GoogleAuths.update({ GoogleAuths.id eq authId }) { it[GoogleAuths.result] = result } }
        return page(title, text, returnLink(authId, result))
    }

    private fun returnLink(authId: String, result: String) = "$returnScheme://${GoogleCalendar.RETURN_HOST}?auth=$authId&result=$result"

    /** The page in the browser after Google: opens the app at once, with a button in case it does not. */
    private fun page(title: String, text: String, link: String?): String = """<!doctype html>
<html lang="pl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>AMBiFy · $title</title>
<style>
body{margin:0;background:#121214;color:#F1ECE0;font-family:Roboto,system-ui,sans-serif}
main{max-width:480px;margin:0 auto;padding:40px 16px;display:flex;flex-direction:column;gap:18px;text-align:center}
.logo{font-size:34px;font-weight:700;letter-spacing:4px;color:#E6C65C;margin:0}
h1{font-size:22px;margin:0}
p{margin:0;font-size:15px;line-height:1.5;color:#E4DFD3}
.gold{display:inline-block;padding:16px 28px;border-radius:28px;background:linear-gradient(180deg,#F7E08A,#D4AF37 55%,#A88A2A);color:#19191C;font-size:16px;font-weight:700;text-decoration:none}
</style>
</head>
<body>
<main>
<p class="logo">AMBiFy</p>
<h1>$title</h1>
<p>$text</p>
${link?.let { """<p><a class="gold" href="$it">Wróć do AMBiFy</a></p><script>location.href="$it"</script>""" }.orEmpty()}
</main>
</body>
</html>
"""

    private val NAME_MAX = GoogleConnectRequest.NAME_MAX

    private fun notConfigured() = ApiException(HttpStatusCode.ServiceUnavailable, "not_configured", "Kalendarz Google nie jest jeszcze włączony na serwerze.")

    companion object {
        const val PUSH_EVERY = 15_000L
        const val PULL_EVERY = 5 * 60_000L
        const val AUTH_TTL = 60 * 60_000L
        const val RESULT_OK = "ok"
        const val RESULT_CANCELLED = "cancelled"
        const val RESULT_SCOPES = "scopes"
        const val RESULT_ERROR = "error"
        // google_sync_log.direction
        const val TO_GOOGLE = "do Google"
        const val FROM_GOOGLE = "z Google"
        const val CONFLICT = "konflikt"
        const val CONNECTION = "połączenie"
    }
}
