package pl.ambif.ambify.features.calendar

import pl.ambif.ambify.core.words.G
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.core.session.SessionState
import pl.ambif.ambify.features.account.ScreenTitle
import pl.ambif.ambify.features.calendar.data.ActivityOccurrence
import pl.ambif.ambify.features.calendar.data.CalendarData
import pl.ambif.ambify.features.calendar.data.CalendarDay
import pl.ambif.ambify.features.calendar.data.CalendarFilter
import pl.ambif.ambify.features.calendar.data.CalendarNotice
import pl.ambif.ambify.features.calendar.data.CalendarPrefs
import pl.ambif.ambify.features.calendar.data.CalendarRepository
import pl.ambif.ambify.features.calendar.data.CalendarSettingsLocal
import pl.ambif.ambify.features.calendar.data.CalendarSyncWorker
import pl.ambif.ambify.features.calendar.data.CalendarViewKind
import pl.ambif.ambify.features.calendar.data.ColorBy
import pl.ambif.ambify.features.calendar.data.EventOccurrence
import pl.ambif.ambify.features.calendar.data.ExtraType
import pl.ambif.ambify.features.calendar.data.MAX_LANES
import pl.ambif.ambify.features.calendar.data.Viewer
import pl.ambif.ambify.features.calendar.data.barPieces
import pl.ambif.ambify.features.calendar.data.colorOf
import pl.ambif.ambify.features.calendar.data.days
import pl.ambif.ambify.features.calendar.data.isFor
import pl.ambif.ambify.features.calendar.data.tripsOn
import pl.ambif.ambify.features.lists.data.ListPeople
import pl.ambif.ambify.features.lists.data.SyncStatus
import pl.ambif.ambify.shared.CalendarChange
import pl.ambif.ambify.shared.CalendarChangeKind
import pl.ambif.ambify.shared.CalendarColors
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.EventKind
import pl.ambif.ambify.shared.Member
import pl.ambif.ambify.ui.components.BubbleHost
import pl.ambif.ambify.ui.components.Bubbles
import pl.ambif.ambify.ui.components.MessageBar
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.icons.AppIcons
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

/**
 * The 8 colours of people and categories — reguła kolorów, plansza 1g (Michał 05.12): none of them is gold (today,
 * selection, "Twoje"), orange (holidays) or turquoise (breaks). 0 niebieski, 1 różowy, 2 zielony, 3 fioletowy,
 * 4 koralowy, 5 limonkowy, 6 brązowy, 7 granatowy. Pastel in every theme, with dark lettering on them.
 */
internal val CalendarHues = listOf(
    Color(0xFF7FB3FF), Color(0xFFF28BC9), Color(0xFF4CAF50), Color(0xFFB39DDB),  // green darker: #81C995 ≈ turquoise breaks
    Color(0xFFF28B82), Color(0xFFC6E07A), Color(0xFFA1887F), Color(0xFF5C6BC0),
)
/** "Wszyscy" and "bez kategorii": silver, outside the 8 (plansza 1g, rule 3). */
internal val EveryoneHue = Color(0xFFCFCFD6)
internal fun hue(index: Int): Color = CalendarHues.getOrElse(index) { EveryoneHue }

/** Kanwa 6: school breaks and days off — the turquoise band; holidays — the orange number. */
internal val BreakColor = Color(0xFF7FD6D0)
internal val HolidayColor = Color(0xFFF2C27B)

internal val MONTHS = listOf("Styczeń", "Luty", "Marzec", "Kwiecień", "Maj", "Czerwiec", "Lipiec", "Sierpień", "Wrzesień", "Październik", "Listopad", "Grudzień")
internal val MONTHS_OF = listOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia")
internal val WEEKDAYS = listOf("poniedziałek", "wtorek", "środa", "czwartek", "piątek", "sobota", "niedziela")
private val WEEKDAYS_SHORT = listOf("PN", "WT", "ŚR", "CZ", "PT", "SO", "ND")
private val WEEKDAYS_ABBR = listOf("Pon", "Wt", "Śr", "Czw", "Pt", "Sob", "Nd")

internal fun LocalDate.longTitle(): String = "${WEEKDAYS[dayOfWeek.value - 1]}, $dayOfMonth ${MONTHS_OF[monthValue - 1]}"
internal fun LocalDate.dayMonth(): String = "$dayOfMonth.%02d".format(monthValue)

/** "13–15.12", or "28.12–3.01" across months (kanwa 6.2). */
internal fun range(from: LocalDate, to: LocalDate): String =
    if (from.year == to.year && from.month == to.month) "${from.dayOfMonth}–${to.dayMonth()}" else "${from.dayMonth()}–${to.dayMonth()}"

/** Everything the views need, computed from the copy, the people and the personal settings. */
internal class CalendarUi(
    val data: CalendarData,
    val members: List<Member>,
    val viewer: Viewer,
    val settings: CalendarSettingsLocal,
    val waiting: Set<String>,
    val today: LocalDate,
    /** Tap on an event: its details (plansza 3). */
    val onOpen: (EventOccurrence) -> Unit = {},
    /** Tap on the holiday / break line of a day: their details (plansza 6.3). */
    val onLines: (LocalDate) -> Unit = {},
    /** B-043: tap on an extra activity — its form in the Plan lekcji; null = not tappable (widgets). */
    val onActivity: ((ActivityOccurrence) -> Unit)? = null,
) {
    private val byCategory get() = settings.colorBy == ColorBy.CATEGORIES
    private val filter get() = settings.filter

    /** The days with the "Pokaż" filter applied (hidden people count nowhere — 1b.4). */
    fun days(from: LocalDate, to: LocalDate): List<CalendarDay> = data.days(from, to).map { day ->
        day.copy(
            holiday = day.holiday.takeIf { ExtraType.HOLIDAYS !in filter.hiddenTypes },
            breaks = if (ExtraType.BREAKS in filter.hiddenTypes) emptyList() else day.breaks,
            events = day.events.filter { filter.shows(it, members) },
            activities = day.activities.filter { filter.shows(it, data, members) },
        )
    }

    fun day(date: LocalDate): CalendarDay = days(date, date).single()

    fun color(o: EventOccurrence): Color = hue(data.colorOf(o, members, byCategory))
    fun color(a: ActivityOccurrence): Color = hue(data.colorOf(a, members))
    fun mine(o: EventOccurrence) = o.isFor(viewer)
    fun mine(a: ActivityOccurrence) = data.students.firstOrNull { it.id == a.activity.studentId }?.memberId == viewer.userId

    /** What the count and the dots stand for: single-day events and activities (multi-day ones are bars — 1b.3). */
    fun singles(day: CalendarDay): List<Pair<Color, Boolean>> =
        day.events.filter { !it.multiDay }.map { color(it) to mine(it) } + day.activities.map { color(it) to mine(it) }

    /** The people of an occurrence for the avatars: everyone is "W". */
    fun people(o: EventOccurrence): List<Member>? = if (o.values.forAll) null else CalendarFilter.peopleOf(o, members)
    fun memberColor(id: String) = hue(data.colorOf(id, members))

    fun studentNames(): String = data.students.joinToString(", ") { it.name }
}

