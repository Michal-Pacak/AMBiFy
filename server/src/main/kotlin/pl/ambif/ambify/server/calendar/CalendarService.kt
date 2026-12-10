package pl.ambif.ambify.server.calendar

import io.ktor.http.HttpStatusCode
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.slf4j.LoggerFactory
import pl.ambif.ambify.server.accounts.AccountService
import pl.ambif.ambify.server.accounts.ApiException
import pl.ambif.ambify.server.accounts.Membership
import pl.ambif.ambify.server.accounts.Secrets
import pl.ambif.ambify.server.accounts.UserSession
import pl.ambif.ambify.server.accounts.Users
import pl.ambif.ambify.shared.Action
import pl.ambif.ambify.shared.CalendarCategory
import pl.ambif.ambify.shared.CalendarChange
import pl.ambif.ambify.shared.CalendarChangeKind
import pl.ambif.ambify.shared.CalendarColors
import pl.ambif.ambify.shared.CalendarEvent
import pl.ambif.ambify.shared.CalendarStudent
import pl.ambif.ambify.shared.CalendarSyncRequest
import pl.ambif.ambify.shared.CalendarSyncResponse
import pl.ambif.ambify.shared.Calendars
import pl.ambif.ambify.shared.ChangeResult
import pl.ambif.ambify.shared.EventKind
import pl.ambif.ambify.shared.EventTarget
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.ExtraActivity
import pl.ambif.ambify.shared.Feature
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.Mode
import pl.ambif.ambify.shared.AttentionChange
import pl.ambif.ambify.shared.AttentionField
import pl.ambif.ambify.shared.ModuleId
import pl.ambif.ambify.shared.OccurrenceException
import pl.ambif.ambify.shared.PersonColor
import pl.ambif.ambify.shared.Recurrence
import pl.ambif.ambify.shared.Region

/** A change waiting for approval: a new event ([CalendarChangeKind.CREATE_EVENT], its row is pending) or an edit. */
@Serializable
private data class QueuedCalendar(
    val kind: CalendarChangeKind,
    val eventId: String,
    val values: EventValues? = null,
    val date: String? = null,
    val newId: String? = null,
)

/**
 * Kalendarz (0.8.0): events, categories and colours of a circle. Phones send their changes (also after being offline)
 * and get everything newer than the rev they saw ([sync]), like Lists. A repeated event is one row with its rule;
 * "Tylko to" is an exception on the row, "To i następne" ends the series and starts a new one.
 * Adding for others "po zatwierdzeniu" keeps the new event pending (only its creator and the approvers see it).
 */
