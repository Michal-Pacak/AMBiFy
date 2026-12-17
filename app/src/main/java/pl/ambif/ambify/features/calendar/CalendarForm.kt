package pl.ambif.ambify.features.calendar

import pl.ambif.ambify.core.words.G
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch
import pl.ambif.ambify.features.account.ScreenTitle
import pl.ambif.ambify.features.timetable.DateDialog
import pl.ambif.ambify.features.timetable.FieldButton
import pl.ambif.ambify.features.timetable.LinkRow
import pl.ambif.ambify.features.timetable.RecurrenceDialog
import pl.ambif.ambify.features.timetable.ReminderDialog
import pl.ambif.ambify.features.timetable.TimeDialog
import pl.ambif.ambify.features.timetable.beforeLabel
import pl.ambif.ambify.features.timetable.describe
import pl.ambif.ambify.features.timetable.mode
import pl.ambif.ambify.shared.Action
import pl.ambif.ambify.shared.CalendarColors
import pl.ambif.ambify.shared.EventTarget
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.Me
import pl.ambif.ambify.shared.Member
import pl.ambif.ambify.shared.Mode
import pl.ambif.ambify.shared.Recurrence
import pl.ambif.ambify.shared.Reminder
import pl.ambif.ambify.shared.ReminderKind
import pl.ambif.ambify.shared.Role
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.ButtonRole
import pl.ambif.ambify.ui.components.FieldError
import pl.ambif.ambify.ui.components.MessageBar
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.icons.AppIcons
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxuryPopup
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

private fun LocalTime.hm(): String = "$hour:%02d".format(minute)
/** "08:05": what the server takes. */
private fun LocalTime.hhmm(): String = "%02d:%02d".format(hour, minute)
private fun LocalDate.short(): String = "${listOf("pn", "wt", "śr", "cz", "pt", "sb", "nd")[dayOfWeek.value - 1]} $dayOfMonth.%02d".format(monthValue)