/**
 * Kalendarz (0.8.0, kanwa „AMBiFy · Kalendarz”, plansze 1, 1b, 1c, 1e): Dzień · Tydzień · Miesiąc · Agenda on the
 * phone's copy (offline first, like Lists). The form, details, filter and settings come in the next parts (6b–6e).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarScreen(resetKey: Int = 0, onOpenAttention: () -> Unit = {}, onOpenActivity: (String) -> Unit = {}) {
    val session = LocalAppSession.current
    val api = session.api
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sessionState by session.state.collectAsState()
    val me = (sessionState as? SessionState.SignedIn)?.me ?: return
    val communityId = me.communityId ?: return
    val repo = remember(communityId) { CalendarRepository.of(context, api, communityId) }
    val state by repo.state.collectAsState()
    val status by repo.status.collectAsState()
    val people by repo.people.collectAsState()
    val bubbles = remember { Bubbles() }
    var settings by remember(communityId) { mutableStateOf(CalendarPrefs.load(context, communityId)) }
    fun update(block: (CalendarSettingsLocal) -> CalendarSettingsLocal) {
        settings = block(settings)
        CalendarPrefs.save(context, communityId, settings)
    }
    var view by rememberSaveable { mutableStateOf(settings.startView.name) }
    var selectedText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val selected = LocalDate.parse(selectedText)
    fun select(date: LocalDate) { selectedText = date.toString() }
    val scroll = rememberScrollState()

    pl.ambif.ambify.ui.navigation.OnModuleReselected(resetKey) {
        select(LocalDate.now())
        scroll.scrollTo(0)
    }
    LaunchedEffect(repo) {
        CalendarSyncWorker.schedulePeriodic(context)
        repo.refreshPeople {
            val family = api.family()
            ListPeople(family.members, api.modules().features, me.id, family.roles)
        }
    }
    // While the screen is open: at once, then every minute (every 15 s while something waits or the server is away).
    LaunchedEffect(repo) {
        while (true) {
            repo.sync()
            delay(if (repo.hasPending || repo.status.value !is SyncStatus.Synced) 15_000 else 60_000)
        }
    }
    LaunchedEffect(repo) {
        repo.notices.collect { notice ->
            if (notice.kind == CalendarNotice.Kind.REJECTED && notice.by != me.id) return@collect
            bubbles.show(if (notice.kind == CalendarNotice.Kind.REFUSED) MessageKind.ERROR else MessageKind.INFO, notice.title, notice.text)
        }
    }
    DisposableEffect(repo) { onDispose { if (repo.hasPending) CalendarSyncWorker.syncWhenOnline(context) } }

    // "eventId|date" of the details shown, and the form: "new|date" or "edit|eventId|date".
    var detailsKey by rememberSaveable { mutableStateOf<String?>(null) }
    // 6b: the "Pokaż" popup (2.1) and the Calendar settings (2.3).
    var filterOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    // 6e: the school days off (6b.3) and the details of a day's holiday / breaks (6.3, the date).
    var daysOffOpen by rememberSaveable { mutableStateOf(false) }
    var linesOf by rememberSaveable { mutableStateOf<String?>(null) }
    var dayOffEdit by remember { mutableStateOf<pl.ambif.ambify.shared.CalendarEvent?>(null) }
    var formKey by rememberSaveable { mutableStateOf<String?>(null) }
    val ui = CalendarUi(
        data = state.view,
        members = people.members,
        viewer = Viewer(me.id, me.role?.id),
        settings = settings,
        waiting = state.waitingIds,
        today = LocalDate.now(),
        onOpen = { o -> detailsKey = "${o.event.id}|${o.date}" },
        onLines = { d -> linesOf = d.toString() },
        onActivity = { a -> onOpenActivity(a.activity.id) },
    )
    val kind = CalendarViewKind.entries.firstOrNull { it.name == view } ?: CalendarViewKind.MONTH
    fun pick(next: CalendarViewKind) {
        view = next.name
        // "Pamięta ostatnio wybrany widok" (plansza 1, D).
        update { it.copy(startView = next) }
    }
    var gridBottom by remember { mutableIntStateOf(Int.MAX_VALUE) }
    var scopeAsk by remember { mutableStateOf<ScopeAsk?>(null) }
    pl.ambif.ambify.ui.navigation.OnModuleReselected(resetKey) { detailsKey = null; formKey = null; settingsOpen = false; filterOpen = false; daysOffOpen = false; linesOf = null }
    // "Pokaż ›" from "Czeka na Ciebie": the day of the event, and its details.
    val fromAttention by pl.ambif.ambify.features.attention.CalendarNavigation.open.collectAsState()
    LaunchedEffect(fromAttention) {
        val link = fromAttention ?: return@LaunchedEffect
        link.date?.let { select(LocalDate.parse(it)) }
        if (link.eventId != null && link.date != null) detailsKey = "${link.eventId}|${link.date}"
        pl.ambif.ambify.features.attention.CalendarNavigation.open.value = null
    }
    androidx.activity.compose.BackHandler(enabled = formKey != null || detailsKey != null || settingsOpen || daysOffOpen || linesOf != null) {
        when {
            formKey != null -> formKey = null
            detailsKey != null -> detailsKey = null
            linesOf != null -> linesOf = null
            daysOffOpen -> daysOffOpen = false
            else -> settingsOpen = false
        }
    }
    fun occurrence(key: String?): EventOccurrence? {
        val parts = key?.split('|') ?: return null
        val (id, date) = parts.takeLast(2)
        return ui.data.days(LocalDate.parse(date), LocalDate.parse(date)).single().events.firstOrNull { it.event.id == id }
    }
    fun run(kind: CalendarChangeKind, eventId: String? = null, block: CalendarChange.() -> CalendarChange) {
        scope.launch { repo.change(kind, eventId, block); repo.sync() }
    }
    fun saveEdit(o: EventOccurrence, values: EventValues, chosen: Scope) {
        val repeated = o.repeated
        when {
            !repeated || chosen == Scope.ALL && !repeated -> run(CalendarChangeKind.EDIT_EVENT, o.event.id) { copy(values = values) }
            chosen == Scope.ONLY -> run(CalendarChangeKind.EDIT_OCCURRENCE, o.event.id) { copy(values = values, date = o.date.toString()) }
            chosen == Scope.FOLLOWING -> run(CalendarChangeKind.EDIT_FROM, o.event.id) { copy(values = values, date = o.date.toString(), newId = java.util.UUID.randomUUID().toString()) }
            else -> {
                // "Wszystkie": the series keeps its first date, moved by as many days as this occurrence was moved.
                val shift = LocalDate.parse(values.startDate).toEpochDay() - o.date.toEpochDay()
                val start = LocalDate.parse(o.event.values.startDate).plusDays(shift)
                val length = LocalDate.parse(values.endDate).toEpochDay() - LocalDate.parse(values.startDate).toEpochDay()
                run(CalendarChangeKind.EDIT_EVENT, o.event.id) { copy(values = values.copy(startDate = start.toString(), endDate = start.plusDays(length).toString())) }
            }
        }
        bubbles.show(MessageKind.SUCCESS, "Zapisano zmiany", "„${values.title}”")
    }
    fun delete(o: EventOccurrence, chosen: Scope) {
        when {
            !o.repeated || chosen == Scope.ALL -> run(CalendarChangeKind.DELETE_EVENT, o.event.id) { this }
            chosen == Scope.ONLY -> run(CalendarChangeKind.DELETE_OCCURRENCE, o.event.id) { copy(date = o.date.toString()) }
            else -> run(CalendarChangeKind.DELETE_FROM, o.event.id) { copy(date = o.date.toString()) }
        }
        detailsKey = null
        bubbles.show(MessageKind.SUCCESS, "Usunięto", "„${o.values.title}”")
    }
    val roles = people.roles
    fun canEdit(o: EventOccurrence) = o.event.createdBy == me.id || o.event.createdBy.isEmpty() ||
        me.permissions[pl.ambif.ambify.shared.Action.CALENDAR_EDIT_OTHERS] == pl.ambif.ambify.shared.Mode.ALLOWED
    val remindersOn = pl.ambif.ambify.shared.Feature.CALENDAR_REMINDERS in people.features

    val canSchoolDays = me.permissions[pl.ambif.ambify.shared.Action.CALENDAR_SCHOOL_DAYS] == pl.ambif.ambify.shared.Mode.ALLOWED
    fun saveDayOff(event: pl.ambif.ambify.shared.CalendarEvent?, name: String, from: LocalDate, to: LocalDate) {
        if (event == null) {
            run(CalendarChangeKind.CREATE_EVENT) {
                copy(values = EventValues(title = name, kind = pl.ambif.ambify.shared.EventKind.SCHOOL_DAY_OFF, allDay = true,
                    startDate = from.toString(), endDate = to.toString(), forAll = true))
            }
            bubbles.show(MessageKind.SUCCESS, "Dodano", "Dzień wolny „$name”")
        } else {
            run(CalendarChangeKind.EDIT_EVENT, event.id) { copy(values = event.values.copy(title = name, startDate = from.toString(), endDate = to.toString())) }
            bubbles.show(MessageKind.SUCCESS, "Zapisano zmiany", "Dzień wolny „$name”")
        }
    }
    fun deleteDayOff(event: pl.ambif.ambify.shared.CalendarEvent) {
        run(CalendarChangeKind.DELETE_EVENT, event.id) { this }
        bubbles.show(MessageKind.SUCCESS, "Usunięto", "Dzień wolny „${event.values.title}”")
    }
    // Plansza 6.3: what a day's grey line stands for.
    linesOf?.let { key ->
        val day = ui.day(LocalDate.parse(key))
        Box(Modifier.fillMaxSize()) {
            DayLinesDetails(
                date = day.date, holiday = day.holiday, breaks = day.breaks,
                students = ui.data.students.map { it.name to it.school }, canEdit = canSchoolDays,
                onBack = { linesOf = null }, onEdit = { dayOffEdit = it },
            )
            dayOffEdit?.let { off ->
                DayOffPopup(off, ui.today, onDismiss = { dayOffEdit = null },
                    onSave = { name, from, to -> saveDayOff(off, name, from, to) },
                    onDelete = { deleteDayOff(off); linesOf = null })
            }
            BubbleHost(bubbles)
        }
        return
    }
    if (daysOffOpen && formKey == null && detailsKey == null) {
        Box(Modifier.fillMaxSize()) {
            DaysOffScreen(ui.data.events, ui.today, canSchoolDays, onBack = { daysOffOpen = false }, onSave = ::saveDayOff, onDelete = ::deleteDayOff)
            BubbleHost(bubbles)
        }
        return
    }
    if (settingsOpen && formKey == null && detailsKey == null) {
        Box(Modifier.fillMaxSize()) {
            CalendarSettingsScreen(
                ui = ui,
                canEditShared = me.permissions[pl.ambif.ambify.shared.Action.CALENDAR_CATEGORIES] == pl.ambif.ambify.shared.Mode.ALLOWED,
                onBack = { settingsOpen = false },
                canSchoolDays = canSchoolDays,
                onRegion = { r ->
                    run(CalendarChangeKind.SET_REGION) { copy(region = r) }
                    bubbles.show(MessageKind.SUCCESS, "Zapisano", "Województwo ${r.label}")
                },
                onDaysOff = { daysOffOpen = true },
                onLocal = { block -> update(block) },
                onPersonColor = { userId, color ->
                    run(CalendarChangeKind.SET_PERSON_COLOR) { copy(color = pl.ambif.ambify.shared.PersonColor(userId, color)) }
                    bubbles.show(MessageKind.SUCCESS, "Zapisano kolor", "Kolor widzi ${G.adj("cały", "cała", "całe")} ${G.nom}.")
                },
                onSaveCategory = { c ->
                    run(CalendarChangeKind.SAVE_CATEGORY) { copy(category = c) }
                    bubbles.show(MessageKind.SUCCESS, "Zapisano", "Kategoria „${c.name}”")
                },
                onDeleteCategory = { c ->
                    run(CalendarChangeKind.DELETE_CATEGORY) { copy(category = c) }
                    // A hidden deleted category would keep the funnel's dot on for nothing.
                    update { s -> s.copy(filter = s.filter.copy(hiddenCategories = s.filter.hiddenCategories - c.id)) }
                    bubbles.show(MessageKind.SUCCESS, "Usunięto", "Kategoria „${c.name}”")
                },
            )
            BubbleHost(bubbles)
        }
        return
    }
    formKey?.let { key ->
        val parts = key.split('|')
        val editing = if (parts[0] == "edit") occurrence(key) else null
        val date = LocalDate.parse(parts.last())
        Box(Modifier.fillMaxSize()) {
            EventForm(
                me = me, members = people.members, roles = roles, ui = ui, reminders = remindersOn,
                initial = editing?.values, date = date,
                onBack = { formKey = null },
                onPremium = { bubbles.show(MessageKind.INFO, "Przypomnienia są w Premium", "Premium ${G.gen} włącza Owner w ustawieniach ${G.gen}.") },
            ) { values ->
                if (editing == null) {
                    run(CalendarChangeKind.CREATE_EVENT) { copy(values = values) }
                    select(LocalDate.parse(values.startDate))
                    bubbles.show(MessageKind.SUCCESS, "Dodano", "„${values.title}”")
                    formKey = null
                } else if (editing.repeated) {
                    scopeAsk = ScopeAsk(editing, values, delete = false)
                } else {
                    saveEdit(editing, values, Scope.ALL)
                    formKey = null
                }
            }
            BubbleHost(bubbles)
        }
        scopeAsk?.let { ask ->
            ScopeDialog("Zapisać zmiany?", ask.o, "Zapisz", danger = false, onDismiss = { scopeAsk = null }) { chosen ->
                saveEdit(ask.o, ask.values!!, chosen); formKey = null
            }
        }
        return
    }
    occurrence(detailsKey)?.let { o ->
        Box(Modifier.fillMaxSize()) {
            val attention by pl.ambif.ambify.features.attention.AttentionStore.state.collectAsState()
            val request = attention?.items?.firstOrNull { it.kind == pl.ambif.ambify.shared.AttentionKind.REQUEST && it.link?.eventId == o.event.id }
            EventDetails(ui, o, roles, canEdit(o), request = request,
                onDecide = request?.let { r -> { approve: Boolean, fields: List<String>? ->
                    scope.launch {
                        try {
                            pl.ambif.ambify.features.attention.AttentionStore.decide(api, listOf(r.id), approve, fields)
                            bubbles.show(MessageKind.SUCCESS, if (!approve) "Odrzucono" else if (fields != null) "Przyjęto część zmian" else "Zatwierdzono", "„${o.values.title}”")
                            if (!approve) detailsKey = null
                        } catch (e: pl.ambif.ambify.core.network.ServerError) {
                            bubbles.show(MessageKind.ERROR, "Nie udało się", if (e.code == "network") "Decyzja wymaga połączenia z serwerem." else e.message)
                        }
                        repo.sync()
                        pl.ambif.ambify.features.attention.AttentionStore.refresh(api)
                    }
                } },
                onBack = { detailsKey = null },
                onEdit = { formKey = "edit|${o.event.id}|${o.date}" },
                onDelete = { scopeAsk = ScopeAsk(o, null, delete = true) })
            BubbleHost(bubbles)
        }
        scopeAsk?.let { ask ->
            if (ask.o.repeated) ScopeDialog("Usunąć wydarzenie?", ask.o, "Usuń", danger = true, onDismiss = { scopeAsk = null }) { delete(ask.o, it) }
            else pl.ambif.ambify.ui.theme.LuxuryAlertDialog(
                onDismissRequest = { scopeAsk = null },
                title = { Text("Usunąć „${ask.o.values.title}”?") },
                text = { Text("Zniknie z kalendarza u wszystkich, którzy je widzą.") },
                dismissButton = { pl.ambif.ambify.ui.components.AppButton("Anuluj", pl.ambif.ambify.ui.components.ButtonRole.NORMAL) { scopeAsk = null } },
                confirmButton = { pl.ambif.ambify.ui.components.AppButton("Usuń", pl.ambif.ambify.ui.components.ButtonRole.DANGER_CONFIRM) { delete(ask.o, Scope.ALL); scopeAsk = null } },
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle("Kalendarz", "", onBack = null, help = pl.ambif.ambify.ui.help.Help.CALENDAR) {
                // 2.1 / 1b: the funnel, with a gold dot while something is hidden; 2.3: the gear.
                androidx.compose.material3.IconButton(onClick = { filterOpen = true }) {
                    Box {
                        Icon(AppIcons.Funnel, contentDescription = if (settings.filter.active) "Pokaż w kalendarzu — część ukryta" else "Pokaż w kalendarzu", tint = Luxury.GoldText)
                        if (settings.filter.active) Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp).size(8.dp).clip(CircleShape).background(Luxury.GoldButton))
                    }
                }
                androidx.compose.material3.IconButton(onClick = { settingsOpen = true }) {
                    Icon(AppIcons.Gear, contentDescription = "Ustawienia Kalendarza", tint = Luxury.GoldText)
                }
            }
            // Plansza 16b.1: what of the Calendar waits for me, decided right here.
            pl.ambif.ambify.features.attention.ModuleAttentionCard(
                pl.ambif.ambify.shared.ModuleId.CALENDAR,
                onShow = { link -> pl.ambif.ambify.features.attention.CalendarNavigation.open.value = link },
                onShowAll = onOpenAttention,
            )
            ViewSwitch(kind, ::pick)
            when (val s = status) {
                is SyncStatus.Offline -> MessageBar(
                    MessageKind.STATUS, "Bez połączenia z serwerem",
                    (state.syncedAt?.let { "Kalendarz z ${time(it)}. " } ?: "") + "Zmiany wyślemy same, gdy wróci sieć.",
                    icon = AppIcons.Offline,
                )
                is SyncStatus.Failed -> MessageBar(MessageKind.ERROR, "Nie udało się odświeżyć", s.message, action = "Ponów", onAction = { scope.launch { repo.sync() } })
                else -> Unit
            }
            when (kind) {
                CalendarViewKind.MONTH -> MonthView(
                    ui, selected, ::select, onNew = { formKey = "new|$it" },
                    onGridBottom = { gridBottom = it },
                    onToggleTrip = { id, on -> update { s -> s.copy(barTrips = if (on) (s.barTrips - id) + id else s.barTrips - id) } },
                    onFoldOthers = { update { s -> s.copy(othersFolded = !s.othersFolded) } },
                )
                CalendarViewKind.WEEK -> WeekView(ui, selected, ::select) { day -> select(day); pick(CalendarViewKind.DAY) }
                CalendarViewKind.AGENDA -> AgendaView(ui) { day -> select(day); pick(CalendarViewKind.DAY) }
                CalendarViewKind.DAY -> DayView(ui, selected, ::select)
            }
            // Room for the "+" button over the end of the list.
            Spacer(Modifier.height(88.dp))
        }
        // 1b.2: when the grid has gone up out of the screen, a pinned bar with the day.
        if (kind == CalendarViewKind.MONTH && scroll.value > gridBottom) {
            PinnedDayBar(
                selected,
                onDay = { select(selected.plusDays(it.toLong())) },
                onUp = { scope.launch { scroll.animateScrollTo(0) } },
                modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        // "+" (plansza 4): a new event on the chosen day.
        androidx.compose.material3.FloatingActionButton(
            onClick = { formKey = "new|$selected" },
            containerColor = Luxury.GoldButton, contentColor = Luxury.OnGold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) { Icon(AppIcons.Plus, contentDescription = "Nowe wydarzenie") }
        BubbleHost(bubbles)
    }
    if (filterOpen) FilterPopup(ui, roles, onChange = { f -> update { it.copy(filter = f) } }, onDismiss = { filterOpen = false })
}

internal class ScopeAsk(val o: EventOccurrence, val values: EventValues?, val delete: Boolean)

private fun time(at: Long): String {
    val t = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault())
    val day = if (t.toLocalDate() == LocalDate.now()) "" else "${t.toLocalDate().dayMonth()}, "
    return "$day${t.hour}:%02d".format(t.minute)
}

@Composable
private fun ViewSwitch(kind: CalendarViewKind, onPick: (CalendarViewKind) -> Unit) {
    val labels = listOf(CalendarViewKind.DAY to "Dzień", CalendarViewKind.WEEK to "Tydzień", CalendarViewKind.MONTH to "Miesiąc", CalendarViewKind.AGENDA to "Agenda")
    Row(
        modifier = Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(20.dp)).border(1.dp, Luxury.Faint, RoundedCornerShape(20.dp)).padding(3.dp),
    ) {
        labels.forEach { (option, label) ->
            val on = option == kind
            Box(
                modifier = Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(17.dp))
                    .then(if (on) Modifier.background(Luxury.GoldFill) else Modifier)
                    .clickable { onPick(option) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 13.sp, fontFamily = Luxury.HeadingFont, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                    color = if (on) Luxury.OnGold else Luxury.TextMuted)
            }
        }
    }
}

/** ‹ title › with an optional "Dziś". */
@Composable
private fun NavRow(title: String, onPrev: () -> Unit, onNext: () -> Unit, prevLabel: String, nextLabel: String, onToday: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = onPrev) { Icon(AppIcons.Back, contentDescription = prevLabel, tint = Luxury.GoldText) }
        Text(title, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Luxury.Text)
        IconButton(onClick = onNext) { Icon(AppIcons.Forward, contentDescription = nextLabel, tint = Luxury.GoldText) }
        if (onToday != null) {
            Box(
                modifier = Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, Luxury.Outline, RoundedCornerShape(18.dp))
                    .clickable(onClick = onToday).padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Dziś", fontSize = 13.sp, color = Luxury.Text) }
        }
    }
}

