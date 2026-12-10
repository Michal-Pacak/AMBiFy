package pl.ambif.ambify.features.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.coroutines.delay
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.core.session.SessionState
import pl.ambif.ambify.features.calendar.data.CalendarDay
import pl.ambif.ambify.features.calendar.data.CalendarFilter
import pl.ambif.ambify.features.calendar.data.CalendarPrefs
import pl.ambif.ambify.features.calendar.data.CalendarRepository
import pl.ambif.ambify.features.calendar.data.EventOccurrence
import pl.ambif.ambify.features.calendar.data.ActivityOccurrence
import pl.ambif.ambify.features.calendar.data.ExtraType
import pl.ambif.ambify.features.calendar.data.Viewer
import pl.ambif.ambify.features.calendar.data.days
import pl.ambif.ambify.features.home.SettingsFrame
import pl.ambif.ambify.features.home.WidgetHeader
import pl.ambif.ambify.features.home.WidgetSettingsWindow
import pl.ambif.ambify.features.home.WidgetText
import pl.ambif.ambify.features.home.slotFor
import pl.ambif.ambify.features.lists.data.ListPeople
import pl.ambif.ambify.features.lists.data.SyncStatus
import pl.ambif.ambify.features.timetable.Chip
import pl.ambif.ambify.shared.AttentionLink
import pl.ambif.ambify.shared.DashboardWidget
import pl.ambif.ambify.shared.Member
import pl.ambif.ambify.shared.ModuleId
import pl.ambif.ambify.shared.WidgetHeight
import pl.ambif.ambify.shared.WidgetSlot
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

// --- Plansze 7 i 7b: the widgets "Kalendarz" and "Nadchodzące wydarzenia" ---

/** What the "Kalendarz" widget spans (plansza 7b); "Miesiąc" only at the whole width. */
internal enum class WidgetScope(val label: String) { DAY("Dzień"), WEEK("Tydzień"), MONTH("Miesiąc") }

/**
 * The settings of a Calendar widget, kept in [DashboardWidget.people] as short tokens (the server keeps only
 * `[A-Za-z0-9_-]`): "s-WEEK" the scope, "me" only me, "p-<id>" a person, "r-<id>" a role, "c-<id>" a hidden
 * category ("c--" = bez kategorii), "t-HOLIDAYS" a hidden fixed type. No person and no role = everyone.
 */
internal data class WidgetConfig(
    val scope: WidgetScope = WidgetScope.DAY,
    val onlyMe: Boolean = false,
    val people: Set<String> = emptySet(),
    val roles: Set<String> = emptySet(),
    val hiddenCategories: Set<String> = emptySet(),
    val hiddenTypes: Set<ExtraType> = emptySet(),
) {
    val everyone: Boolean get() = !onlyMe && people.isEmpty() && roles.isEmpty()

    fun encode(): List<String> = listOf("s-${scope.name}") + (if (onlyMe) listOf("me") else emptyList()) +
        people.map { "p-$it" } + roles.map { "r-$it" } + hiddenCategories.map { "c-$it" } + hiddenTypes.map { "t-${it.name}" }

    /** Is [member] among the chosen ("Czyje")? */
    fun chooses(member: Member?, me: String): Boolean = when {
        everyone -> true
        member == null -> false
        onlyMe -> member.id == me
        else -> member.id in people || member.role.id in roles
    }

    companion object {
        fun decode(tokens: List<String>): WidgetConfig = WidgetConfig(
            scope = tokens.firstOrNull { it.startsWith("s-") }?.let { t -> WidgetScope.entries.firstOrNull { it.name == t.drop(2) } } ?: WidgetScope.DAY,
            onlyMe = "me" in tokens,
            people = tokens.filter { it.startsWith("p-") }.map { it.drop(2) }.toSet(),
            roles = tokens.filter { it.startsWith("r-") }.map { it.drop(2) }.toSet(),
            hiddenCategories = tokens.filter { it.startsWith("c-") }.map { it.drop(2) }.toSet(),
            hiddenTypes = tokens.filter { it.startsWith("t-") }.mapNotNull { t -> ExtraType.entries.firstOrNull { it.name == t.drop(2) } }.toSet(),
        )
    }
}

/** The Calendar's copy and people, for the widgets (the same copy the module uses, so also offline). */
internal class WidgetData(val ui: CalendarUi, val roles: List<pl.ambif.ambify.shared.Role>, val me: String, val since: Long?)

