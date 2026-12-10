package pl.ambif.ambify.features.home

import pl.ambif.ambify.core.words.G
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.ButtonRole
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.ambif.ambify.core.network.ServerApi
import pl.ambif.ambify.core.network.ServerError
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.core.session.SessionState
import pl.ambif.ambify.features.account.HandOverDialog
import pl.ambif.ambify.features.account.LeaveCommunityDialog
import pl.ambif.ambify.features.account.Outcome
import pl.ambif.ambify.features.account.PendingTransfer
import pl.ambif.ambify.features.account.TransferRequestCard
import pl.ambif.ambify.features.account.dashboardTransfers
import pl.ambif.ambify.features.timetable.GoldButton
import pl.ambif.ambify.modules.timetable.TimetableCache
import pl.ambif.ambify.shared.Dashboard
import pl.ambif.ambify.shared.DashboardWidget
import pl.ambif.ambify.shared.Dashboards
import pl.ambif.ambify.shared.ModuleId
import pl.ambif.ambify.shared.Recurrences
import pl.ambif.ambify.shared.WidgetSlot
import pl.ambif.ambify.shared.WidgetType
import pl.ambif.ambify.ui.components.BubbleHost
import pl.ambif.ambify.ui.components.Bubbles
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.icons.AppIcons
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryCard

/** The settings window of a widget: a new one (from the picker) or one on the Dashboard (from its gear). */
private data class Editing(val widget: DashboardWidget, val isNew: Boolean)

/**
 * Pulpit: each person's own widgets in the current community (kept on the server, with a copy on the phone).
 * Empty → "Dodaj widget"; the button then stays below the widgets. Hold a widget and drag it to move it;
 * The gear on a widget opens its settings. Widgets of a module switched off are hidden (and come back with it).
 */