// --- Miesiąc ---

private val CellHeight = 60.dp
/** Plansza 1g, V1 (Michał 05.12): continuous bars run under each week, in the gap between the weeks. */
private val BarGap = 16.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthView(
    ui: CalendarUi,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    onNew: (LocalDate) -> Unit,
    onGridBottom: (Int) -> Unit,
    onToggleTrip: (String, Boolean) -> Unit,
    onFoldOthers: () -> Unit,
) {
    val selectedNow = rememberUpdatedState(selected)
    val month = YearMonth.from(selected)
    val weekStart = ui.settings.weekStart.coerceIn(1, 7)
    // Michał 07.12: months slide under the finger like the module bar, not a cut.
    val base = remember { YearMonth.from(ui.today) }
    fun pageOf(m: YearMonth) = MONTH_PAGES / 2 + ((m.year - base.year) * 12 + (m.monthValue - base.monthValue))
    fun monthOf(page: Int) = base.plusMonths((page - MONTH_PAGES / 2).toLong())
    val pager = rememberPagerState(initialPage = pageOf(month)) { MONTH_PAGES }
    // Arrows, "Dziś", a tap on a grey day of the next month: slide there.
    LaunchedEffect(month) { if (pager.currentPage != pageOf(month)) pager.animateScrollToPage(pageOf(month)) }
    // A finished swipe picks the 1st of the new month (as the arrows did).
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page -> if (monthOf(page) != YearMonth.from(selectedNow.value)) onSelect(monthOf(page).atDay(1)) }
    }
    val shown = monthOf(pager.currentPage)
    val all = remember(ui.data, ui.settings, month) { monthDays(ui, month, weekStart) }
    // Plansza 1g: the month grid is a card ("kalendarz jest kafelkiem").
    LuxuryCard(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp), spacing = 6.dp) {
    NavRow(
        "${MONTHS[shown.monthValue - 1]} ${shown.year}",
        onPrev = { onSelect(month.minusMonths(1).atDay(1)) }, onNext = { onSelect(month.plusMonths(1).atDay(1)) },
        prevLabel = "Poprzedni miesiąc", nextLabel = "Następny miesiąc",
        onToday = { onSelect(ui.today) },
    )
    Row(modifier = Modifier.fillMaxWidth()) {
        (0 until 7).forEach { i ->
            Text(WEEKDAYS_SHORT[(weekStart - 1 + i) % 7], modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp, color = Luxury.Quiet)
        }
    }
    val density = LocalDensity.current
    HorizontalPager(
        state = pager,
        verticalAlignment = Alignment.Top,
        pageSpacing = 16.dp,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .onGloballyPositioned { onGridBottom(it.size.height + with(density) { 140.dp.roundToPx() }) },
    ) { page ->
        val pageMonth = monthOf(page)
        val days = if (pageMonth == month) all else remember(ui.data, ui.settings, pageMonth) { monthDays(ui, pageMonth, weekStart) }
        Column(modifier = Modifier.fillMaxWidth()) {
            days.chunked(7).forEach { row -> WeekRow(ui, row, pageMonth, selected, onSelect, onNew) }
        }
    }
    }
    Legend(ui, all.filter { YearMonth.from(it.date) == month })
    DayList(ui, all.firstOrNull { it.date == selected } ?: ui.day(selected), onToggleTrip, onFoldOthers)
}