@Composable
internal fun rememberWidgetData(): WidgetData? {
    val session = LocalAppSession.current
    val context = LocalContext.current
    val sessionState by session.state.collectAsState()
    val me = (sessionState as? SessionState.SignedIn)?.me ?: return null
    val communityId = me.communityId ?: return null
    val repo = remember(communityId) { CalendarRepository.of(context, session.api, communityId) }
    val state by repo.state.collectAsState()
    val people by repo.people.collectAsState()
    val status by repo.status.collectAsState()
    val prefs = remember(communityId) { CalendarPrefs.load(context, communityId) }
    LaunchedEffect(repo) {
        if (people.members.isEmpty()) runCatching {
            repo.refreshPeople {
                val family = session.api.family()
                ListPeople(family.members, session.api.modules().features, me.id, family.roles)
            }
        }
        // Several widgets share the copy: at most one refresh a minute.
        while (true) {
            if (System.currentTimeMillis() - (repo.state.value.syncedAt ?: 0L) > 60_000) repo.sync()
            delay(5 * 60_000L)
        }
    }
    val ui = CalendarUi(state.view, people.members, Viewer(me.id, me.role?.id), prefs.copy(filter = CalendarFilter()), state.waitingIds, LocalDate.now())
    val offline = status is SyncStatus.Offline || status is SyncStatus.Failed
    return WidgetData(ui, people.roles, me.id, if (offline) state.syncedAt else null)
}

/** One line of a widget: an event or an activity of a day. */
private class Row1(val time: String, val title: String, val color: Color, val mine: Boolean, val link: AttentionLink, val start: LocalTime?, val end: LocalTime?)

/** A day with the widget's "Czyje" and types applied. */
private fun WidgetData.day(config: WidgetConfig, day: CalendarDay): CalendarDay = day.copy(
    holiday = day.holiday.takeIf { ExtraType.HOLIDAYS !in config.hiddenTypes },
    breaks = if (ExtraType.BREAKS in config.hiddenTypes) emptyList() else day.breaks,
    events = day.events.filter { o ->
        (o.values.categoryId ?: CalendarFilter.NO_CATEGORY) !in config.hiddenCategories &&
            (config.everyone || o.values.forAll || CalendarFilter.peopleOf(o, ui.members).any { config.chooses(it, me) })
    },
    activities = if (ExtraType.ACTIVITIES in config.hiddenTypes) emptyList() else day.activities.filter { a ->
        val memberId = ui.data.students.firstOrNull { it.id == a.activity.studentId }?.memberId
        config.chooses(ui.members.firstOrNull { it.id == memberId }, me)
    },
)

private fun WidgetData.days(config: WidgetConfig, from: LocalDate, to: LocalDate): List<CalendarDay> = ui.data.days(from, to).map { day(config, it) }

private fun parse(t: String?): LocalTime? = t?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

private fun WidgetData.rows(day: CalendarDay): List<Row1> {
    val events = day.events.map { o ->
        val time = when { o.multiDay -> "dzień"; o.values.allDay -> "dzień"; else -> o.values.startTime.orEmpty() }
        Row1(time, o.values.title, ui.color(o), ui.mine(o), AttentionLink(ModuleId.CALENDAR, o.event.id, o.date.toString()),
            if (o.multiDay || o.values.allDay) null else parse(o.values.startTime), if (o.multiDay || o.values.allDay) null else parse(o.values.endTime))
    }
    val activities = day.activities.map { a ->
        Row1(a.activity.startTime, a.activity.name, ui.color(a), ui.mine(a), AttentionLink(ModuleId.CALENDAR, date = day.date.toString()),
            parse(a.activity.startTime), parse(a.activity.endTime))
    }
    return (events + activities).sortedWith(compareBy({ it.start != null }, { it.start }))
}

private fun shortDay(date: LocalDate): String = listOf("pn.", "wt.", "śr.", "czw.", "pt.", "sob.", "ndz.")[date.dayOfWeek.value - 1] + " ${date.dayMonth()}"
private val WEEK_SHORT = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd")

private fun who(config: WidgetConfig, data: WidgetData?): String = when {
    config.everyone -> "wszyscy"
    config.onlyMe -> "tylko ja"
    else -> (data?.ui?.members.orEmpty().filter { it.id in config.people }.map { it.name.substringBefore(' ') } +
        data?.roles.orEmpty().filter { it.id in config.roles }.map { "rola ${it.name}" }).joinToString(", ").ifEmpty { "wybrane osoby" }
}

private fun count(height: WidgetHeight, small: Int, medium: Int, large: Int) = when (height) {
    WidgetHeight.SMALL -> small
    WidgetHeight.MEDIUM -> medium
    WidgetHeight.LARGE -> large
}

@Composable
private fun Note(text: String) = Text(text, fontSize = 12.sp, color = Luxury.TextMuted, modifier = Modifier.padding(vertical = 4.dp))