@Composable
fun HomeScreen(
    organizationName: String = "",
    userName: String = "",
    onOpenModule: (ModuleId) -> Unit = {},
    onOpenCommunities: () -> Unit = {},
    onOpenForecast: (String) -> Unit = {},
    /** 0.8.0, plansza 16: the bell (null = all folded) or a module's row of "Czeka na Ciebie". */
    onOpenAttention: (ModuleId?) -> Unit = {},
) {
    val session = LocalAppSession.current
    val api = session.api
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by session.state.collectAsState()
    val modules by session.modules.collectAsState()
    val communityId = (state as? SessionState.SignedIn)?.me?.communityId.orEmpty()
    val store = remember { DashboardStore(context) }
    val enabled = modules?.enabled.orEmpty()

    var dashboard by remember(communityId) { mutableStateOf(store.load(communityId) ?: Dashboard()) }
    var picker by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var undo by remember { mutableStateOf<Pair<String, Dashboard>?>(null) }
    var timetable by remember(communityId) { mutableStateOf<TimetableData?>(null) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val scroll = rememberScrollState()
    val me = (state as? SessionState.SignedIn)?.me
    val communities = me?.communities.orEmpty()
    var switcher by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf<pl.ambif.ambify.shared.CommunitySummary?>(null) }
    // Requests to take a community over are answered on the Dashboard (board 16 C): fresh on every visit.
    LaunchedEffect(Unit) { runCatching { session.refreshProfile() } }
    // "Czeka na Ciebie" (plansza 16): at once, then every minute while the Dashboard is open.
    LaunchedEffect(communityId) {
        while (communityId.isNotEmpty()) {
            pl.ambif.ambify.features.attention.AttentionStore.refresh(api)
            delay(60_000)
        }
    }
    val bubbles = remember { Bubbles() }
    val outcome: Outcome = { kind, title, text -> bubbles.show(kind, title, text) }

    fun change(next: Dashboard) {
        val normalized = Dashboards.normalized(next)
        dashboard = normalized
        store.save(communityId, normalized)
        store.setPending(communityId, true)
        scope.launch {
            runCatching { api.saveDashboard(normalized) }.onSuccess { store.setPending(communityId, false) }
        }
    }

    // The server's copy, unless this phone has a change the server has not got yet: then that one goes up.
    LaunchedEffect(communityId) {
        if (communityId.isEmpty()) return@LaunchedEffect
        if (store.pending(communityId)) {
            runCatching { api.saveDashboard(dashboard) }.onSuccess { store.setPending(communityId, false) }
        } else {
            runCatching { api.dashboard() }.onSuccess { remote ->
                dashboard = remote
                store.save(communityId, remote)
            }
        }
    }
    // B-014: the timetable again whenever the app comes back to the screen, on a new day and every 15 minutes —
    // the Dashboard may stay in memory overnight, and yesterday's plan must not pass for today's.
    var timetableAsked by remember(communityId) { mutableStateOf(0L) }
    var timetableRound by remember(communityId) { mutableStateOf(0) }
    fun timetableDue(at: LocalDateTime): Boolean {
        val asked = java.time.Instant.ofEpochMilli(timetableAsked).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()
        return timetableAsked > 0 && (asked.toLocalDate() != at.toLocalDate() || java.time.Duration.between(asked, at).toMinutes() >= 15)
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                now = LocalDateTime.now()
                if (timetableAsked > 0 && System.currentTimeMillis() - timetableAsked > 60_000) timetableRound++
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = LocalDateTime.now()
            if (timetableDue(now)) timetableRound++
        }
    }

    val known = dashboard.widgets.filter { widget -> WidgetType.of(widget.type)?.let { it.module == null || it.module in enabled } == true }
    val hidden = dashboard.widgets - known.toSet()
    val needsTimetable = ModuleId.TIMETABLE in enabled && (picker || editing != null || known.any { WidgetType.of(it.type)?.module == ModuleId.TIMETABLE })
    LaunchedEffect(communityId, needsTimetable, timetableRound) {
        if (needsTimetable && communityId.isNotEmpty()) {
            timetableAsked = System.currentTimeMillis()
            timetable = loadTimetable(api, context, communityId, me?.permissions?.get(pl.ambif.ambify.shared.Action.TIMETABLE_LINK_VULCAN) == pl.ambif.ambify.shared.Mode.ALLOWED)
        }
    }

    /** The visible widgets in a new order; the hidden ones stay below them. */
    fun arrange(visible: List<DashboardWidget>) {
        val last = visible.maxOfOrNull { it.row } ?: -1
        change(Dashboard(visible + hidden.map { it.copy(row = last + 1 + it.row) }))
    }

    if (picker) {
        BackHandler { picker = false }
        WidgetPicker(
            enabled = enabled,
            features = modules?.features.orEmpty(),
            onDashboard = known,
            onBack = { picker = false },
            onAdd = { type ->
                editing = Editing(DashboardWidget(UUID.randomUUID().toString().take(12), type.key, Int.MAX_VALUE, if (type.half) WidgetSlot.LEFT else WidgetSlot.FULL), isNew = true)
            },
        )
    } else {
        Box(Modifier.fillMaxSize()) {
            DashboardGrid(
                widgets = known,
                scroll = scroll,
                onMove = ::arrange,
                header = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HomeHeader(
                            userName, organizationName, me?.communities?.firstOrNull { it.id == me.communityId }?.circle, switchable = communities.size > 1,
                            bell = {
                                pl.ambif.ambify.features.attention.AttentionBell {
                                    // The bell brings the tile back, hidden or folded (Michał 04.12) — no other screen.
                                    pl.ambif.ambify.features.attention.AttentionStore.show(context)
                                }
                            },
                        ) {
                            if (communities.size > 1) switcher = true else onOpenCommunities()
                        }
                        pl.ambif.ambify.features.attention.AttentionTile(onOpen = { onOpenAttention(it) })
                        me?.dashboardTransfers().orEmpty().forEach { transfer ->
                            if (transfer.forMe) TransferRequestCard(transfer, outcome) else PendingTransfer(transfer, outcome)
                        }
                    }
                },
                footer = {
                    if (known.isEmpty()) {
                        LuxuryCard(contentPadding = PaddingValues(20.dp)) {
                            Text("Twój Pulpit jest pusty", fontSize = 18.sp, fontFamily = pl.ambif.ambify.ui.theme.Luxury.HeadingFont, fontWeight = FontWeight.Medium)
                            Text(
                                "Ułóż tu to, na co patrzysz najczęściej, np. lekcje dzieci. Każdy moduł ma swoje widgety.",
                                fontSize = 14.sp,
                                color = Luxury.TextMuted,
                            )
                            GoldButton("Dodaj widget") { picker = true }
                        }
                    } else {
                        AddWidgetButton { picker = true }
                    }
                },
            ) { widget, interactive, modifier ->
                when (WidgetType.of(widget.type)) {
                    WidgetType.LESSONS -> LessonsWidget(
                        widget = widget,
                        data = timetable,
                        now = now,
                        store = store,
                        interactive = interactive,
                        onSettings = { editing = Editing(widget, isNew = false) },
                        onOpen = { onOpenModule(ModuleId.TIMETABLE) },
                        modifier = modifier,
                        myMemberId = me?.id,
                    )
                    WidgetType.LIST, WidgetType.MY_TASKS, WidgetType.DEADLINES, WidgetType.ACTIVE_LISTS -> pl.ambif.ambify.features.lists.ListsWidget(
                        widget = widget,
                        interactive = interactive,
                        onSettings = { editing = Editing(widget, isNew = false) },
                        onOpen = { onOpenModule(ModuleId.LISTS) },
                        modifier = modifier,
                    )
                    WidgetType.EXTRAS -> ExtrasWidget(
                        widget = widget, data = timetable, now = now, interactive = interactive,
                        onSettings = { editing = Editing(widget, isNew = false) },
                        onOpen = { onOpenModule(ModuleId.TIMETABLE) }, modifier = modifier,
                    )
                    WidgetType.TOMORROW -> TomorrowWidget(
                        widget = widget, data = timetable, now = now, interactive = interactive,
                        onSettings = { editing = Editing(widget, isNew = false) },
                        onOpen = { onOpenModule(ModuleId.TIMETABLE) }, modifier = modifier, myMemberId = me?.id,
                    )
                    WidgetType.CALENDAR, WidgetType.EVENTS -> {
                        val open = { link: pl.ambif.ambify.shared.AttentionLink? ->
                            link?.let { pl.ambif.ambify.features.attention.CalendarNavigation.open.value = it }
                            onOpenModule(ModuleId.CALENDAR)
                        }
                        if (WidgetType.of(widget.type) == WidgetType.CALENDAR) pl.ambif.ambify.features.calendar.CalendarWidget(
                            widget = widget, interactive = interactive, onSettings = { editing = Editing(widget, isNew = false) }, onOpen = open, modifier = modifier,
                        ) else pl.ambif.ambify.features.calendar.EventsWidget(
                            widget = widget, interactive = interactive, onSettings = { editing = Editing(widget, isNew = false) }, onOpen = open, modifier = modifier,
                        )
                    }
                    WidgetType.WEATHER -> WeatherWidget(
                        widget = widget, store = store, interactive = interactive,
                        onSettings = { editing = Editing(widget, isNew = false) }, modifier = modifier,
                        onOpen = { onOpenForecast(widget.id) },
                    )
                    null -> Unit
                }
            }
            BubbleHost(bubbles)
            undo?.let { (name, before) ->
                LaunchedEffect(undo) {
                    delay(6_000)
                    undo = null
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Luxury.PopupTop)
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Usunięto „$name”", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(
                        "Cofnij",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = Luxury.GoldLight,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) {
                                change(before)
                                undo = null
                            }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }

    if (switcher && me != null) {
        CommunitySwitcher(
            me = me,
            onPick = { community ->
                switcher = false
                scope.launch {
                    try {
                        session.switchCommunity(community.id)
                        bubbles.show(MessageKind.SUCCESS, "Jesteś w: ${community.name}")
                    } catch (e: ServerError) {
                        bubbles.show(MessageKind.ERROR, "Nie udało się zmienić ${G.gen}", e.message.orEmpty())
                    } catch (e: java.io.IOException) {
                        bubbles.show(MessageKind.ERROR, "Brak połączenia z serwerem", "${G.Acc} zmienisz, gdy wróci internet.")
                    }
                }
            },
            onLeave = { community ->
                switcher = false
                leaving = community
            },
            onManage = {
                switcher = false
                onOpenCommunities()
            },
            onDismiss = { switcher = false },
            outcome = outcome,
        )
    }
    leaving?.let { community ->
        val close = { leaving = null }
        if (community.role.owner) HandOverDialog(community, leave = true, onDismiss = close, outcome = outcome)
        else LeaveCommunityDialog(community, onDismiss = close, outcome = outcome)
    }

    editing?.let { open ->
        val rows = rowsOf(known)
        val index = rows.indexOfFirst { row -> row.widgets.any { it.id == open.widget.id } }
        val onMove = { up: Boolean ->
            val list = rows.toMutableList()
            val other = if (up) index - 1 else index + 1
            list[index] = rows[other].also { list[other] = rows[index] }
            arrange(list.flatMapIndexed { i, row -> row.widgets.map { it.copy(row = i) } })
        }
        val onSave = { saved: DashboardWidget ->
            if (open.isNew) {
                arrange(known + saved.copy(row = (known.maxOfOrNull { it.row } ?: -1) + 1))
                picker = false
            } else {
                arrange(known.map { if (it.id == saved.id) saved else it })
            }
            editing = null
        }
        val onDelete = {
            undo = (WidgetType.of(open.widget.type)?.label ?: "widget") to dashboard
            arrange(known.filter { it.id != open.widget.id })
            editing = null
        }
        val frame = SettingsFrame(
            isNew = open.isNew, canMoveUp = index > 0, canMoveDown = index in 0 until rows.lastIndex,
            onMove = onMove, onDismiss = { editing = null }, onDelete = onDelete,
        )
        val type = WidgetType.of(open.widget.type)
        if (type == WidgetType.WEATHER) {
            WeatherSettings(open.widget, frame, onSave)
        } else if (type == WidgetType.EXTRAS || type == WidgetType.TOMORROW) {
            TimetableWidgetSettings(open.widget, tomorrow = type == WidgetType.TOMORROW, data = timetable, now = now, frame = frame, onSave = onSave)
        } else if (type?.module == ModuleId.CALENDAR) {
            pl.ambif.ambify.features.calendar.CalendarWidgetSettings(open.widget, events = type == WidgetType.EVENTS, frame = frame, onSave = onSave)
        } else if (type?.module == ModuleId.LISTS) {
            pl.ambif.ambify.features.lists.ListsWidgetSettings(
                widget = open.widget, isNew = open.isNew,
                canMoveUp = index > 0, canMoveDown = index in 0 until rows.lastIndex,
                onMove = onMove, onDismiss = { editing = null }, onSave = onSave, onDelete = onDelete,
            )
        } else LessonsSettings(
            widget = open.widget,
            isNew = open.isNew,
            data = timetable,
            now = now,
            canMoveUp = index > 0,
            canMoveDown = index in 0 until rows.lastIndex,
            onMove = onMove,
            onDismiss = { editing = null },
            onSave = onSave,
            onDelete = onDelete,
        )
    }
}