/** Months reachable by swiping: 100 years each way from today. */
private const val MONTH_PAGES = 2400

private fun monthDays(ui: CalendarUi, month: YearMonth, weekStart: Int): List<CalendarDay> {
    val first = month.atDay(1).let { d -> d.minusDays(((d.dayOfWeek.value - weekStart + 7) % 7).toLong()) }
    val weeks = generateSequence(first) { it.plusWeeks(1) }.takeWhile { !it.isAfter(month.atEndOfMonth()) }.count()
    return ui.days(first, first.plusDays(weeks * 7L - 1))
}

@Composable
private fun WeekRow(ui: CalendarUi, row: List<CalendarDay>, month: YearMonth, selected: LocalDate, onSelect: (LocalDate) -> Unit, onNew: (LocalDate) -> Unit) {
    val bars = remember(row, ui.settings.barTrips) { barPieces(row, ui.settings.barTrips) }
    val density = LocalDensity.current
    Row(modifier = Modifier.fillMaxWidth().height(CellHeight)) {
        row.forEach { day -> DayCell(ui, day, inMonth = YearMonth.from(day.date) == month, selected = day.date == selected, Modifier.weight(1f), onLong = { onNew(day.date) }) { onSelect(day.date) } }
    }
    // Plansza 1g, V1: one continuous line per trip / break under the week; the day outlines stay clean.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(BarGap)
            .drawBehind {
                val col = size.width / 7f
                val inset = with(density) { 4.dp.toPx() }
                val h = with(density) { 3.dp.toPx() }
                val r = CornerRadius(h, h)
                fun line(from: Int, to: Int, y: Float, color: Color, dashed: Boolean = false) {
                    val x0 = from * col + inset
                    val x1 = (to + 1) * col - inset
                    if (!dashed) { drawRoundRect(color, Offset(x0, y), Size(x1 - x0, h), r); return }
                    // Rule 4: a second trip of the same colour at the same time is dashed.
                    val dash = with(density) { 7.dp.toPx() }
                    val gap = with(density) { 4.dp.toPx() }
                    var x = x0
                    while (x < x1) { drawRoundRect(color, Offset(x, y), Size(minOf(dash, x1 - x), h), r); x += dash + gap }
                }
                // The turquoise line (breaks, days off) lowest, merged over neighbouring days.
                val breakY = size.height - with(density) { 5.dp.toPx() }
                var start = -1
                for (i in 0..7) {
                    val on = i < 7 && row[i].breaks.isNotEmpty()
                    if (on && start < 0) start = i
                    if (!on && start >= 0) { line(start, i - 1, breakY, BreakColor); start = -1 }
                }
                // Trips above it, two lanes at most (1d — B).
                bars.forEach { bar ->
                    val color = ui.color(bar.occurrence)
                    val dashed = bar.lane > 0 && bars.any { o -> o.lane < bar.lane && o.from <= bar.to && bar.from <= o.to && ui.color(o.occurrence) == color }
                    line(bar.from, bar.to, breakY - with(density) { (5 + bar.lane * 5).dp.toPx() }, color, dashed)
                }
            },
    )
}