/** Plansza 7b.4: without the server, the time of the copy. */
@Composable
private fun Offline(since: Long?) {
    if (since == null) return
    val t = java.time.Instant.ofEpochMilli(since).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(Luxury.GoldBase.copy(alpha = 0.08f))
            .border(1.dp, Luxury.GoldBase.copy(alpha = 0.35f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
    ) { Text("bez sieci · stan z ${t.hour}:%02d".format(t.minute), fontSize = 12.sp, color = Luxury.GoldText) }
}

@Composable
private fun Marker(mine: Boolean?, size: Dp = 8.dp) {
    // B-042 (wariant A): 8 dp; mine = a full gold dot, only others = a grey ring — clearly different.
    when (mine) {
        true -> Box(Modifier.size(size).clip(CircleShape).background(Luxury.GoldText))
        false -> Box(Modifier.size(size).clip(CircleShape).border(1.5.dp, Luxury.Quiet, CircleShape))
        null -> Spacer(Modifier.size(size))
    }
}

@Composable
private fun ListRow(row: Row1, timeWidth: Dp, interactive: Boolean, onOpen: (AttentionLink?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 32.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = interactive) { onOpen(row.link) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(row.time, modifier = Modifier.width(timeWidth), color = Luxury.TextMuted, maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 0.5.sp))
        Box(Modifier.size(8.dp).clip(CircleShape).background(row.color))
        Text(row.title, fontSize = WidgetText.Item, color = Luxury.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun More(n: Int, interactive: Boolean, onClick: () -> Unit) {
    if (n <= 0) return
    Text(
        "+ $n ${kolejnych2(n)} ›", fontSize = 12.sp, color = Luxury.GoldText,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = interactive, onClick = onClick).padding(vertical = 6.dp),
    )
}

private fun kolejnych2(n: Int) = if (n == 1 || (n % 10 in 2..4 && n % 100 !in 12..14)) "kolejne" else "kolejnych"

/** The grey line of a day's holiday and breaks (as on the day list, plansza 6). */
private fun linesOf(day: CalendarDay): String? =
    (listOfNotNull(day.holiday?.let { "${it.name} · święto" }) + day.breaks.map { if (it.dayOff != null) "${it.name} · wolne" else "${it.name} · przerwa" })
        .joinToString(" · ").ifEmpty { null }

// --- "Kalendarz" ---

@Composable
internal fun CalendarWidget(widget: DashboardWidget, interactive: Boolean, onSettings: () -> Unit, onOpen: (AttentionLink?) -> Unit, modifier: Modifier = Modifier) {
    val data = rememberWidgetData()
    val config = WidgetConfig.decode(widget.people)
    val half = widget.slot != WidgetSlot.FULL
    val scope = if (half && config.scope == WidgetScope.MONTH) WidgetScope.WEEK else config.scope
    val today = LocalDate.now()
    val weekStart = (data?.ui?.settings?.weekStart ?: 1).coerceIn(1, 7)
    val first = today.minusDays(((today.dayOfWeek.value - weekStart + 7) % 7).toLong())
    val what = when (scope) {
        WidgetScope.DAY -> "Dziś, " + listOf("pon.", "wt.", "śr.", "czw.", "pt.", "sob.", "ndz.")[today.dayOfWeek.value - 1] + " ${today.dayOfMonth} ${MONTHS_OF[today.monthValue - 1]}"
        WidgetScope.WEEK -> if (half) "${first.dayMonth()}–${first.plusDays(6).dayMonth()}" else "Ten tydzień, ${range(first, first.plusDays(6))}"
        WidgetScope.MONTH -> "${MONTHS[today.monthValue - 1]} ${today.year}"
    }
    LuxuryCard(modifier = modifier, contentPadding = PaddingValues(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 10.dp), spacing = 0.dp) {
        WidgetHeader(
            module = "Kalendarz", name = null, interactive = interactive, onSettings = onSettings, onOpen = { onOpen(null) }, openLabel = "Otwórz Kalendarz",
            note = { Text("$what · ${who(config, data)}", fontSize = 12.sp, color = Luxury.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
        Column(Modifier.padding(end = 8.dp)) {
            if (data == null) { Note("Wczytywanie…"); return@Column }
            Offline(data.since)
            when (scope) {
                WidgetScope.DAY -> if (half) DayList(data, config, widget.height, interactive, onOpen) else DayTimeline(data, config, widget.height, interactive, onOpen)
                WidgetScope.WEEK -> if (half) WeekColumn(data, config, first, interactive, onOpen) else WeekRow(data, config, first, widget.height, interactive, onOpen)
                WidgetScope.MONTH -> MonthGrid(data, config, weekStart, interactive, onOpen)
            }
        }
    }
}

/** 7b.1 at half width (and 7b.4): today's events as a list. */
@Composable
private fun DayList(data: WidgetData, config: WidgetConfig, height: WidgetHeight, interactive: Boolean, onOpen: (AttentionLink?) -> Unit) {
    val today = LocalDate.now()
    val day = data.days(config, today, today).single()
    val rows = data.rows(day)
    val max = count(height, 2, 4, 7)
    if (rows.isEmpty()) { Note("Dziś nic nie zaplanowano."); return }
    rows.take(max).forEach { ListRow(it, 38.dp, interactive, onOpen) }
    More(rows.size - max, interactive) { onOpen(AttentionLink(ModuleId.CALENDAR, date = today.toString())) }
}

/** 7b.1 at the whole width: a short axis of hours from now, the gold line = now, blocks in the person's colour. */
@Composable
private fun DayTimeline(data: WidgetData, config: WidgetConfig, height: WidgetHeight, interactive: Boolean, onOpen: (AttentionLink?) -> Unit) {
    val now = LocalDateTime.now()
    val today = now.toLocalDate()
    val day = data.days(config, today, today).single()
    val rows = data.rows(day)
    // At most 300 dp (Dashboards.MAX_HEIGHT_DP): 6 hours of 40 dp on "Duża".
    val hours = count(height, 3, 4, 6)
    val startHour = now.hour.coerceAtMost(24 - hours)
    val from = LocalTime.of(startHour, 0)
    val untilMinutes = (startHour + hours) * 60
    val allDay = rows.filter { it.start == null }
    val timed = rows.filter { it.start != null && (it.end ?: it.start!!.plusHours(1)).let { e -> e.isAfter(from) || e == LocalTime.MIDNIGHT } }
    val inWindow = timed.filter { it.start!!.hour * 60 + it.start.minute < untilMinutes }
    val later = timed.size - inWindow.size
    // Michał 07.12: one line for what lasts all day (events, holiday, breaks), tap = the day in the Calendar.
    val whole = allDay.map { it.title } + listOfNotNull(day.holiday?.name) + day.breaks.map { it.name }
    // Michał 07.12: "Cały dzień:" as a label, the names after it in the events' own style.
    if (whole.isNotEmpty()) Text(
        androidx.compose.ui.text.buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(color = Luxury.Quiet, fontSize = 12.sp)) { append("Cały dzień:  ") }
            withStyle(androidx.compose.ui.text.SpanStyle(color = Luxury.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)) { append(whole.joinToString(", ")) }
        },
        maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = interactive) { onOpen(AttentionLink(ModuleId.CALENDAR, date = today.toString())) }
            .padding(vertical = 4.dp),
    )
    if (timed.isEmpty() && whole.isEmpty()) { Note("Dziś nic więcej nie zaplanowano."); return }
    val hourHeight = 40.dp
    // Blocks that overlap share the width (lanes); a block alone keeps the whole width (Michał 07.12).
    val lanes = mutableListOf<Int>()
    val groupLanes = mutableListOf<Int>()
    var laneEnds = mutableListOf<Int>()
    var groupStart = 0
    var groupEnd = -1
    inWindow.forEachIndexed { i, r ->
        val s = r.start!!.hour * 60 + r.start.minute
        // By the drawn size: a short event is drawn as tall as 45 minutes (30 dp), so it must not cover the next one.
        val e = maxOf(r.end?.let { it.hour * 60 + it.minute }?.takeIf { it > s } ?: (s + 60), s + 45)
        if (s >= groupEnd) {
            // A new group: the previous one is closed with its number of lanes.
            repeat(i - groupStart) { groupLanes += laneEnds.size.coerceAtLeast(1) }
            groupStart = i
            laneEnds = mutableListOf()
        }
        val lane = laneEnds.indexOfFirst { it <= s }.let { if (it < 0) { laneEnds += e; laneEnds.lastIndex } else { laneEnds[it] = e; it } }
        lanes += lane
        groupEnd = maxOf(groupEnd, e)
    }
    repeat(inWindow.size - groupStart) { groupLanes += laneEnds.size.coerceAtLeast(1) }
    val nowMinutes = now.hour * 60 + now.minute - startHour * 60
    BoxWithConstraints(Modifier.fillMaxWidth().height(hourHeight * hours + 8.dp).padding(top = 6.dp)) {
        val left = 48.dp
        val width = maxWidth - left
        (0 until hours).forEach { i ->
            Box(Modifier.offset(x = left - 4.dp, y = hourHeight * i).size(width + 4.dp, 1.dp).background(Luxury.Faint.copy(alpha = 0.35f)))
            // The hour's label gives way to "teraz" when it is close.
            if (kotlin.math.abs(nowMinutes - i * 60) > 25) Text("${startHour + i}:00", fontSize = 11.sp, color = Luxury.Quiet, modifier = Modifier.offset(y = hourHeight * i - 7.dp))
        }
        inWindow.forEachIndexed { i, r ->
            val s = (r.start!!.hour * 60 + r.start.minute - startHour * 60).coerceAtLeast(0)
            val e = ((r.end?.let { it.hour * 60 + it.minute }?.takeIf { it > r.start.hour * 60 + r.start.minute } ?: (r.start.hour * 60 + r.start.minute + 60)) - startHour * 60)
                .coerceAtMost(hours * 60)
            val top = hourHeight * (s / 60f)
            // Half an hour is 20 dp — too low for a line of text: at least 30 dp.
            val h = (hourHeight * ((e - s) / 60f)).coerceAtLeast(30.dp)
            val laneWidth = width / groupLanes[i]
            Box(
                Modifier.offset(x = left + laneWidth * lanes[i], y = top + 1.dp).size(laneWidth - 3.dp, h - 2.dp).clip(RoundedCornerShape(8.dp)).background(r.color)
                    .clickable(enabled = interactive) { onOpen(r.link) }.padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text("${r.time} ${r.title}", fontSize = 12.sp, color = Luxury.OnPastel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        // Michał 07.12: the gold line says what it is — "teraz" and the time, in the hours' column.
        if (nowMinutes in 0..hours * 60) {
            val y = hourHeight * (nowMinutes / 60f)
            Box(Modifier.offset(x = left - 4.dp, y = y - 1.dp).size(width + 4.dp, 2.dp).background(Luxury.GoldText))
            Box(Modifier.offset(x = left - 8.dp, y = y - 4.dp).size(8.dp).clip(CircleShape).background(Luxury.GoldText))
            Column(Modifier.offset(y = y - 13.dp).width(left - 10.dp)) {
                Text("teraz", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Luxury.GoldText, lineHeight = 10.sp)
                Text("%d:%02d".format(now.hour, now.minute), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Luxury.GoldLight, lineHeight = 12.sp)
            }
        }
    }
    if (later > 0) Text(
        "+ $later później ›", fontSize = 12.sp, color = Luxury.GoldText,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = interactive) { onOpen(AttentionLink(ModuleId.CALENDAR, date = today.toString())) }.padding(vertical = 6.dp),
    )
}

/** 7b.2: seven days side by side with ● / ○, the chosen day's events below (today at first). */
@Composable
private fun WeekRow(data: WidgetData, config: WidgetConfig, first: LocalDate, height: WidgetHeight, interactive: Boolean, onOpen: (AttentionLink?) -> Unit) {
    val today = LocalDate.now()
    var chosen by remember { mutableStateOf(today) }
    val days = data.days(config, first, first.plusDays(6))
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            days.forEach { day ->
                val rows = data.rows(day)
                val mine = when { rows.any { it.mine } -> true; rows.isNotEmpty() -> false; else -> null }
                val isToday = day.date == today
                Column(
                    Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = interactive) { chosen = day.date }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(WEEK_SHORT[day.date.dayOfWeek.value - 1].uppercase(), fontSize = 10.sp, color = Luxury.Quiet)
                    Box(
                        Modifier.size(26.dp).clip(CircleShape)
                            .then(if (isToday) Modifier.background(Luxury.GoldFill) else Modifier)
                            .then(if (day.date == chosen && !isToday) Modifier.border(1.5.dp, Luxury.GoldText, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${day.date.dayOfMonth}", fontSize = 14.sp, fontWeight = if (isToday || day.holiday != null) FontWeight.Bold else FontWeight.Medium,
                            color = when { isToday -> Luxury.OnGold; day.holiday != null -> HolidayColor; else -> Luxury.Text })
                    }
                    Marker(mine)
                }
            }
        }
    }
    // Breaks: the turquoise bar under the days, one piece over the days in a row (as in the big Calendar).
    if (days.any { it.breaks.isNotEmpty() }) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        days.forEachIndexed { i, day ->
            val on = day.breaks.isNotEmpty()
            val prev = i > 0 && days[i - 1].breaks.isNotEmpty()
            val next = i < 6 && days[i + 1].breaks.isNotEmpty()
            Box(
                Modifier.weight(1f).height(4.dp).padding(start = if (prev) 0.dp else 4.dp, end = if (next) 0.dp else 4.dp)
                    .clip(RoundedCornerShape(topStart = if (prev) 0.dp else 2.dp, bottomStart = if (prev) 0.dp else 2.dp, topEnd = if (next) 0.dp else 2.dp, bottomEnd = if (next) 0.dp else 2.dp))
                    .background(if (on) BreakColor else Color.Transparent),
            )
        }
    }
    // B-042 (plansza 4c, Michał 10.12): the height is a fixed number of rows — Mała 1, Średnia 3, Duża 5. When the chosen
    // day has fewer, the next days with something fill the rest, each under its own header ("JUTRO · PT 11.12").
    val max = count(height, 1, 3, 5)
    val day = days.first { it.date == chosen }
    val headers = height != WidgetHeight.SMALL
    val rows = data.rows(day)
    if (headers) DayHeader(chosen, today)
    linesOf(day)?.let { Text(it, fontSize = 12.sp, color = Luxury.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 2.dp)) }
    if (rows.isEmpty()) Note(if (chosen == today) "Dziś nic nie zaplanowano." else "${shortDay(chosen)} — nic nie zaplanowano.")
    rows.take(max).forEach { LuxuryDivider(); ListRow(it, 42.dp, interactive, onOpen) }
    if (rows.size > max) {
        More(rows.size - max, interactive) { onOpen(AttentionLink(ModuleId.CALENDAR, date = chosen.toString())) }
        return
    }
    var left = max - rows.size
    if (!headers || left <= 0) return
    data.days(config, chosen.plusDays(1), chosen.plusDays(NEXT_DAYS)).forEach { next ->
        if (left <= 0) return@forEach
        val more = data.rows(next)
        if (more.isEmpty()) return@forEach
        DayHeader(next.date, today)
        more.take(left).forEach { LuxuryDivider(); ListRow(it, 42.dp, interactive, onOpen) }
        left -= more.size.coerceAtMost(left)
    }
}

