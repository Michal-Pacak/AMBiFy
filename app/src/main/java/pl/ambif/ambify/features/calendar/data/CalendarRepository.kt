package pl.ambif.ambify.features.calendar.data

import pl.ambif.ambify.core.words.G
import android.content.Context
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import pl.ambif.ambify.core.network.ServerApi
import pl.ambif.ambify.core.network.ServerError
import pl.ambif.ambify.features.lists.data.ListPeople
import pl.ambif.ambify.features.lists.data.SyncStatus
import pl.ambif.ambify.shared.CalendarChange
import pl.ambif.ambify.shared.CalendarChangeKind
import pl.ambif.ambify.shared.CalendarSyncRequest
import pl.ambif.ambify.shared.CalendarSyncResponse

/** Something to tell the person after a sync: a refused change (taken back) or one waiting for approval. */
data class CalendarNotice(val kind: Kind, val title: String, val text: String = "", val eventId: String? = null, val by: String? = null) {
    /** REJECTED: a new event waiting for approval was turned down (plansza 5.2) — shown to its author ([by]) only. */
    enum class Kind { REFUSED, QUEUED, REJECTED }
}

/**
 * The calendar of one circle on this phone (offline first, like Lists): kept in a file, changed at once on the phone
 * and sent to the server in the background. Every change has its own id, so sending it again is harmless.
 */
class CalendarRepository(
    private val file: File,
    private val send: suspend (CalendarSyncRequest) -> CalendarSyncResponse,
    private val clock: () -> Long = System::currentTimeMillis,
    /** B-047: after every save (and new people) — plans the reminders of this circle on the phone. */
    private val onSaved: (CalendarState, ListPeople) -> Unit = { _, _ -> },
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Mutex()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<CalendarState> = _state.asStateFlow()
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Synced)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()
    private val _notices = MutableSharedFlow<CalendarNotice>(extraBufferCapacity = 16)
    val notices: SharedFlow<CalendarNotice> = _notices.asSharedFlow()
    private val peopleFile = File(file.parentFile, file.nameWithoutExtension + PEOPLE)
    private val _people = MutableStateFlow(loadPeople())
    /** Members, roles and premium features, kept with the copy so the screens work offline. */
    val people: StateFlow<ListPeople> = _people.asStateFlow()

    val hasPending: Boolean get() = _state.value.pending.isNotEmpty()

    suspend fun refreshPeople(load: suspend () -> ListPeople) {
        val fresh = try { load() } catch (_: ServerError) { return }
        _people.value = fresh
        withContext(Dispatchers.IO) { runCatching { peopleFile.parentFile?.mkdirs(); peopleFile.writeText(json.encodeToString(fresh)) } }
        runCatching { onSaved(_state.value, fresh) }
    }

    /** Shown at once and queued; [sync] sends it. Returns the change (its [CalendarChange.eventId] for a new event). */
    suspend fun change(kind: CalendarChangeKind, eventId: String? = null, block: CalendarChange.() -> CalendarChange = { this }): CalendarChange {
        val id = eventId ?: if (kind == CalendarChangeKind.CREATE_EVENT) UUID.randomUUID().toString() else null
        val change = CalendarChange(UUID.randomUUID().toString(), kind, clock(), id).block()
        lock.withLock { save(_state.value.withChange(change)) }
        return change
    }

    /** Sends the waiting changes (in parts) and takes what is new on the server. Never throws. */
    suspend fun sync(): List<CalendarNotice> {
        val told = mutableListOf<CalendarNotice>()
        lock.withLock {
            _status.value = SyncStatus.Syncing
            try {
                do {
                    val current = _state.value
                    val sent = current.pending.take(BATCH)
                    val response = send(CalendarSyncRequest(current.base.since, sent))
                    val merge = current.merged(sent, response, clock())
                    save(merge.state)
                    // Plansza 5.2: a waiting event that the server now has deleted was rejected.
                    current.base.events.filter { it.pending && !it.deleted }.forEach { before ->
                        if (merge.state.base.event(before.id) == null && sent.none { it.eventId == before.id && it.kind == CalendarChangeKind.DELETE_EVENT })
                            told += CalendarNotice(CalendarNotice.Kind.REJECTED, "Nie zatwierdzono", "„${before.values.title}” nie trafi do kalendarza ${G.gen}.", before.id, before.createdBy)
                    }
                    fun title(change: CalendarChange?) = change?.values?.title ?: current.view.event(change?.eventId)?.values?.title
                    merge.refused.forEach { result ->
                        val change = sent.firstOrNull { it.id == result.id }
                        told += CalendarNotice(CalendarNotice.Kind.REFUSED, title(change) ?: "Serwer nie przyjął zmiany",
                            result.message ?: "Zmiana została cofnięta.", change?.eventId)
                    }
                    merge.queued.forEach { result ->
                        val change = sent.firstOrNull { it.id == result.id }
                        told += CalendarNotice(CalendarNotice.Kind.QUEUED, title(change) ?: "Czeka na zatwierdzenie", result.message.orEmpty(), change?.eventId)
                    }
                } while (merge.state.pending.isNotEmpty() && sent.isNotEmpty() && merge.state.pending.size < current.pending.size)
                _status.value = SyncStatus.Synced
            } catch (e: ServerError) {
                _status.value = if (e.code == "network") SyncStatus.Offline(_state.value.pending.size) else SyncStatus.Failed(e.message)
            }
        }
        told.forEach { _notices.tryEmit(it) }
        return told
    }

    private fun load(): CalendarState =
        file.takeIf { it.exists() }?.let { runCatching { json.decodeFromString<CalendarState>(it.readText()) }.getOrNull() } ?: CalendarState()

    private fun loadPeople(): ListPeople =
        peopleFile.takeIf { it.exists() }?.let { runCatching { json.decodeFromString<ListPeople>(it.readText()) }.getOrNull() } ?: ListPeople()

    private suspend fun save(state: CalendarState) {
        _state.value = state
        withContext(Dispatchers.IO) {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(state))
            tmp.renameTo(file)
            runCatching { onSaved(state, _people.value) }
        }
    }

    companion object {
        private const val BATCH = 100
        private const val DIR = "calendar"
        private const val PEOPLE = ".people.json"
        private val open = mutableMapOf<String, CalendarRepository>()

        /** One per circle for the whole app process. */
        @Synchronized
        fun of(context: Context, api: ServerApi, communityId: String): CalendarRepository = open.getOrPut(communityId) {
            val scoped = api.forCommunity(communityId)
            val app = context.applicationContext
            CalendarRepository(File(File(context.filesDir, DIR), "$communityId.json"), { scoped.calendarSync(it) },
                onSaved = { state, people -> CalendarReminders.plan(app, communityId, state, people) })
        }

        /** The circles with a copy on this phone (for the background sync). */
        fun communities(context: Context): List<String> =
            File(context.filesDir, DIR).listFiles()?.map { it.name }
                ?.filter { it.endsWith(".json") && !it.endsWith(PEOPLE) }?.map { it.removeSuffix(".json") }.orEmpty()

        /** Signing out: the copies, the waiting changes and the personal settings go away. */
        @Synchronized
        fun clear(context: Context) {
            open.clear()
            CalendarSyncWorker.cancel(context)
            communities(context).forEach { runCatching { CalendarReminders.cancel(context, it) } }
            File(context.filesDir, DIR).deleteRecursively()
            CalendarPrefs.clear(context)
        }
    }
}