@Composable
private fun DayCell(ui: CalendarUi, day: CalendarDay, inMonth: Boolean, selected: Boolean, modifier: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val today = day.date == ui.today
    val singles = if (inMonth) ui.singles(day) else emptyList()
    val label = buildString {
        append(day.date.longTitle())
        day.holiday?.let { append(", święto: ${it.name}") }
        if (day.breaks.isNotEmpty()) append(", wolne w szkole")
        if (singles.isNotEmpty()) append(", wydarzeń: ${singles.size}")
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 1.5.dp, vertical = 1.5.dp)
            .clip(RoundedCornerShape(8.dp))
            // Plansza 1f, wariant D (Michał 05.12): every day in its own rounded outline, days of the other months fainter.
            .border(
                if (selected) 1.5.dp else 1.dp,
                when {
                    selected -> Luxury.GoldText
                    inMonth -> Luxury.Faint.copy(alpha = 0.55f)  // Michał 05.12: more visible
                    else -> Luxury.Outline.copy(alpha = 0.3f)
                },
                RoundedCornerShape(8.dp),
            )
            // "Stuknięcie dnia = lista, przytrzymanie = nowe wydarzenie" (plansza 1).
            .combinedClickable(onLongClickLabel = "Nowe wydarzenie", onLongClick = onLong, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val weekend = day.date.dayOfWeek.value >= 6
        Box(
            modifier = Modifier.size(28.dp).clip(CircleShape).then(if (today) Modifier.background(Luxury.GoldFill) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${day.date.dayOfMonth}",
                fontSize = 14.sp,
                fontWeight = if (today || (inMonth && day.holiday != null)) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    today -> Luxury.OnGold
                    !inMonth -> Luxury.Faint
                    day.holiday != null -> HolidayColor
                    weekend -> Luxury.TextMuted
                    else -> Luxury.Text
                },
            )
        }
        when {
            singles.size >= 4 -> CountBadge(singles.size, mine = singles.any { it.second })
            singles.isNotEmpty() -> Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                singles.forEach { (color, _) -> Box(Modifier.size(6.dp).clip(CircleShape).background(color)) }
            }
        }
    }
}