/** B-042: how far ahead the week widget looks for days to fill its rows. */
private const val NEXT_DAYS = 14L

/** B-042: "DZIŚ · CZW 10.12", "JUTRO · PT 11.12", "SOB 12.12" over a day's rows. */
@Composable
private fun DayHeader(date: LocalDate, today: LocalDate) {
    val name = listOf("PN", "WT", "ŚR", "CZW", "PT", "SOB", "ND")[date.dayOfWeek.value - 1] + " ${date.dayMonth()}"
    val prefix = when (date) { today -> "DZIŚ · "; today.plusDays(1) -> "JUTRO · "; else -> "" }
    Text(
        prefix + name, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Luxury.TextMuted,
        maxLines = 1, softWrap = false, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

/** 7b.2 at half width (7b.4): the 7 days one under another, the first own event and "+N". */
@Composable
private fun WeekColumn(data: WidgetData, config: WidgetConfig, first: LocalDate, interactive: Boolean, onOpen: (AttentionLink?) -> Unit) {
    val today = LocalDate.now()
    data.days(config, first, first.plusDays(6)).forEachIndexed { i, day ->
        if (i > 0) LuxuryDivider()
        val rows = data.rows(day)
        // A day's own events first, and single-day ones before trips (a trip would stand on every day).
        val shown = rows.sortedWith(compareBy({ !it.mine }, { it.start == null })).firstOrNull()
        Row(
            Modifier.fillMaxWidth().heightIn(min = 28.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = interactive) {
                onOpen(AttentionLink(ModuleId.CALENDAR, date = day.date.toString()))
            },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "${WEEK_SHORT[day.date.dayOfWeek.value - 1]} ${day.date.dayOfMonth}", modifier = Modifier.width(40.dp), maxLines = 1, softWrap = false, fontSize = 12.sp,
                fontWeight = if (day.date == today || day.holiday != null) FontWeight.Bold else FontWeight.Normal,
                color = when { day.date == today -> Luxury.GoldLight; day.holiday != null -> HolidayColor; else -> Luxury.TextMuted },
            )
            Marker(when { rows.any { it.mine } -> true; rows.isNotEmpty() -> false; else -> null })
            Text(
                listOfNotNull(shown?.title, (rows.size - 1).takeIf { it > 0 }?.let { "+$it" }).joinToString(" "),
                fontSize = 12.sp, color = Luxury.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 7b.3: the month, only at the whole width — 1–3 dots, from 4 the number in a circle, gold outline = yours. */
@Composable
private fun MonthGrid(data: WidgetData, config: WidgetConfig, weekStart: Int, interactive: Boolean, onOpen: (AttentionLink?) -> Unit) {
    val today = LocalDate.now()
    val month = YearMonth.from(today)
    val first = month.atDay(1).let { d -> d.minusDays(((d.dayOfWeek.value - weekStart + 7) % 7).toLong()) }
    val weeks = generateSequence(first) { it.plusWeeks(1) }.takeWhile { !it.isAfter(month.atEndOfMonth()) }.count()
    val days = data.days(config, first, first.plusDays(weeks * 7L - 1))
    Row(Modifier.fillMaxWidth()) {
        (0 until 7).forEach { i -> Text(WEEK_SHORT[(weekStart - 1 + i) % 7].uppercase(), fontSize = 10.sp, color = Luxury.Quiet, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
    }
    days.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            week.forEach { day ->
                val inMonth = YearMonth.from(day.date) == month
                val singles = data.ui.singles(day)
                val isToday = day.date == today
                Column(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = interactive) {
                        onOpen(AttentionLink(ModuleId.CALENDAR, date = day.date.toString()))
                    },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box(Modifier.padding(top = 2.dp).size(24.dp).clip(CircleShape).then(if (isToday) Modifier.background(Luxury.GoldFill) else Modifier), contentAlignment = Alignment.Center) {
                        Text("${day.date.dayOfMonth}", fontSize = 12.sp, fontWeight = if (isToday || (inMonth && day.holiday != null)) FontWeight.Bold else FontWeight.Normal,
                            color = when { isToday -> Luxury.OnGold; !inMonth -> Luxury.Faint; day.holiday != null -> HolidayColor; else -> Luxury.Text })
                    }
                    if (inMonth) when {
                        singles.size >= 4 -> {
                            val mine = singles.any { it.second }
                            Box(Modifier.size(width = 20.dp, height = 15.dp).clip(RoundedCornerShape(8.dp)).border(1.2.dp, if (mine) Luxury.GoldText else Luxury.Faint, RoundedCornerShape(7.dp)).padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    "${singles.size}", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = if (mine) Luxury.GoldLight else Luxury.Text,
                                    // Without the font's padding, or the digit does not fit the small pill.
                                    style = androidx.compose.ui.text.TextStyle(lineHeight = 9.sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
                                )
                            }
                        }
                        singles.isNotEmpty() -> Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            singles.forEach { (c, _) -> Box(Modifier.size(5.dp).clip(CircleShape).background(c)) }
                        }
                    }
                }
            }
        }
    }
}

// --- "Nadchodzące wydarzenia" ---

/** Plansza 7.1 / 7.4: the next events (Mała 1, Średnia 3, Duża 5), however far — no "how many days ahead". */
@Composable
internal fun EventsWidget(widget: DashboardWidget, interactive: Boolean, onSettings: () -> Unit, onOpen: (AttentionLink?) -> Unit, modifier: Modifier = Modifier) {
    val data = rememberWidgetData()
    val config = WidgetConfig.decode(widget.people)
    val half = widget.slot != WidgetSlot.FULL
    LuxuryCard(modifier = modifier, contentPadding = PaddingValues(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 10.dp), spacing = 0.dp) {
        WidgetHeader(
            // Michał 07.12: "Nadchodzące wydarzenia"; at half width the short "Nadchodzące" (as "Zajęcia").
            module = if (half) "Nadchodzące" else "Nadchodzące wydarzenia", name = null, interactive = interactive, onSettings = onSettings, onOpen = { onOpen(null) }, openLabel = "Otwórz Kalendarz",
            note = { Text(who(config, data), fontSize = 12.sp, color = Luxury.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
        Column(Modifier.padding(end = 8.dp)) {
            if (data == null) { Note("Wczytywanie…"); return@Column }
            Offline(data.since)
            val now = LocalDateTime.now()
            val today = now.toLocalDate()
            val max = count(widget.height, 1, 3, 5)
            val found = mutableListOf<Pair<LocalDate, Row1>>()
            val seen = mutableSetOf<String>()
            for (day in data.days(config, today, today.plusDays(90))) {
                linesOf(day)?.let { if (seen.add(it)) found += day.date to Row1("", it, BreakColor, false, AttentionLink(ModuleId.CALENDAR, date = day.date.toString()), null, null) }
                data.rows(day).forEach { r ->
                    // A trip shows once (on its first day ahead); today only what has not ended.
                    val key = r.link.eventId?.let { "$it|${if (r.start == null) "" else day}" }
                    val over = day.date == today && (r.end ?: r.start)?.isBefore(now.toLocalTime()) == true
                    if (!over && (key == null || seen.add(key))) found += day.date to r
                }
                if (found.size >= max) break
            }
            if (found.isEmpty()) { Note("Nic zaplanowanego w najbliższych tygodniach."); return@Column }
            found.take(max).forEachIndexed { i, (date, r) ->
                if (i > 0) LuxuryDivider()
                // At half width no weekday ("9.12 8:00"), or the date and time do not fit.
                val day = when (date) { today -> "dziś"; today.plusDays(1) -> "jutro"; else -> if (half) date.dayMonth() else shortDay(date) }
                val label = if (r.start != null) "$day ${r.time}" else day
                ListRow(Row1(label, r.title, r.color, r.mine, r.link, r.start, r.end), if (half) 62.dp else 84.dp, interactive, onOpen)
            }
        }
    }
}

// --- Settings (plansze 7.3, 7.4) ---

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CalendarWidgetSettings(widget: DashboardWidget, events: Boolean, frame: SettingsFrame, onSave: (DashboardWidget) -> Unit) {
    val data = rememberWidgetData()
    var config by remember(widget.id) {
        // A new "Nadchodzące wydarzenia" shows no holidays and breaks (plansza 7.4).
        mutableStateOf(WidgetConfig.decode(widget.people).let { if (events && frame.isNew && widget.people.isEmpty()) it.copy(hiddenTypes = setOf(ExtraType.HOLIDAYS, ExtraType.BREAKS)) else it })
    }
    var height by remember(widget.id) { mutableStateOf(widget.height) }
    var half by remember(widget.id) { mutableStateOf(widget.slot != WidgetSlot.FULL) }
    val shown = if (!events && half && config.scope == WidgetScope.MONTH) config.copy(scope = WidgetScope.WEEK) else config
    val draft = widget.copy(people = shown.encode(), height = height, slot = slotFor(widget, half))
    WidgetSettingsWindow(
        frame = frame, title = if (events) "Nadchodzące wydarzenia" else "Kalendarz", module = "Kalendarz",
        half = half, onHalf = { half = it }, height = height, onHeight = { height = it },
        heightNote = {
            if (events) when (it) {
                WidgetHeight.SMALL -> "Najbliższe wydarzenie."
                WidgetHeight.MEDIUM -> "3 najbliższe wydarzenia, choćby za tydzień."
                WidgetHeight.LARGE -> "5 najbliższych wydarzeń."
            } else when (shown.scope) {
                WidgetScope.DAY -> if (half) "Do ${count(it, 2, 4, 7)} wydarzeń z dziś." else "Oś ${count(it, 3, 4, 6)} godzin od teraz."
                WidgetScope.WEEK -> if (half) "7 dni jeden pod drugim." else "Pod tygodniem do ${count(it, 2, 4, 6)} wydarzeń wybranego dnia."
                WidgetScope.MONTH -> ""
            }
        },
        ready = true,
        heightFixed = when {
            events -> null
            shown.scope == WidgetScope.MONTH -> "Miesiąc ma stałą wysokość."
            shown.scope == WidgetScope.WEEK && half -> "Przy pół szerokości: 7 dni jeden pod drugim."
            else -> null
        },
        onSave = { onSave(draft) },
        preview = { if (events) EventsWidget(draft, false, {}, {}) else CalendarWidget(draft, false, {}, {}) },
    ) {
        if (!events) {
            LuxurySectionTitle("Zakres")
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).border(1.dp, Luxury.Outline, RoundedCornerShape(24.dp)).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                WidgetScope.entries.forEach { s ->
                    val enabled = !(half && s == WidgetScope.MONTH)
                    val on = s == shown.scope
                    Box(
                        Modifier.weight(1f).heightIn(min = 42.dp).clip(RoundedCornerShape(21.dp)).then(if (on) Modifier.background(Luxury.GoldFill) else Modifier)
                            .clickable(role = Role.RadioButton, enabled = enabled) { config = config.copy(scope = s) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(s.label, fontSize = 14.sp, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                            color = when { on -> Luxury.OnGold; enabled -> Luxury.TextMuted; else -> Luxury.Disabled.copy(alpha = 0.4f) })
                    }
                }
            }
            if (half) Text("Miesiąc tylko na całą szerokość.", fontSize = 12.sp, color = Luxury.TextMuted)
        }
        LuxurySectionTitle("Czyje")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Wszyscy", config.everyone) { config = config.copy(onlyMe = false, people = emptySet(), roles = emptySet()) }
            Chip("Tylko ja", config.onlyMe) { config = config.copy(onlyMe = true, people = emptySet(), roles = emptySet()) }
            data?.ui?.members.orEmpty().filter { it.id != data?.me }.forEach { m ->
                val on = m.id in config.people
                Chip(m.name.substringBefore(' '), on) { config = config.copy(onlyMe = false, people = if (on) config.people - m.id else config.people + m.id) }
            }
            if (data != null && data.roles.size > 1) data.roles.filterNot { it.owner }.forEach { r ->
                val on = r.id in config.roles
                Chip("Rola: ${r.name}", on) { config = config.copy(onlyMe = false, roles = if (on) config.roles - r.id else config.roles + r.id) }
            }
        }
        if (!events) Text("● — jest coś Twojego · ○ — tylko inni z wybranych", fontSize = 12.sp, color = Luxury.TextMuted)
        if (events) {
            LuxurySectionTitle("Typy")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (data?.ui?.data?.categories.orEmpty().map { it.id to it.name } + (CalendarFilter.NO_CATEGORY to "bez kategorii")).forEach { (id, name) ->
                    val on = id !in config.hiddenCategories
                    Chip(name, on) { config = config.copy(hiddenCategories = if (on) config.hiddenCategories + id else config.hiddenCategories - id) }
                }
                listOf(ExtraType.ACTIVITIES to "Zajęcia dodatkowe", ExtraType.HOLIDAYS to "Święta", ExtraType.BREAKS to "Przerwy szkolne").forEach { (t, name) ->
                    val on = t !in config.hiddenTypes
                    Chip(name, on) { config = config.copy(hiddenTypes = if (on) config.hiddenTypes + t else config.hiddenTypes - t) }
                }
            }
        }
    }
}