/**
 * "Nowe wydarzenie" / "Zmień wydarzenie" (plansza 4). Only the title is required. [initial]: the values to start
 * from (an occurrence's own values when editing one day of a series). [onSave] gets what was typed; the screen asks
 * about the scope of a repeated event and queues the change.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EventForm(
    me: Me,
    members: List<Member>,
    roles: List<Role>,
    ui: CalendarUi,
    reminders: Boolean,
    initial: EventValues?,
    date: LocalDate,
    onBack: () -> Unit,
    onPremium: () -> Unit,
    onSave: (EventValues) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val start0 = initial?.startTime?.let(LocalTime::parse) ?: LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0)
    var title by rememberSaveable { mutableStateOf(initial?.title.orEmpty()) }
    var allDay by rememberSaveable { mutableStateOf(initial?.allDay ?: false) }
    var from by remember { mutableStateOf(initial?.startDate?.let(LocalDate::parse) ?: date) }
    var to by remember { mutableStateOf(initial?.endDate?.let(LocalDate::parse) ?: date) }
    var startTime by remember { mutableStateOf(start0) }
    var endTime by remember { mutableStateOf(initial?.endTime?.let(LocalTime::parse) ?: start0.plusHours(1)) }
    var rule by remember { mutableStateOf(initial?.recurrence ?: Recurrence()) }
    var place by rememberSaveable { mutableStateOf(initial?.place.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(initial?.description.orEmpty()) }
    var forAll by remember { mutableStateOf(initial?.forAll ?: false) }
    var forWho by remember { mutableStateOf(initial?.forWho ?: listOf(EventTarget(userId = me.id))) }
    var viewers by remember { mutableStateOf(initial?.viewers.orEmpty()) }
    var categoryId by remember { mutableStateOf(initial?.categoryId) }
    var reminderList by remember { mutableStateOf(initial?.reminders.orEmpty()) }
    var picker by remember { mutableStateOf<String?>(null) }
    var editingReminder by remember { mutableStateOf<Int?>(null) }
    var tried by remember { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    val titleInView = remember { BringIntoViewRequester() }
    val whenInView = remember { BringIntoViewRequester() }
    val margin = Rect(0f, -180f, 1f, 160f)

    val ends = if (allDay) !to.isBefore(from) else to.isAfter(from) || (to == from && endTime.isAfter(startTime))
    // What saving needs, as the server will check it (plansza 5.1: a grey note, not a refusal, for "po zatwierdzeniu").
    val others = forAll || forWho.any { it.userId != me.id }
    val addMode = when {
        forAll -> me.mode(Action.CALENDAR_ADD_ALL)
        others -> me.mode(Action.CALENDAR_ADD_OTHERS)
        else -> me.mode(Action.CALENDAR_ADD_SELF)
    }
    val remindMode = if (reminderList.any { it.memberId != me.id }) me.mode(Action.CALENDAR_REMIND_OTHERS) else Mode.ALLOWED

    fun values() = EventValues(
        title = title.trim(),
        kind = initial?.kind ?: pl.ambif.ambify.shared.EventKind.EVENT,
        allDay = allDay,
        startDate = from.toString(),
        startTime = if (allDay) null else startTime.hhmm(),
        endDate = to.toString(),
        endTime = if (allDay) null else endTime.hhmm(),
        place = place.trim().ifBlank { null },
        description = description.trim().ifBlank { null },
        categoryId = categoryId,
        forAll = forAll,
        forWho = if (forAll) emptyList() else forWho,
        viewers = viewers,
        recurrence = rule,
        reminders = if (reminders) reminderList else emptyList(),
    )

    fun save() {
        tried = true
        when {
            title.isBlank() -> return run { scope.launch { titleInView.bringIntoView(margin); titleFocus.requestFocus() } }
            !ends -> return run { scope.launch { whenInView.bringIntoView(margin) } }
            addMode == Mode.DENIED || remindMode == Mode.DENIED -> return
        }
        onSave(values())
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle(if (initial == null) "Nowe wydarzenie" else "Zmień wydarzenie", "", onBack, help = pl.ambif.ambify.ui.help.Help.CALENDAR_FORM)
            LuxuryCard(contentPadding = PaddingValues(14.dp), spacing = 10.dp) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it }, label = { Text("Tytuł") }, singleLine = true,
                    isError = tried && title.isBlank(),
                    modifier = Modifier.fillMaxWidth().focusRequester(titleFocus).bringIntoViewRequester(titleInView),
                )
                if (tried && title.isBlank()) FieldError("Wpisz tytuł.")
            }
            LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), spacing = 4.dp, modifier = Modifier.bringIntoViewRequester(whenInView)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { allDay = !allDay }, verticalAlignment = Alignment.CenterVertically) {
                    Text("Cały dzień", fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Switch(allDay, { allDay = it }, colors = SwitchDefaults.colors(checkedThumbColor = Luxury.OnGold, checkedTrackColor = Luxury.GoldButton))
                }
                LuxuryDivider()
                DateTimeRow("Od", from, startTime, allDay, onDate = { picker = "from" }, onTime = { picker = "start" })
                DateTimeRow("Do", to, endTime, allDay, onDate = { picker = "to" }, onTime = { picker = "end" })
                if (tried && !ends) FieldError("Koniec musi być po początku.")
                LuxuryDivider()
                LinkRow("Powtarzanie", if (rule.frequency == Frequency.NONE) "nie" else describe(rule, from)) { picker = "rule" }
            }
            LuxuryCard(contentPadding = PaddingValues(14.dp), spacing = 10.dp) {
                OutlinedTextField(value = place, onValueChange = { place = it }, label = { Text("Miejsce (opcjonalnie)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Opis (opcjonalnie)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
            LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), spacing = 4.dp) {
                PeopleRow("Dla kogo", if (forAll) null else forWho, members, roles, ui, me.id, whole = "Wszyscy") { picker = "who" }
                when (addMode) {
                    Mode.APPROVAL -> pl.ambif.ambify.ui.components.RichText("Wydarzenie dla innych zapisze się po zatwierdzeniu przez Admina albo Ownera (trafi do **Czeka na Ciebie**).", fontSize = 12.sp, color = Luxury.Quiet)
                    Mode.DENIED -> FieldError("Twoja rola nie może dodawać wydarzeń dla tych osób.")
                    Mode.ALLOWED -> Unit
                }
                LuxuryDivider()
                LinkRow("Kategoria", ui.data.category(categoryId)?.name ?: "bez kategorii") { picker = "category" }
                LuxuryDivider()
                // "Kto widzi" at the end and smaller (A2).
                PeopleRow("Kto widzi", viewers.ifEmpty { null }, members, roles, ui, me.id, whole = "${G.adj("Cały", "Cała", "Całe")} ${G.nom}", small = true) { picker = "viewers" }
            }
            ReminderCard(reminders, reminderList, members, remindMode, onPremium, onEdit = { editingReminder = it })
        }
        // B-015: pinned under the form, above the keyboard; "Anuluj" left, the main action right (B-026).
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onBack)
            AppButton("Zapisz", ButtonRole.MAIN, Modifier.weight(1f)) { save() }
        }
    }

    when (picker) {
        "from" -> DateDialog(from, onDismiss = { picker = null }) { d ->
            val length = to.toEpochDay() - from.toEpochDay()
            from = d
            to = d.plusDays(length.coerceAtLeast(0))
        }
        "to" -> DateDialog(to, onDismiss = { picker = null }) { to = it }
        "start" -> TimeDialog("Początek", startTime, onDismiss = { picker = null }) { t ->
            val length = java.time.Duration.between(startTime, endTime)
            startTime = t
            if (!length.isNegative && to == from) endTime = t.plus(length).takeIf { it.isAfter(t) } ?: endTime
        }
        "end" -> TimeDialog("Koniec", endTime, onDismiss = { picker = null }) { endTime = it }
        "rule" -> RecurrenceDialog(rule, from, onDismiss = { picker = null }) { rule = it }
        "who" -> TargetPicker("Dla kogo", members, roles, me.id, if (forAll) null else forWho, whole = "Wszyscy", onDismiss = { picker = null }) { all, chosen ->
            forAll = all
            forWho = chosen.ifEmpty { listOf(EventTarget(userId = me.id)) }
        }
        "viewers" -> TargetPicker("Kto widzi", members, roles, me.id, viewers.ifEmpty { null }, whole = "${G.adj("Cały", "Cała", "Całe")} ${G.nom}", onDismiss = { picker = null }) { all, chosen ->
            viewers = if (all) emptyList() else chosen
        }
        "category" -> CategoryPicker(ui, categoryId, onDismiss = { picker = null }) { categoryId = it }
    }
    editingReminder?.let { index ->
        val existing = reminderList.getOrNull(index)
        val recipients = if (forAll) members.map { it.id } else members.filter { m -> forWho.any { it.userId == m.id || it.roleId == m.role.id } }.map { it.id }
        ReminderDialog(
            members = members,
            existing = existing,
            defaultRecipients = recipients.ifEmpty { listOf(me.id) },
            activityName = title.ifBlank { "Wydarzenie" },
            onDismiss = { editingReminder = null },
            onDelete = existing?.let { { reminderList = reminderList - it; editingReminder = null } },
            // B-046: the preview's date only for a one-off event (a repeated one has many).
            startAt = if (rule.frequency == pl.ambif.ambify.shared.Frequency.NONE) java.time.LocalDateTime.of(from, if (allDay) pl.ambif.ambify.features.calendar.data.CalendarReminders.ALL_DAY_AT else startTime) else null,
            allDay = allDay,
        ) { added ->
            reminderList = if (existing != null) reminderList.toMutableList().apply { removeAt(index); addAll(index, added) } else reminderList + added
            editingReminder = null
        }
    }
}

@Composable
private fun DateTimeRow(label: String, date: LocalDate, time: LocalTime, allDay: Boolean, onDate: () -> Unit, onTime: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 15.sp, modifier = Modifier.width(36.dp))
        FieldButton(date.short(), Modifier.weight(1f), onDate)
        if (!allDay) FieldButton(time.hm(), Modifier.width(80.dp), onTime)
    }
}

/** "Dla kogo" / "Kto widzi": the chosen people as avatars, or the whole circle; a tap opens the picker (4.4). */
@Composable
private fun PeopleRow(title: String, targets: List<EventTarget>?, members: List<Member>, roles: List<Role>, ui: CalendarUi, me: String, whole: String, small: Boolean = false, onClick: () -> Unit) {
    val text = when {
        targets == null -> whole
        else -> targets.joinToString(", ") { t -> t.userId?.let { id -> if (id == me) "Ty" else members.firstOrNull { it.id == id }?.name ?: "?" } ?: roles.firstOrNull { it.id == t.roleId }?.name ?: "?" }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = if (small) 48.dp else 56.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = if (small) 13.sp else 15.sp, color = if (small) Luxury.TextMuted else Luxury.Text)
            Text(text, fontSize = 12.sp, color = Luxury.TextMuted, maxLines = 2)
        }
        if (targets == null) Dot(EveryoneHue, "W")
        else targets.mapNotNull { it.userId }.take(3).forEach { id -> Dot(ui.memberColor(id), members.firstOrNull { it.id == id }?.name?.take(1) ?: "?") }
        Icon(AppIcons.Forward, contentDescription = null, tint = Luxury.GoldText)
    }
}