/** From 4 events a number in a circle: gold ring = something of yours, grey = only others (1b, B3). */
@Composable
private fun CountBadge(count: Int, mine: Boolean) {
    Box(
        modifier = Modifier.height(18.dp).widthIn(min = 18.dp).clip(RoundedCornerShape(9.dp))
            .border(1.5.dp, if (mine) Luxury.GoldText else Luxury.Faint, RoundedCornerShape(9.dp)).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (count > 99) "99+" else "$count", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (mine) Luxury.GoldLight else Luxury.Text,
            style = androidx.compose.ui.text.TextStyle(lineHeight = 10.sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(ui: CalendarUi, month: List<CalendarDay>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        if (ui.settings.colorBy == ColorBy.PEOPLE) {
            ui.members.filter { ui.settings.filter.showsPerson(it) }.forEach { m -> LegendDot(ui.memberColor(m.id), if (m.id == ui.viewer.userId) "Ty" else m.name) }
            LegendDot(EveryoneHue, "wszyscy")
        } else {
            ui.data.categories.forEach { LegendDot(hue(it.color), it.name) }
            LegendDot(EveryoneHue, "bez kategorii")
        }
        month.firstOrNull { it.holiday != null }?.let { day ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("${day.date.dayOfMonth}", color = HolidayColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text("święto", color = Luxury.TextMuted, fontSize = 12.sp)
            }
        }
        if (month.any { it.breaks.isNotEmpty() }) LegendBar(BreakColor, "przerwa / dzień wolny w szkole")
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, color = Luxury.TextMuted, fontSize = 12.sp)
    }
}

@Composable
private fun LegendBar(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.width(18.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Text(label, color = Luxury.TextMuted, fontSize = 12.sp)
    }
}

// --- lista dnia (plansze 1, 1b, 1c, 1e) ---

/** From this many events the list splits into "Twoje" and "Pozostali" (B2). */
private const val SPLIT_FROM = 6

@Composable
internal fun DayList(ui: CalendarUi, day: CalendarDay, onToggleTrip: (String, Boolean) -> Unit, onFoldOthers: () -> Unit) {
    LuxurySectionTitle(day.date.longTitle().uppercase())
    val trips = tripsOn(day)
    val events = day.events.filter { !it.multiDay }
    val count = events.size + day.activities.size
    if (day.holiday == null && day.breaks.isEmpty() && trips.isEmpty() && count == 0) {
        Text("Nic zaplanowanego.", color = Luxury.Quiet, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp))
        return
    }
    if (day.holiday != null || day.breaks.isNotEmpty() || trips.isNotEmpty()) {
        LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
            TopLines(ui, day)
            if (trips.size > MAX_LANES) {
                Text("${trips.size} wyjazdy naraz — na pasku w kalendarzu najwyżej $MAX_LANES. Zaznacz, które.", color = Luxury.Quiet, fontSize = 12.sp, lineHeight = 16.sp,
                    modifier = Modifier.padding(vertical = 6.dp))
            }
            val shown = barPieces(listOf(day), ui.settings.barTrips).map { it.occurrence.event.id }.toSet()
            trips.forEach { trip ->
                EventRow(ui, trip, check = if (trips.size > MAX_LANES) TripCheck(trip.event.id in shown, enabled = trip.event.id in shown || shown.size < MAX_LANES) else null,
                    onCheck = { onToggleTrip(trip.event.id, it) })
            }
        }
    }
    if (count == 0) return
    val mine = events.filter { ui.mine(it) } to day.activities.filter { ui.mine(it) }
    if (count >= SPLIT_FROM) {
        LuxurySectionTitle("TWOJE · ${mine.first.size + mine.second.size}")
        if (mine.first.size + mine.second.size > 0) EventCard(ui, mine.first, mine.second)
        val others = events - mine.first.toSet() to day.activities - mine.second.toSet()
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onFoldOthers),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LuxurySectionTitle("POZOSTALI · ${others.first.size + others.second.size}", modifier = Modifier.weight(1f))
            Icon(if (ui.settings.othersFolded) AppIcons.Forward else AppIcons.ExpandMore, contentDescription = if (ui.settings.othersFolded) "Rozwiń" else "Zwiń", tint = Luxury.GoldText)
        }
        if (!ui.settings.othersFolded) EventCard(ui, others.first, others.second)
    } else {
        EventCard(ui, events, day.activities)
    }
}

/** The holiday and the breaks of a day: grey lines with a tag, each kind on its own line (1c). */
@Composable
private fun TopLines(ui: CalendarUi, day: CalendarDay) {
    // Plansza 6.3: the lines lead to their details ("›").
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { ui.onLines(day.date) }) {
    day.holiday?.let { TagLine("ŚWIĘTO", HolidayColor, it.name) }
    day.breaks.forEach { line ->
        val names = ui.studentNames()
        val text = if (line.dayOff != null && line.to != line.from) "${line.name} ${range(line.from, line.to)}" else line.name
        TagLine(if (line.dayOff != null) "WOLNE" else "PRZERWA", BreakColor, text + if (names.isNotEmpty()) " · $names" else "")
    }
    }
}

@Composable
private fun TagLine(tag: String, color: Color, text: String) {
    Row(modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tag(tag, color)
        Text(text, color = Luxury.Quiet, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(AppIcons.Forward, contentDescription = null, tint = Luxury.GoldText, modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun Tag(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(7.dp)).background(color.copy(alpha = 0.15f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
        // B-041: always one line ("czeka na / zatwierdzenie" at a bigger font), a bit smaller when it does not fit.
        Text(text, color = color, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, maxLines = 1, softWrap = false,
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 10.sp, stepSize = 0.5.sp))
    }
}

@Composable
private fun EventCard(ui: CalendarUi, events: List<EventOccurrence>, activities: List<ActivityOccurrence>) {
    // One list by time: all-day first, then by the hour.
    val rows: List<Pair<String, @Composable () -> Unit>> =
        events.map { (if (it.values.allDay) "" else it.values.startTime.orEmpty()) to @Composable { EventRow(ui, it) } } +
            activities.map { it.activity.startTime to @Composable { ActivityRow(ui, it) } }
    LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
        rows.sortedBy { it.first }.forEach { it.second() }
    }
}

internal data class TripCheck(val on: Boolean, val enabled: Boolean)

@Composable
internal fun EventRow(ui: CalendarUi, o: EventOccurrence, check: TripCheck? = null, onCheck: (Boolean) -> Unit = {}) {
    val v = o.values
    val time = when {
        o.multiDay -> range(o.start, o.end)
        v.allDay -> "cały dzień"
        else -> v.startTime.orEmpty()
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp))
            .clickable { ui.onOpen(o) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Plansza 5.1 (Michał 07.12: no frame): waiting for approval = a dimmed row + the tag.
        val waits = o.event.pending
        val timeColor = if (waits) Luxury.Faint else Luxury.TextMuted
        // B-039: a trip's dates ("11–14.12") stay on one line, a bit smaller when they do not fit.
        if (o.multiDay) Text(time, modifier = Modifier.width(56.dp), color = timeColor, maxLines = 1, softWrap = false,
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = 0.5.sp))
        else Text(time, modifier = Modifier.width(56.dp), color = timeColor, fontSize = 12.sp, lineHeight = 15.sp)
        Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (o.multiDay) Box(Modifier.width(18.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(ui.color(o)))
                // 2.2: by categories, the category's dot before the title (the avatars stay).
                else if (ui.settings.colorBy == ColorBy.CATEGORIES) Box(Modifier.size(9.dp).clip(CircleShape).background(ui.color(o)))
                Text(v.title, color = if (waits || (check != null && !check.enabled)) Luxury.Quiet else Luxury.Text, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                // 0.8.3, plansza 17 ekran 5: added in the group's Google calendar.
                if (o.event.createdBy == pl.ambif.ambify.shared.GoogleCalendar.AUTHOR) Tag("z Google", Luxury.Info)
            }
            val sub = listOfNotNull(v.place).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, color = Luxury.Quiet, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            when {
                o.event.pending -> Tag("czeka na zatwierdzenie", Luxury.TextMuted)
                o.event.id in ui.waiting -> Tag("czeka na wysłanie", Luxury.GoldText)
            }
        }
        Avatars(ui, o)
        if (check != null) TripBox(check, onCheck)
    }
}