/** "Dodaj widget" below the widgets (B-026: an ordinary button). */
@Composable
private fun AddWidgetButton(onClick: () -> Unit) = AppButton("+  Dodaj widget", ButtonRole.NORMAL, Modifier.fillMaxWidth(), onClick = onClick)

/**
 * This week and the next (Friday after lessons shows Monday), from the server or else from the phone's copy of
 * the timetable; fresh weeks also go to that copy.
 */
/** [parent]: may switch the school silence, so the phones' sound symbol is loaded too. */
private suspend fun loadTimetable(api: ServerApi, context: Context, communityId: String, parent: Boolean = false): TimetableData {
    val monday = Recurrences.mondayOf(LocalDate.now())
    val weeks = mutableListOf<pl.ambif.ambify.shared.TimetableWeek>()
    var offlineSince: Long? = null
    for (week in listOf(monday, monday.plusWeeks(1))) {
        try {
            val fresh = api.timetable(week.toString())
            TimetableCache.save(context, communityId, fresh)
            weeks += fresh
        } catch (e: ServerError) {
            val saved = TimetableCache.load(context, communityId, week.toString()) ?: continue
            weeks += saved.week
            offlineSince = minOf(offlineSince ?: saved.savedAt, saved.savedAt)
        }
    }
    val silence = if (parent && offlineSince == null && weeks.any { w -> w.students.any { it.memberId != null } }) {
        runCatching { api.silence() }.getOrNull()
    } else null
    return TimetableData(weeks, offlineSince, silence)
}