@Composable
private fun Dot(color: androidx.compose.ui.graphics.Color, text: String) {
    Box(Modifier.size(24.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Text(text, color = Luxury.OnPastel, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * The picker of people and roles (plansza 4.4): search, roles and people without a limit, "Gotowe · N".
 * [chosen] null = everyone / the whole circle.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetPicker(
    title: String,
    members: List<Member>,
    roles: List<Role>,
    me: String,
    chosen: List<EventTarget>?,
    whole: String,
    onDismiss: () -> Unit,
    onDone: (Boolean, List<EventTarget>) -> Unit,
) {
    var all by remember { mutableStateOf(chosen == null) }
    var picked by remember { mutableStateOf(chosen.orEmpty().toSet()) }
    var query by remember { mutableStateOf("") }
    LuxuryPopup(
        onDismiss = onDismiss,
        header = {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Luxury.Text)
            OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Szukaj") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        },
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton(if (all) "Gotowe" else "Gotowe · ${picked.size}", ButtonRole.MAIN, Modifier.weight(1f), enabled = all || picked.isNotEmpty()) {
                    onDone(all, picked.toList()); onDismiss()
                }
            }
        },
    ) {
        TargetRow(whole, all) { all = !all; if (all) picked = emptySet() }
        val shownRoles = roles.filter { !it.owner && it.name.contains(query, ignoreCase = true) }
        if (shownRoles.isNotEmpty()) {
            LuxurySectionTitle("ROLE")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shownRoles.forEach { role ->
                    val target = EventTarget(roleId = role.id)
                    val on = !all && target in picked
                    pl.ambif.ambify.features.timetable.Chip(role.name, on) { all = false; picked = if (on) picked - target else picked + target }
                }
            }
        }
        LuxurySectionTitle("OSOBY · ${members.size}")
        members.filter { it.name.contains(query, ignoreCase = true) }.forEach { m ->
            val target = EventTarget(userId = m.id)
            TargetRow(if (m.id == me) "${m.name} (Ty)" else m.name, !all && target in picked) { all = false; picked = if (target in picked) picked - target else picked + target }
        }
    }
}

@Composable
private fun TargetRow(label: String, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).then(if (on) Modifier.background(Luxury.GoldFill) else Modifier.border(2.dp, Luxury.GoldDeep, RoundedCornerShape(7.dp))),
            contentAlignment = Alignment.Center,
        ) { if (on) Icon(AppIcons.Check, contentDescription = null, tint = Luxury.OnGold, modifier = Modifier.size(16.dp)) }
        Text(label, fontSize = 15.sp, color = Luxury.Text)
    }
}