@Composable
private fun TripBox(check: TripCheck, onCheck: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier = Modifier.size(44.dp).clip(shape).clickable(enabled = check.enabled) { onCheck(!check.on) }
            .semantics { contentDescription = if (check.on) "Na pasku — stuknij, aby zdjąć" else if (check.enabled) "Nie na pasku — stuknij, aby dodać" else "Najpierw odznacz jeden z dwóch" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(24.dp).clip(shape)
                .then(if (check.on) Modifier.background(Luxury.GoldFill) else Modifier.border(2.dp, if (check.enabled) Luxury.GoldDeep else Luxury.Outline, shape)),
            contentAlignment = Alignment.Center,
        ) { if (check.on) Icon(AppIcons.Check, contentDescription = null, tint = Luxury.OnGold, modifier = Modifier.size(16.dp)) }
    }
}

@Composable
private fun ActivityRow(ui: CalendarUi, a: ActivityOccurrence) {
    val student = ui.data.students.firstOrNull { it.id == a.activity.studentId }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .then(ui.onActivity?.let { open -> Modifier.clickable(onClickLabel = "Otwórz w Planie lekcji") { open(a) } } ?: Modifier),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(a.activity.startTime, modifier = Modifier.width(56.dp), color = Luxury.TextMuted, fontSize = 12.sp)
        Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(a.activity.name, color = Luxury.Text, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                a.activity.place?.let { Text(it, color = Luxury.Quiet, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Tag("ZAJĘCIA", Luxury.TextMuted)
            }
        }
        val name = student?.name.orEmpty()
        MiniAvatar(name.take(1), ui.color(a), name)
    }
}

@Composable
private fun Avatars(ui: CalendarUi, o: EventOccurrence) {
    val people = ui.people(o)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (people == null) MiniAvatar("W", EveryoneHue, "wszyscy")
        else {
            people.take(3).forEach { MiniAvatar(it.name.take(1), ui.memberColor(it.id), it.name) }
            if (people.size > 3) MiniAvatar("+${people.size - 3}", Luxury.Outline, "i jeszcze ${people.size - 3}")
        }
    }
}

@Composable
private fun MiniAvatar(text: String, color: Color, label: String) {
    Box(
        modifier = Modifier.size(24.dp).clip(CircleShape).background(color).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Luxury.OnPastel, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
}

/** 1b.2: "‹ Pt, 27 listopada › ▲" pinned under the title while the grid is out of the screen. */
@Composable
private fun PinnedDayBar(day: LocalDate, onDay: (Int) -> Unit, onUp: () -> Unit, modifier: Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Luxury.PopupBrush).border(1.dp, Luxury.Outline, RoundedCornerShape(22.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onDay(-1) }) { Icon(AppIcons.Back, contentDescription = "Poprzedni dzień", tint = Luxury.GoldText) }
        Text("${WEEKDAYS_ABBR[day.dayOfWeek.value - 1]}, ${day.dayOfMonth} ${MONTHS_OF[day.monthValue - 1]}", modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
            color = Luxury.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        IconButton(onClick = { onDay(1) }) { Icon(AppIcons.Forward, contentDescription = "Następny dzień", tint = Luxury.GoldText) }
        IconButton(onClick = onUp) { Icon(AppIcons.Up, contentDescription = "Wróć do siatki", tint = Luxury.GoldText) }
    }
}

// --- Tydzień ---

/** At most this many events per day in the Week; the rest as "+ N kolejnych ›" (1c.4). */
private const val WEEK_LINES = 3

@Composable
private fun WeekView(ui: CalendarUi, selected: LocalDate, onSelect: (LocalDate) -> Unit, onOpenDay: (LocalDate) -> Unit) {
    val weekStart = ui.settings.weekStart.coerceIn(1, 7)
    val first = selected.minusDays(((selected.dayOfWeek.value - weekStart + 7) % 7).toLong())
    val last = first.plusDays(6)
    val title = if (first.month == last.month) "${first.dayOfMonth}–${last.dayOfMonth} ${MONTHS_OF[last.monthValue - 1]}"
    else "${first.dayOfMonth} ${MONTHS_OF[first.monthValue - 1]} – ${last.dayOfMonth} ${MONTHS_OF[last.monthValue - 1]}"
    NavRow(title, { onSelect(selected.minusWeeks(1)) }, { onSelect(selected.plusWeeks(1)) }, "Poprzedni tydzień", "Następny tydzień") { onSelect(ui.today) }
    // Michał 07.12: weeks slide under the finger too, like the months.
    val selectedNow = rememberUpdatedState(selected)
    val base = remember(weekStart) { ui.today.minusDays(((ui.today.dayOfWeek.value - weekStart + 7) % 7).toLong()) }
    fun pageOf(start: LocalDate) = WEEK_PAGES / 2 + java.time.temporal.ChronoUnit.WEEKS.between(base, start).toInt()
    fun startOf(page: Int) = base.plusWeeks((page - WEEK_PAGES / 2).toLong())
    val pager = rememberPagerState(initialPage = pageOf(first)) { WEEK_PAGES }
    LaunchedEffect(first) { if (pager.currentPage != pageOf(first)) pager.animateScrollToPage(pageOf(first)) }
    LaunchedEffect(pager, base) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val now = selectedNow.value
            val shift = java.time.temporal.ChronoUnit.WEEKS.between(base, now.minusDays(((now.dayOfWeek.value - weekStart + 7) % 7).toLong())).toInt() + WEEK_PAGES / 2
            if (page != shift) onSelect(now.plusWeeks((page - shift).toLong()))
        }
    }
    HorizontalPager(state = pager, verticalAlignment = Alignment.Top, pageSpacing = 16.dp, modifier = Modifier.fillMaxWidth().animateContentSize()) { page ->
        val start = startOf(page)
        val days = remember(ui.data, ui.settings, start) { ui.days(start, start.plusDays(6)) }
        LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
            days.forEachIndexed { index, day ->
                // B-044 (Michał 07.12: „subtelne, nie dochodzące do końca”): a thin line between days, starting after
                // the date column (40 + 10 dp) and ending short of the right edge.
                if (index > 0) Box(Modifier.padding(start = 50.dp, end = 24.dp).fillMaxWidth().height(1.dp).background(Luxury.Faint.copy(alpha = 0.35f)))
                WeekDayRow(ui, day) { onOpenDay(day.date) }
            }
        }
    }
}

/** Weeks reachable by swiping: about 40 years each way. */
private const val WEEK_PAGES = 4000

@Composable
private fun WeekDayRow(ui: CalendarUi, day: CalendarDay, onOpen: () -> Unit) {
    val today = day.date == ui.today
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).then(if (today) Modifier.background(Luxury.GoldBase.copy(alpha = 0.06f)) else Modifier)
            .clickable(onClick = onOpen).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.width(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${day.date.dayOfMonth}", fontSize = 18.sp, fontWeight = if (day.holiday != null) FontWeight.Bold else FontWeight.Medium,
                color = when { today -> Luxury.GoldText; day.holiday != null -> HolidayColor; day.date.dayOfWeek.value >= 6 -> Luxury.TextMuted; else -> Luxury.Text })
            Text(WEEKDAYS_SHORT[day.date.dayOfWeek.value - 1] + if (today) "\nDZIŚ" else "", fontSize = 11.sp, color = if (today) Luxury.GoldText else Luxury.Quiet, textAlign = TextAlign.Center)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            day.holiday?.let { Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Tag("ŚWIĘTO", HolidayColor); SmallLine(it.name) } }
            day.breaks.forEach { b -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Tag(if (b.dayOff != null) "WOLNE" else "PRZERWA", BreakColor); SmallLine(b.name) } }
            tripsOn(day).forEach { DotLine(ui.color(it), "${it.values.title} ${range(it.start, it.end)}") }
            val items = day.events.filter { !it.multiDay }.map { o -> (if (o.values.allDay) "" else o.values.startTime.orEmpty()) to (ui.color(o) to listOfNotNull(o.values.startTime.takeIf { !o.values.allDay }, o.values.title).joinToString(" ")) } +
                day.activities.map { a -> a.activity.startTime to (ui.color(a) to "${a.activity.startTime} ${a.activity.name}") }
            items.sortedBy { it.first }.take(WEEK_LINES).forEach { (_, it) -> DotLine(it.first, it.second) }
            if (items.size > WEEK_LINES) Text("+ ${items.size - WEEK_LINES} ${kolejnych(items.size - WEEK_LINES)} ›", color = Luxury.GoldText, fontSize = 13.sp)
            if (items.isEmpty() && day.holiday == null && day.breaks.isEmpty() && tripsOn(day).isEmpty()) Text("—", color = Luxury.Faint, fontSize = 13.sp)
        }
    }
}