class CalendarService(
    private val database: Database,
    private val accounts: AccountService,
    /** Extra activities in the circle's calendar and the students, from the Timetable. Runs in a transaction. */
    private val feed: (organizationId: String) -> Pair<List<ExtraActivity>, List<CalendarStudent>> = { emptyList<ExtraActivity>() to emptyList() },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val log = LoggerFactory.getLogger(CalendarService::class.java)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    init {
        for (action in APPROVABLE) {
            accounts.approvalHandlers[action] = { organizationId, requesterId, payload ->
                val queued = json.decodeFromString<QueuedCalendar>(payload)
                val row = eventRow(organizationId, queued.eventId)
                if (row != null && !row[CalendarEvents.deleted]) {
                    if (queued.kind == CalendarChangeKind.CREATE_EVENT) {
                        val rev = nextRev(organizationId)
                        CalendarEvents.update({ CalendarEvents.id eq queued.eventId }) { it[pending] = false; it[CalendarEvents.rev] = rev }
                    } else {
                        edit(organizationId, requesterId, row, queued.kind, queued.values!!, queued.date, queued.newId)
                    }
                }
            }
            accounts.requestDescribers[action] = { organizationId, payload ->
                val queued = json.decodeFromString<QueuedCalendar>(payload)
                val row = eventRow(organizationId, queued.eventId)
                val values = queued.values ?: row?.let { values(it) }
                values?.let {
                    val before = row?.let { r -> before(r, queued) }
                    val change = when (queued.kind) {
                        CalendarChangeKind.CREATE_EVENT -> AttentionChange.NEW
                        CalendarChangeKind.DELETE_EVENT, CalendarChangeKind.DELETE_OCCURRENCE, CalendarChangeKind.DELETE_FROM -> AttentionChange.DELETE
                        else -> AttentionChange.EDIT
                    }
                    pl.ambif.ambify.server.accounts.RequestDescription(
                        // Plansza 16b: the badge says what it is; the title is the event's own ("Wyjazd do babci").
                        title = before?.title ?: it.title,
                        detail = describe(organizationId, before ?: it),
                        // "Pokaż ›" goes to where the event is now (before the change), else the phone finds nothing there.
                        link = pl.ambif.ambify.shared.AttentionLink(ModuleId.CALENDAR, eventId = queued.eventId, date = queued.date ?: before?.startDate ?: it.startDate),
                        change = change,
                        fields = if (change == AttentionChange.EDIT && before != null) changes(organizationId, before, it) else emptyList(),
                    )
                }
            }
            accounts.partialApprovers[action] = { organizationId, payload, accepted ->
                val queued = json.decodeFromString<QueuedCalendar>(payload)
                val row = eventRow(organizationId, queued.eventId)
                val after = queued.values
                val before = row?.let { before(it, queued) }
                if (after == null || before == null || queued.kind !in EDITS) {
                    throw pl.ambif.ambify.server.accounts.ApiException(io.ktor.http.HttpStatusCode.BadRequest, "not_partial", "Tej prośby nie da się przyjąć w części.")
                }
                val fields = changes(organizationId, before, after)
                var merged: EventValues = after
                fields.filter { it.key !in accepted }.forEach { field -> merged = keep(field.key, before, merged) }
                pl.ambif.ambify.server.accounts.PartialApproval(
                    payload = json.encodeToString(queued.copy(values = merged)),
                    taken = fields.filter { it.key in accepted }.map { it.label.lowercase() },
                    left = fields.filter { it.key !in accepted }.map { it.label.lowercase() },
                    title = before.title,
                )
            }
            accounts.rejectionHandlers[action] = { organizationId, _, payload ->
                val queued = json.decodeFromString<QueuedCalendar>(payload)
                // A new event nobody approved goes away; a refused edit just leaves the event as it was.
                val row = eventRow(organizationId, queued.eventId)
                if (queued.kind == CalendarChangeKind.CREATE_EVENT && row != null && row[CalendarEvents.pending]) {
                    val rev = nextRev(organizationId)
                    CalendarEvents.update({ CalendarEvents.id eq queued.eventId }) { it[deleted] = true; it[CalendarEvents.rev] = rev }
                }
            }
        }
    }

    // --- synchronization ---

    fun sync(session: UserSession, request: CalendarSyncRequest): CalendarSyncResponse {
        accounts.requireModule(session, ModuleId.CALENDAR)
        transaction(database) { seedCategories(accounts.membership(session).organizationId) }
        val results = request.changes.take(MAX_CHANGES).map { apply(session, it) }
        return transaction(database) {
            val membership = accounts.membership(session)
            val organizationId = membership.organizationId
            val rev = currentRev(organizationId)
            // A phone that knows a newer rev than the server (the database was restored) gets everything again.
            val since = if (request.since > rev) 0 else request.since
            val names = names(organizationId)
            val viewer = Viewer(membership)
            val rows = CalendarEvents.selectAll().where { CalendarEvents.organizationId eq organizationId }.toList()
            val visible = rows.filter { !it[CalendarEvents.deleted] && viewer.sees(it) }
            val visibleIds = visible.map { it[CalendarEvents.id] }.toSet()
            val events = rows.filter { it[CalendarEvents.rev] > since }.map { row ->
                if (row[CalendarEvents.id] in visibleIds) toEvent(row, names) else gone(row)
            }
            val (activities, students) = feed(organizationId)
            CalendarSyncResponse(
                rev = rev,
                results = results,
                events = events,
                eventIds = visibleIds.toList(),
                categories = CalendarCategories.selectAll()
                    .where { (CalendarCategories.organizationId eq organizationId) and (CalendarCategories.rev greater since) }
                    .map { toCategory(it) },
                colors = CalendarPersonColors.selectAll()
                    .where { (CalendarPersonColors.organizationId eq organizationId) and (CalendarPersonColors.rev greater since) }
                    .map { PersonColor(it[CalendarPersonColors.userId], it[CalendarPersonColors.color], it[CalendarPersonColors.rev]) },
                activities = activities,
                students = students,
                region = settings(organizationId)?.get(CalendarSettings.region)?.let { name -> Region.entries.firstOrNull { it.name == name } },
            )
        }
    }

    /** One change in its own transaction; a change already done (sent again) gets its first answer back. */
    private fun apply(session: UserSession, change: CalendarChange): ChangeResult {
        transaction(database) {
            CalendarChangesDone.selectAll().where { (CalendarChangesDone.id eq change.id) and (CalendarChangesDone.userId eq session.userId) }.singleOrNull()
        }?.let { return ChangeResult(change.id, it[CalendarChangesDone.ok], it[CalendarChangesDone.message], it[CalendarChangesDone.queued]) }
        val result = try {
            transaction(database) { applyNow(accounts.membership(session), change) }
        } catch (e: ApiException) {
            ChangeResult(change.id, ok = false, message = e.message)
        } catch (e: Exception) {
            log.error("Calendar change ${change.kind} failed", e)
            ChangeResult(change.id, ok = false, message = "Nie udało się zapisać tej zmiany.")
        }
        transaction(database) {
            CalendarChangesDone.insert {
                it[id] = change.id
                it[userId] = session.userId
                it[ok] = result.ok
                it[message] = result.message
                it[queued] = result.queued
                it[createdAt] = clock()
            }
        }
        return result
    }

    private fun applyNow(membership: Membership, change: CalendarChange): ChangeResult {
        val organizationId = membership.organizationId
        val me = membership.user[Users.id]
        val done = ChangeResult(change.id, ok = true)
        when (change.kind) {
            CalendarChangeKind.CREATE_EVENT -> {
                val eventId = change.eventId ?: throw invalid()
                if (eventRow(organizationId, eventId) != null) return done
                val values = validValues(membership, change.values ?: throw invalid())
                val (action, mode) = needed(membership, values, me)
                val rev = nextRev(organizationId)
                val requestId = if (mode == Mode.APPROVAL) {
                    accounts.queueRequest(membership, action, json.encodeToString(QueuedCalendar(change.kind, eventId)), summary(membership, values)).requestId
                } else null
                CalendarEvents.insert {
                    it[id] = eventId
                    it[CalendarEvents.organizationId] = organizationId
                    it[kind] = values.kind.name
                    it[CalendarEvents.values] = json.encodeToString(values)
                    it[exceptions] = "[]"
                    it[createdBy] = me
                    it[createdAt] = change.madeAt.coerceAtMost(clock())
                    it[pending] = requestId != null
                    it[CalendarEvents.requestId] = requestId
                    it[deleted] = false
                    it[CalendarEvents.rev] = rev
                }
                if (requestId != null) return ChangeResult(change.id, ok = true, message = WAITS_FOR_APPROVAL, queued = true)
            }
            CalendarChangeKind.EDIT_EVENT, CalendarChangeKind.EDIT_OCCURRENCE, CalendarChangeKind.EDIT_FROM -> {
                val row = editable(membership, change.eventId)
                val old = values(row)
                val values = validValues(membership, change.values ?: throw invalid()).copy(kind = old.kind)
                if (change.kind != CalendarChangeKind.EDIT_EVENT) date(change.date)
                if (change.kind == CalendarChangeKind.EDIT_FROM && change.newId == null) throw invalid()
                val samePeople = values.forAll == old.forAll && values.forWho.toSet() == old.forWho.toSet() &&
                    othersReminded(values, me) == othersReminded(old, me)
                val (action, mode) = if (samePeople) Action.CALENDAR_ADD_SELF to Mode.ALLOWED else needed(membership, values, me)
                // The creator's own event still waiting for approval changes at once and keeps waiting.
                if (mode == Mode.APPROVAL && !row[CalendarEvents.pending]) {
                    val queued = QueuedCalendar(change.kind, row[CalendarEvents.id], values, change.date, change.newId)
                    accounts.queueRequest(membership, action, json.encodeToString(queued), "Zmiana: " + summary(membership, values))
                    return ChangeResult(change.id, ok = true, message = WAITS_FOR_APPROVAL, queued = true)
                }
                edit(organizationId, me, row, change.kind, values, change.date, change.newId)
            }
            CalendarChangeKind.DELETE_EVENT, CalendarChangeKind.DELETE_OCCURRENCE, CalendarChangeKind.DELETE_FROM -> {
                val row = editable(membership, change.eventId, allowDeleted = true)
                if (!row[CalendarEvents.deleted]) delete(organizationId, me, row, change.kind, change.date)
            }
            CalendarChangeKind.SAVE_CATEGORY -> saveCategory(membership, change.category ?: throw invalid())
            CalendarChangeKind.DELETE_CATEGORY -> deleteCategory(membership, change.category?.id ?: throw invalid())
            CalendarChangeKind.SET_PERSON_COLOR -> {
                require(membership, Action.CALENDAR_CATEGORIES)
                val color = change.color ?: throw invalid()
                if (color.color !in 0 until CalendarColors.COUNT) throw invalid()
                if (color.userId !in memberIds(organizationId)) throw noMember()
                val rev = nextRev(organizationId)
                val exists = CalendarPersonColors.selectAll()
                    .where { (CalendarPersonColors.organizationId eq organizationId) and (CalendarPersonColors.userId eq color.userId) }.any()
                if (exists) {
                    CalendarPersonColors.update({ (CalendarPersonColors.organizationId eq organizationId) and (CalendarPersonColors.userId eq color.userId) }) {
                        it[CalendarPersonColors.color] = color.color
                        it[CalendarPersonColors.rev] = rev
                    }
                } else {
                    CalendarPersonColors.insert {
                        it[CalendarPersonColors.organizationId] = organizationId
                        it[userId] = color.userId
                        it[CalendarPersonColors.color] = color.color
                        it[CalendarPersonColors.rev] = rev
                    }
                }
            }
            CalendarChangeKind.SET_REGION -> {
                require(membership, Action.CALENDAR_SCHOOL_DAYS)
                val rev = nextRev(organizationId)
                if (settings(organizationId) != null) {
                    CalendarSettings.update({ CalendarSettings.organizationId eq organizationId }) {
                        it[region] = change.region?.name
                        it[CalendarSettings.rev] = rev
                    }
                } else {
                    CalendarSettings.insert {
                        it[CalendarSettings.organizationId] = organizationId
                        it[region] = change.region?.name
                        it[acceptOthers] = "OFF"
                        it[CalendarSettings.rev] = rev
                    }
                }
            }
        }
        return done
    }

    // --- events ---

    /** Changes an event as [me] (also later, when an approver approves it). Must run in a transaction. */
    private fun edit(organizationId: String, me: String, row: ResultRow, kind: CalendarChangeKind, values: EventValues, date: String?, newId: String?) {
        val old = values(row)
        val exceptions = exceptions(row)
        val start = LocalDate.parse(old.startDate)
        val rev = nextRev(organizationId)
        val eventId = row[CalendarEvents.id]
        when {
            kind == CalendarChangeKind.EDIT_OCCURRENCE -> {
                val single = values.copy(recurrence = Recurrence(), kind = old.kind)
                update(eventId, me, rev, exceptions = exceptions.filter { it.date != date } + OccurrenceException(date!!, values = single))
            }
            kind == CalendarChangeKind.EDIT_FROM && date(date).isAfter(start) -> {
                update(
                    eventId, me, rev,
                    values = old.copy(recurrence = Calendars.endBefore(old.recurrence, date(date))),
                    exceptions = exceptions.filter { LocalDate.parse(it.date).isBefore(date(date)) },
                )
                if (eventRow(organizationId, newId!!) == null) {
                    CalendarEvents.insert {
                        it[id] = newId
                        it[CalendarEvents.organizationId] = organizationId
                        it[CalendarEvents.kind] = old.kind.name
                        it[CalendarEvents.values] = json.encodeToString(values)
                        it[CalendarEvents.exceptions] = "[]"
                        it[createdBy] = me
                        it[createdAt] = clock()
                        it[pending] = row[CalendarEvents.pending]
                        it[deleted] = false
                        it[CalendarEvents.rev] = rev
                    }
                }
            }
            // The whole event (also "To i następne" from its first date).
            else -> update(eventId, me, rev, values = values)
        }
    }

    private fun delete(organizationId: String, me: String, row: ResultRow, kind: CalendarChangeKind, date: String?) {
        val old = values(row)
        val eventId = row[CalendarEvents.id]
        val start = LocalDate.parse(old.startDate)
        when {
            kind == CalendarChangeKind.DELETE_OCCURRENCE -> {
                val day = date(date).toString()
                val exceptions = exceptions(row).filter { it.date != day } + OccurrenceException(day, cancelled = true)
                update(eventId, me, nextRev(organizationId), exceptions = exceptions)
            }
            kind == CalendarChangeKind.DELETE_FROM && date(date).isAfter(start) -> update(
                eventId, me, nextRev(organizationId),
                values = old.copy(recurrence = Calendars.endBefore(old.recurrence, date(date))),
                exceptions = exceptions(row).filter { LocalDate.parse(it.date).isBefore(date(date)) },
            )
            else -> {
                val rev = nextRev(organizationId)
                CalendarEvents.update({ CalendarEvents.id eq eventId }) {
                    it[deleted] = true
                    it[changedBy] = me
                    it[changedAt] = clock()
                    it[CalendarEvents.rev] = rev
                }
            }
        }
    }

    private fun update(eventId: String, me: String, rev: Long, values: EventValues? = null, exceptions: List<OccurrenceException>? = null) {
        CalendarEvents.update({ CalendarEvents.id eq eventId }) {
            if (values != null) it[CalendarEvents.values] = json.encodeToString(values)
            if (exceptions != null) it[CalendarEvents.exceptions] = json.encodeToString(exceptions.sortedBy { e -> e.date })
            it[changedBy] = me
            it[changedAt] = clock()
            it[CalendarEvents.rev] = rev
        }
    }

    /** Which "Dodawanie wydarzeń" the event needs: for everyone, for others, or only for oneself. */
    private fun addAction(values: EventValues, me: String): Action = when {
        values.kind == EventKind.SCHOOL_DAY_OFF -> Action.CALENDAR_SCHOOL_DAYS
        values.forAll -> Action.CALENDAR_ADD_ALL
        values.forWho.any { it.userId != me } -> Action.CALENDAR_ADD_OTHERS
        else -> Action.CALENDAR_ADD_SELF
    }

    /**
     * What saving [values] needs: the adding action and, for reminders of other people, "Przypomnienia dla innych".
     * Refused when one is not allowed; else the first one "po zatwierdzeniu" (the whole event waits for it), or at once.
     */
    private fun needed(membership: Membership, values: EventValues, me: String): Pair<Action, Mode> {
        val actions = listOfNotNull(addAction(values, me), Action.CALENDAR_REMIND_OTHERS.takeIf { othersReminded(values, me) })
        val modes = actions.associateWith { accounts.can(membership, it) }
        modes.entries.firstOrNull { it.value == Mode.DENIED }?.let { throw forbidden(it.key) }
        return modes.entries.firstOrNull { it.value == Mode.APPROVAL }?.toPair() ?: (actions.first() to Mode.ALLOWED)
    }

    private fun othersReminded(values: EventValues, me: String) = values.reminders.any { it.memberId != me }

    /** The event to change: one the person sees, their own or (with "Edycja i usuwanie cudzych") someone else's. */
    private fun editable(membership: Membership, eventId: String?, allowDeleted: Boolean = false): ResultRow {
        val row = eventRow(membership.organizationId, eventId ?: throw invalid()) ?: throw notFound()
        if (row[CalendarEvents.deleted]) {
            if (allowDeleted) return row
            throw ApiException(HttpStatusCode.Gone, "deleted", "Ktoś usunął to wydarzenie.")
        }
        if (!Viewer(membership).sees(row)) throw notFound()
        val own = row[CalendarEvents.createdBy] == membership.user[Users.id]
        if (!own && accounts.can(membership, Action.CALENDAR_EDIT_OTHERS) != Mode.ALLOWED) {
            throw ApiException(HttpStatusCode.Forbidden, "forbidden", "Nie możesz edytować tego wydarzenia. Skontaktuj się z Ownerem grupy.")
        }
        return row
    }

    /** Checks and cleans what the person typed. Must run in a transaction. */
    private fun validValues(membership: Membership, values: EventValues): EventValues {
        val organizationId = membership.organizationId
        val me = membership.user[Users.id]
        val clean = values.copy(
            title = values.title.trim(),
            place = values.place?.trim()?.takeIf { it.isNotEmpty() },
            description = values.description?.trim()?.takeIf { it.isNotEmpty() },
            startTime = values.startTime.takeUnless { values.allDay },
            endTime = values.endTime.takeUnless { values.allDay },
        )
        Calendars.refusal(clean)?.let { throw ApiException(HttpStatusCode.BadRequest, "invalid_event", it) }
        if (clean.recurrence.frequency != Frequency.NONE && clean.recurrence.endDate != null &&
            runCatching { LocalDate.parse(clean.recurrence.endDate) }.getOrNull() == null
        ) throw invalid()
        val members = memberIds(organizationId)
        val roles = membership.roles.map { it.id }.toSet()
        fun valid(targets: List<EventTarget>) = targets.distinct().onEach { target ->
            val ok = (target.userId != null && target.roleId == null && target.userId in members) ||
                (target.roleId != null && target.userId == null && target.roleId in roles)
            if (!ok) throw noMember()
        }
        val category = clean.categoryId?.takeIf { id ->
            CalendarCategories.selectAll()
                .where { (CalendarCategories.id eq id) and (CalendarCategories.organizationId eq organizationId) and (CalendarCategories.deleted eq false) }
                .any()
        }
        if (clean.reminders.isNotEmpty()) {
            if (Feature.CALENDAR_REMINDERS !in accounts.communityFeatures(organizationId, me)) {
                throw ApiException(HttpStatusCode.Forbidden, "premium", "Przypomnienia w Kalendarzu są w Premium.")
            }
            if (clean.reminders.any { it.memberId !in members || it.minutesBefore !in 0..MAX_REMINDER_MINUTES }) throw invalid()
        }
        return if (clean.kind == EventKind.SCHOOL_DAY_OFF) {
            // A day off at school is for the whole circle, all day, without people or reminders.
            clean.copy(allDay = true, startTime = null, endTime = null, forAll = true, forWho = emptyList(), viewers = emptyList(),
                reminders = emptyList(), categoryId = null)
        } else {
            clean.copy(forWho = if (clean.forAll) emptyList() else valid(clean.forWho), viewers = valid(clean.viewers), categoryId = category)
        }
    }

    // --- categories ---

    /** The starting categories, once per circle (also a circle that deleted them all keeps none). */
    private fun seedCategories(organizationId: String) {
        if (CalendarCategories.selectAll().where { CalendarCategories.organizationId eq organizationId }.any()) return
        val rev = nextRev(organizationId)
        Calendars.STARTING_CATEGORIES.forEachIndexed { index, (name, color) ->
            CalendarCategories.insert {
                it[id] = Secrets.id()
                it[CalendarCategories.organizationId] = organizationId
                it[CalendarCategories.name] = name
                it[CalendarCategories.color] = color
                it[position] = index
                it[deleted] = false
                it[CalendarCategories.rev] = rev
            }
        }
    }

    private fun saveCategory(membership: Membership, category: CalendarCategory) {
        require(membership, Action.CALENDAR_CATEGORIES)
        val organizationId = membership.organizationId
        val name = category.name.trim()
        if (name.isEmpty() || name.length > Calendars.MAX_CATEGORY_NAME) {
            throw ApiException(HttpStatusCode.BadRequest, "invalid_name", "Nazwa kategorii: wpisz od 1 do ${Calendars.MAX_CATEGORY_NAME} znaków.")
        }
        if (category.color !in 0 until CalendarColors.COUNT) throw invalid()
        val alive = CalendarCategories.selectAll()
            .where { (CalendarCategories.organizationId eq organizationId) and (CalendarCategories.deleted eq false) }.toList()
        val existing = alive.firstOrNull { it[CalendarCategories.id] == category.id }
        if (alive.any { it[CalendarCategories.id] != category.id && it[CalendarCategories.name].equals(name, ignoreCase = true) }) {
            throw ApiException(HttpStatusCode.Conflict, "duplicate", "Kategoria „$name” już jest.")
        }
        // Michał 07.12: every category has its own colour.
        // (A new one over the limit hears about the limit first.)
        val overLimit = existing == null && alive.size >= Calendars.MAX_CATEGORIES
        if (!overLimit) alive.firstOrNull { it[CalendarCategories.id] != category.id && it[CalendarCategories.color] == category.color }?.let { other ->
            throw ApiException(HttpStatusCode.Conflict, "color_taken", "Ten kolor ma już kategoria „${other[CalendarCategories.name]}”.")
        }
        val rev = nextRev(organizationId)
        if (existing != null) {
            CalendarCategories.update({ CalendarCategories.id eq category.id }) {
                it[CalendarCategories.name] = name
                it[color] = category.color
                it[CalendarCategories.rev] = rev
            }
        } else {
            if (alive.size >= Calendars.MAX_CATEGORIES) {
                throw ApiException(HttpStatusCode.Conflict, "limit", "Grupa może mieć najwyżej ${Calendars.MAX_CATEGORIES} kategorii.")
            }
            if (CalendarCategories.selectAll().where { CalendarCategories.id eq category.id }.any()) throw invalid()
            CalendarCategories.insert {
                it[id] = category.id
                it[CalendarCategories.organizationId] = organizationId
                it[CalendarCategories.name] = name
                it[color] = category.color
                it[position] = (alive.maxOfOrNull { row -> row[CalendarCategories.position] } ?: -1) + 1
                it[deleted] = false
                it[CalendarCategories.rev] = rev
            }
        }
    }

    /** The events of a deleted category go on "Bez kategorii" (the phone warns how many first). */
    private fun deleteCategory(membership: Membership, categoryId: String) {
        require(membership, Action.CALENDAR_CATEGORIES)
        val organizationId = membership.organizationId
        val row = CalendarCategories.selectAll()
            .where { (CalendarCategories.id eq categoryId) and (CalendarCategories.organizationId eq organizationId) }
            .singleOrNull() ?: throw notFound()
        if (row[CalendarCategories.deleted]) return
        val rev = nextRev(organizationId)
        CalendarCategories.update({ CalendarCategories.id eq categoryId }) { it[deleted] = true; it[CalendarCategories.rev] = rev }
        CalendarEvents.selectAll().where { CalendarEvents.organizationId eq organizationId }.forEach { event ->
            val values = values(event)
            val exceptions = exceptions(event)
            val touched = values.categoryId == categoryId || exceptions.any { it.values?.categoryId == categoryId }
            if (touched) {
                CalendarEvents.update({ CalendarEvents.id eq event[CalendarEvents.id] }) {
                    it[CalendarEvents.values] = json.encodeToString(values.withoutCategory(categoryId))
                    it[CalendarEvents.exceptions] = json.encodeToString(exceptions.map { e -> e.copy(values = e.values?.withoutCategory(categoryId)) })
                    it[CalendarEvents.rev] = rev
                }
            }
        }
    }

    private fun EventValues.withoutCategory(categoryId: String) = if (this.categoryId == categoryId) copy(categoryId = null) else this

    // --- who sees what ---

    /** What one member sees: their own events, the ones for them, the circle's (if their role may browse) or shown to them. */
    private inner class Viewer(membership: Membership) {
        private val me = membership.user[Users.id]
        private val roleId = membership.role.id
        private val browses = accounts.can(membership, Action.CALENDAR_VIEW) == Mode.ALLOWED
        // Those who may approve see events waiting for approval.
        private val approves = APPROVABLE.any { accounts.can(membership, it) == Mode.ALLOWED }

        private fun EventTarget.isMe() = userId == me || (roleId != null && roleId == this@Viewer.roleId)

        fun sees(row: ResultRow): Boolean {
            val values = values(row)
            val own = row[CalendarEvents.createdBy] == me
            if (row[CalendarEvents.pending]) return own || approves
            val forMe = values.forAll || values.forWho.any { it.isMe() }
            return own || forMe || if (values.viewers.isEmpty()) browses else values.viewers.any { it.isMe() }
        }
    }

    // --- rows ---

    private fun eventRow(organizationId: String, eventId: String): ResultRow? =
        CalendarEvents.selectAll().where { (CalendarEvents.id eq eventId) and (CalendarEvents.organizationId eq organizationId) }.singleOrNull()

    private fun settings(organizationId: String): ResultRow? =
        CalendarSettings.selectAll().where { CalendarSettings.organizationId eq organizationId }.singleOrNull()

    private fun values(row: ResultRow): EventValues = json.decodeFromString(row[CalendarEvents.values])

    private fun exceptions(row: ResultRow): List<OccurrenceException> = json.decodeFromString(row[CalendarEvents.exceptions])

    private fun names(organizationId: String): Map<String, String> =
        accounts.membersOf(organizationId).associate { it[Users.id] to it[Users.name] }

    private fun memberIds(organizationId: String): Set<String> = accounts.membersOf(organizationId).map { it[Users.id] }.toSet()

    private fun toEvent(row: ResultRow, names: Map<String, String>) = CalendarEvent(
        id = row[CalendarEvents.id],
        values = values(row),
        exceptions = exceptions(row),
        createdBy = row[CalendarEvents.createdBy],
        createdByName = names[row[CalendarEvents.createdBy]].orEmpty(),
        createdAt = row[CalendarEvents.createdAt],
        changedBy = row[CalendarEvents.changedBy],
        changedAt = row[CalendarEvents.changedAt],
        pending = row[CalendarEvents.pending],
        rev = row[CalendarEvents.rev],
        sourceCircle = row[CalendarEvents.sourceOrganizationId],
    )

    /** A deleted event, or one the person may not see (any more): only its id, so the phone forgets it. */
    private fun gone(row: ResultRow) = CalendarEvent(
        id = row[CalendarEvents.id],
        values = EventValues(title = "", startDate = "1970-01-01", endDate = "1970-01-01"),
        createdBy = "",
        createdAt = 0,
        deleted = true,
        rev = row[CalendarEvents.rev],
    )

    private fun toCategory(row: ResultRow) = CalendarCategory(
        id = row[CalendarCategories.id],
        name = row[CalendarCategories.name],
        color = row[CalendarCategories.color],
        position = row[CalendarCategories.position],
        deleted = row[CalendarCategories.deleted],
        rev = row[CalendarCategories.rev],
    )

    /** The values a change starts from: the event, or for "Tylko to" / "To i następne" its occurrence on [QueuedCalendar.date]. */
    private fun before(row: ResultRow, queued: QueuedCalendar): EventValues {
        val base = values(row)
        val date = queued.date ?: return base
        exceptions(row).firstOrNull { it.date == date }?.values?.let { return it }
        val start = LocalDate.parse(base.startDate)
        val shift = java.time.temporal.ChronoUnit.DAYS.between(start, LocalDate.parse(date))
        return base.copy(startDate = date, endDate = LocalDate.parse(base.endDate).plusDays(shift).toString())
    }

    /** Plansza 16b: only the fields that change, in words — "Termin: Sob 12 – Pn 14 gru → Nd 13 – Wt 15 gru". */
    private fun changes(organizationId: String, before: EventValues, after: EventValues): List<AttentionField> {
        val names = names(organizationId)
        val categories = CalendarCategories.selectAll().where { CalendarCategories.organizationId eq organizationId }.associate { it[CalendarCategories.id] to it[CalendarCategories.name] }
        fun who(v: EventValues) = if (v.forAll) "wszyscy" else v.forWho.mapNotNull { t -> t.userId?.let { names[it] } }.joinToString(", ").ifEmpty { "wybrane role" }
        fun viewers(v: EventValues) = v.viewers.mapNotNull { t -> t.userId?.let { names[it] } }.joinToString(", ").ifEmpty { "jak „Dla kogo”" }
        fun repeats(v: EventValues) = if (v.recurrence.frequency == Frequency.NONE) "nie powtarza się" else "powtarza się"
        val all = listOf(
            AttentionField(TITLE, "Tytuł", before.title, after.title),
            AttentionField(TERM, "Termin", term(before), term(after)),
            AttentionField(PLACE, "Miejsce", before.place.orEmpty().ifBlank { "—" }, after.place.orEmpty().ifBlank { "—" }),
            AttentionField(DESCRIPTION, "Opis", before.description.orEmpty().ifBlank { "—" }, after.description.orEmpty().ifBlank { "—" }),
            AttentionField(CATEGORY, "Kategoria", before.categoryId?.let { categories[it] } ?: "bez kategorii", after.categoryId?.let { categories[it] } ?: "bez kategorii"),
            AttentionField(FOR_WHO, "Dla kogo", who(before), who(after)),
            AttentionField(VIEWERS, "Kto widzi", viewers(before), viewers(after)),
            AttentionField(RECURRENCE, "Powtarzanie", repeats(before), repeats(after)),
        )
        // A field changes when its values differ, even if the words happen to be the same (e.g. another rule).
        val differs = mapOf(
            TITLE to (before.title != after.title),
            TERM to (before.startDate != after.startDate || before.endDate != after.endDate || before.startTime != after.startTime || before.endTime != after.endTime || before.allDay != after.allDay),
            PLACE to (before.place.orEmpty() != after.place.orEmpty()),
            DESCRIPTION to (before.description.orEmpty() != after.description.orEmpty()),
            CATEGORY to (before.categoryId != after.categoryId),
            FOR_WHO to (before.forAll != after.forAll || before.forWho != after.forWho),
            VIEWERS to (before.viewers != after.viewers),
            RECURRENCE to (before.recurrence != after.recurrence),
        )
        return all.filter { differs[it.key] == true }
    }

    /** [after] with the field [key] put back as in [before] (a change not approved, plansza 16b 4b). */
    private fun keep(key: String, before: EventValues, after: EventValues): EventValues = when (key) {
        TITLE -> after.copy(title = before.title)
        TERM -> after.copy(startDate = before.startDate, endDate = before.endDate, startTime = before.startTime, endTime = before.endTime, allDay = before.allDay)
        PLACE -> after.copy(place = before.place)
        DESCRIPTION -> after.copy(description = before.description)
        CATEGORY -> after.copy(categoryId = before.categoryId)
        FOR_WHO -> after.copy(forAll = before.forAll, forWho = before.forWho)
        VIEWERS -> after.copy(viewers = before.viewers)
        RECURRENCE -> after.copy(recurrence = before.recurrence)
        else -> after
    }

    /** "Sob 12 – Pn 14 gru", "Wt 8 gru, 17:00–18:00". */
    private fun term(v: EventValues): String {
        val days = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "Sb", "Nd")
        val months = listOf("sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paź", "lis", "gru")
        fun day(d: LocalDate) = "${days[d.dayOfWeek.value - 1]} ${d.dayOfMonth}"
        val start = LocalDate.parse(v.startDate)
        val end = LocalDate.parse(v.endDate)
        val dates = if (end == start) "${day(start)} ${months[start.monthValue - 1]}"
        else if (end.monthValue == start.monthValue) "${day(start)} – ${day(end)} ${months[end.monthValue - 1]}"
        else "${day(start)} ${months[start.monthValue - 1]} – ${day(end)} ${months[end.monthValue - 1]}"
        return if (v.allDay) dates else "$dates, ${v.startTime}–${v.endTime}"
    }

    /** "sob. 12.12 · 15:00–18:00 · dla: Kuba, Zosia" (plansza 16). */
    private fun describe(organizationId: String, values: EventValues): String {
        val names = names(organizationId)
        val start = LocalDate.parse(values.startDate)
        val end = LocalDate.parse(values.endDate)
        val days = listOf("pon.", "wt.", "śr.", "czw.", "pt.", "sob.", "ndz.")
        val day = "${days[start.dayOfWeek.value - 1]} ${start.dayOfMonth}.%02d".format(start.monthValue) +
            if (end != start) "–${end.dayOfMonth}.%02d".format(end.monthValue) else ""
        val time = if (values.allDay) "cały dzień" else "${values.startTime}–${values.endTime}"
        val who = if (values.forAll) "wszyscy" else values.forWho.mapNotNull { t -> t.userId?.let { names[it] } }.joinToString(", ").ifEmpty { "wybrane role" }
        return "$day · $time · dla: $who"
    }

    /** In words, for the approvers: "„Urodziny Janka” · 5.12.2026 15:00–18:00 · dla: Kuba, Zosia". */
    private fun summary(membership: Membership, values: EventValues): String {
        val names = names(membership.organizationId)
        val roles = membership.roles.associate { it.id to it.name }
        val start = LocalDate.parse(values.startDate)
        val day = "${start.dayOfMonth}.${start.monthValue}.${start.year}"
        val time = if (values.allDay) "cały dzień" else "${values.startTime}–${values.endTime}"
        val who = if (values.forAll) "wszystkich" else values.forWho.joinToString(", ") { target ->
            target.userId?.let { names[it] } ?: roles[target.roleId].orEmpty()
        }
        val repeats = if (values.recurrence.frequency != Frequency.NONE) " · powtarza się" else ""
        return "„${values.title}” · $day $time · dla: $who$repeats"
    }

    private fun currentRev(organizationId: String): Long =
        CalendarRevs.selectAll().where { CalendarRevs.organizationId eq organizationId }.singleOrNull()?.get(CalendarRevs.rev) ?: 0

    /** The circle's next change number. Must run in a transaction. */
    private fun nextRev(organizationId: String): Long {
        val next = currentRev(organizationId) + 1
        if (next == 1L) {
            CalendarRevs.insert { it[CalendarRevs.organizationId] = organizationId; it[rev] = next }
        } else {
            CalendarRevs.update({ CalendarRevs.organizationId eq organizationId }) { it[rev] = next }
        }
        return next
    }

    /** Calendar settings and categories are done at once or not at all. */
    private fun require(membership: Membership, action: Action) {
        if (accounts.can(membership, action) != Mode.ALLOWED) throw forbidden(action)
    }

    private fun date(text: String?): LocalDate = text?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: throw invalid()

    private fun forbidden(action: Action) = ApiException(
        HttpStatusCode.Forbidden, "forbidden",
        "Twoja rola nie może: ${action.label.lowercase()}${action.scope.takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty()}.",
    )

    private fun invalid() = ApiException(HttpStatusCode.BadRequest, "invalid_request", "Nieprawidłowe dane.")

    private fun noMember() = ApiException(HttpStatusCode.BadRequest, "no_member", "Tej osoby albo roli nie ma w grupie.")

    private fun notFound() = ApiException(HttpStatusCode.NotFound, "not_found", "Nie znaleziono tego wydarzenia.")

    companion object {
        /** At most this many changes per request; the phone sends the rest in the next one. */
        const val MAX_CHANGES = 200
        /** Actions of the Calendar that may wait for an approval. */
        private val EDITS = setOf(CalendarChangeKind.EDIT_EVENT, CalendarChangeKind.EDIT_OCCURRENCE, CalendarChangeKind.EDIT_FROM)
        // Keys of AttentionField (plansza 16b): what can be approved on its own.
        const val TITLE = "title"
        const val TERM = "term"
        const val PLACE = "place"
        const val DESCRIPTION = "description"
        const val CATEGORY = "category"
        const val FOR_WHO = "forWho"
        const val VIEWERS = "viewers"
        const val RECURRENCE = "recurrence"
        private val APPROVABLE = listOf(Action.CALENDAR_ADD_OTHERS, Action.CALENDAR_ADD_ALL, Action.CALENDAR_REMIND_OTHERS)
        const val MAX_REMINDER_MINUTES = pl.ambif.ambify.shared.Reminder.MAX_MINUTES
        const val WAITS_FOR_APPROVAL = "Wysłane do zatwierdzenia. Inni zobaczą je, gdy zatwierdzi je Admin albo Owner."
    }
}