@Composable
private fun CategoryPicker(ui: CalendarUi, current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    LuxuryPopup(onDismiss = onDismiss) {
        Text("Kategoria", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Luxury.Text)
        (ui.data.categories.map { it.id to (it.name to hue(it.color)) } + (null to ("bez kategorii" to EveryoneHue))).forEach { (id, pair) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable { onPick(id); onDismiss() },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(pair.second))
                Text(pair.first, fontSize = 15.sp, color = Luxury.Text, modifier = Modifier.weight(1f))
                if (id == current) Icon(AppIcons.Check, contentDescription = "wybrana", tint = Luxury.GoldText)
            }
        }
    }
}

/** Plansza 4.4: reminders are Premium; without it the section is locked and opens "Kup Premium". */
@Composable
private fun ReminderCard(enabled: Boolean, list: List<Reminder>, members: List<Member>, mode: Mode, onPremium: () -> Unit, onEdit: (Int) -> Unit) {
    LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), spacing = 4.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LuxurySectionTitle("PRZYPOMNIENIA")
            if (!pl.ambif.ambify.shared.Entitlements.allFree) Tag("PREMIUM", Luxury.GoldText)
        }
        if (!enabled) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onPremium), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(AppIcons.Lock, contentDescription = null, tint = Luxury.GoldText)
                Text("Powiadomienie albo budzik przed wydarzeniem", fontSize = 14.sp, color = Luxury.TextMuted, modifier = Modifier.weight(1f))
            }
            pl.ambif.ambify.ui.components.RichText("Wydarzenia i tak widać w **Kalendarzu** i na widgecie — przypomnienie to dodatek.", fontSize = 12.sp, color = Luxury.Quiet)
            return@LuxuryCard
        }
        list.forEachIndexed { index, r ->
            val member = members.firstOrNull { it.id == r.memberId }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onEdit(index) }, verticalAlignment = Alignment.CenterVertically) {
                Text("${member?.name ?: "?"} · ${if (r.kind == ReminderKind.ALARM) "budzik" else "powiadomienie"}", fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text("${beforeLabel(r.minutesBefore)} przed", fontSize = 13.sp, color = Luxury.TextMuted)
            }
            LuxuryDivider()
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable { onEdit(-1) }, verticalAlignment = Alignment.CenterVertically) {
            Text("+  Dodaj przypomnienie", color = Luxury.GoldText, fontSize = 15.sp)
        }
        when (mode) {
            Mode.APPROVAL -> Text("Przypomnienie dla innej osoby zapisze się po zatwierdzeniu.", fontSize = 12.sp, color = Luxury.Quiet)
            Mode.DENIED -> FieldError("Twoja rola nie może ustawiać przypomnień innym osobom.")
            Mode.ALLOWED -> Unit
        }
    }
}