private fun kolejnych(n: Int) = when {
    n == 1 -> "kolejne"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "kolejne"
    else -> "kolejnych"
}

@Composable
private fun SmallLine(text: String) = Text(text, color = Luxury.Quiet, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun DotLine(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text, color = Luxury.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// --- Agenda ---

@Composable
private fun AgendaView(ui: CalendarUi, onOpenDay: (LocalDate) -> Unit) {
    var length by rememberSaveable { mutableIntStateOf(60) }
    val days = remember(ui.data, ui.settings, length) {
        ui.days(ui.today, ui.today.plusDays(length - 1L)).filter { it.holiday != null || it.breaks.isNotEmpty() || it.events.isNotEmpty() || it.activities.isNotEmpty() }
    }
    if (days.isEmpty()) Text("Nic zaplanowanego w najbliższych tygodniach.", color = Luxury.Quiet, fontSize = 14.sp)
    days.forEach { day ->
        val prefix = when (day.date) { ui.today -> "DZIŚ · "; ui.today.plusDays(1) -> "JUTRO · "; else -> "" }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpenDay(day.date) }.padding(vertical = 4.dp)) {
            LuxurySectionTitle(prefix + "${WEEKDAYS[day.date.dayOfWeek.value - 1].uppercase()} ${day.date.dayMonth()}")
        }
        LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
            TopLines(ui, day)
            // A multi-day event once, on its first day in the agenda (plansza 6.2).
            tripsOn(day).filter { it.start == day.date || day.date == ui.today }.forEach { EventRow(ui, it) }
            val rows: List<Pair<String, @Composable () -> Unit>> =
                day.events.filter { !it.multiDay }.map { (if (it.values.allDay) "" else it.values.startTime.orEmpty()) to @Composable { EventRow(ui, it) } } +
                    day.activities.map { it.activity.startTime to @Composable { ActivityRow(ui, it) } }
            rows.sortedBy { it.first }.forEach { it.second() }
        }
    }
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, Luxury.Outline, RoundedCornerShape(22.dp))
            .clickable { length += 60 },
        contentAlignment = Alignment.Center,
    ) { Text("Pokaż dalej", color = Luxury.Text, fontSize = 14.sp) }
}

// --- Dzień ---

private val HourHeight = 56.dp

@Composable
private fun DayView(ui: CalendarUi, selected: LocalDate, onSelect: (LocalDate) -> Unit) {
    val title = selected.longTitle().replaceFirstChar { it.uppercase() }
    NavRow(title, { onSelect(selected.minusDays(1)) }, { onSelect(selected.plusDays(1)) }, "Poprzedni dzień", "Następny dzień") { onSelect(ui.today) }
    val day = remember(ui.data, ui.settings, selected) { ui.day(selected) }
    val allDay = day.events.filter { it.multiDay || it.values.allDay }
    if (day.holiday != null || day.breaks.isNotEmpty() || allDay.isNotEmpty()) {
        LuxurySectionTitle("CAŁY DZIEŃ")
        LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
            TopLines(ui, day)
            allDay.forEach { EventRow(ui, it) }
        }
    }
    val blocks = day.events.filter { !it.multiDay && !it.values.allDay }.mapNotNull { o ->
        val start = o.values.startTime?.let(::minutes) ?: return@mapNotNull null
        val end = o.values.endTime?.let(::minutes)?.takeIf { it > start } ?: (start + 60)
        Block(start, end, ui.color(o), o.values.title, ui.people(o)?.joinToString(", ") { it.name } ?: "wszyscy") { ui.onOpen(o) }
    } + day.activities.mapNotNull { a ->
        val start = minutes(a.activity.startTime) ?: return@mapNotNull null
        val end = minutes(a.activity.endTime)?.takeIf { it > start } ?: (start + 60)
        Block(start, end, ui.color(a), a.activity.name, "zajęcia", ui.onActivity?.let { open -> { open(a) } })
    }
    if (blocks.isEmpty() && allDay.isEmpty() && day.holiday == null && day.breaks.isEmpty()) {
        Text("Nic zaplanowanego.", color = Luxury.Quiet, fontSize = 14.sp)
        return
    }
    if (blocks.isEmpty()) return
    // From an hour before the first event (or before now, on today), as on plansza 1 D.
    val nowHour = if (selected == ui.today) LocalTime.now().hour else 24
    val firstHour = (minOf(blocks.minOf { it.start } / 60, nowHour) - 1).coerceIn(0, 22)
    val hours = (firstHour..23).toList()
    val columns = columnsOf(blocks)
    val now = if (selected == ui.today) LocalTime.now().let { it.hour * 60 + it.minute } else null
    LuxuryCard(contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), spacing = 0.dp) {
        Box(modifier = Modifier.fillMaxWidth().height(HourHeight * hours.size)) {
            hours.forEachIndexed { i, h ->
                Row(Modifier.offset(y = HourHeight * i).fillMaxWidth()) {
                    Text("$h:00", color = Luxury.Faint, fontSize = 10.sp, modifier = Modifier.width(40.dp))
                    Box(Modifier.weight(1f).padding(top = 6.dp).height(1.dp).background(Luxury.Outline))
                }
            }
            Box(Modifier.fillMaxSize().padding(start = 44.dp)) {
                val total = (columns.maxOfOrNull { it.second } ?: 0) + 1
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    val width = maxWidth / total
                    columns.forEach { (block, col) ->
                        val top = HourHeight * ((block.start - firstHour * 60) / 60f)
                        val height = (HourHeight * ((block.end - block.start) / 60f)).coerceAtLeast(26.dp)
                        Column(
                            modifier = Modifier.offset(x = width * col, y = top + 6.dp).width(width - 3.dp).height(height - 2.dp)
                                .clip(RoundedCornerShape(10.dp)).background(block.color)
                                .then(block.onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(block.title, color = Luxury.OnPastel, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(block.who, color = Luxury.OnPastel.copy(alpha = 0.75f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            now?.takeIf { it >= firstHour * 60 }?.let { minute ->
                Box(Modifier.offset(y = HourHeight * ((minute - firstHour * 60) / 60f) + 6.dp).padding(start = 38.dp).fillMaxWidth().height(2.dp).background(Luxury.GoldText))
            }
        }
    }
}

/** B-043 (0.8.1): [onClick] — an event opens its details, an extra activity its form in the Plan lekcji. */
private data class Block(val start: Int, val end: Int, val color: Color, val title: String, val who: String, val onClick: (() -> Unit)? = null)

private fun minutes(time: String): Int? = runCatching { LocalTime.parse(time).let { it.hour * 60 + it.minute } }.getOrNull()

/** Overlapping blocks side by side: each gets a column index; the width is the day divided by the most columns. */
private fun columnsOf(blocks: List<Block>): List<Pair<Block, Int>> {
    val placed = mutableListOf<Pair<Block, Int>>()
    blocks.sortedWith(compareBy({ it.start }, { -it.end })).forEach { b ->
        val busy = placed.filter { (o, _) -> o.start < b.end && b.start < o.end }.map { it.second }.toSet()
        placed += b to generateSequence(0) { it + 1 }.first { it !in busy }
    }
    return placed
}
