package pl.ambif.ambify.features.timetable

import pl.ambif.ambify.core.words.G
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.ButtonRole
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.launch
import pl.ambif.ambify.core.network.ServerError
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.features.account.ScreenTitle
import pl.ambif.ambify.shared.Action
import pl.ambif.ambify.shared.ExtraActivity
import pl.ambif.ambify.shared.ExtraActivityRequest
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.Me
import pl.ambif.ambify.shared.Member
import pl.ambif.ambify.shared.Mode
import pl.ambif.ambify.shared.MonthMode
import pl.ambif.ambify.shared.Recurrence
import pl.ambif.ambify.shared.Reminder
import pl.ambif.ambify.shared.ReminderKind
import pl.ambif.ambify.shared.Student
import pl.ambif.ambify.ui.components.AvatarZoom
import pl.ambif.ambify.ui.components.PersonAvatar
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxuryOpenMark
import pl.ambif.ambify.ui.theme.LuxuryPopup
import pl.ambif.ambify.ui.theme.PopupButtons
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

/** The community's own calendar; Google calendars join the list in Stage 6. */
private const val COMMUNITY_CALENDAR = "community"

/**
 * A new extra activity (for one or more students at once) or a change of [activity]. Students offered: everyone
 * when my role may add for others (at once or after approval), else only the student linked with my account.
 */
@Composable
internal fun ExtraFormScreen(
    me: Me,
    students: List<Student>,
    members: List<Member>,
    activity: ExtraActivity?,
    preselected: String?,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val api = LocalAppSession.current.api
    val scope = rememberCoroutineScope()
    val others = me.mode(Action.TIMETABLE_EXTRA_OTHERS)
    val allowed = students.filter { it.memberId == me.id || others != Mode.DENIED }
    var chosen by remember {
        mutableStateOf(
            activity?.let { setOf(it.studentId) }
                ?: setOfNotNull(preselected?.takeIf { id -> allowed.any { it.id == id } } ?: allowed.firstOrNull()?.id),
        )
    }
    var name by rememberSaveable { mutableStateOf(activity?.name.orEmpty()) }
    var place by rememberSaveable { mutableStateOf(activity?.place.orEmpty()) }
    var date by remember { mutableStateOf(activity?.startDate?.let(LocalDate::parse) ?: LocalDate.now()) }
    var start by remember { mutableStateOf(activity?.startTime?.let(LocalTime::parse) ?: LocalTime.of(16, 0)) }
    var end by remember { mutableStateOf(activity?.endTime?.let(LocalTime::parse) ?: LocalTime.of(17, 0)) }
    var rule by remember { mutableStateOf(activity?.recurrence ?: Recurrence(Frequency.WEEKLY, skipSchoolFree = true)) }
    var reminders by remember { mutableStateOf(activity?.reminders.orEmpty()) }
    var addToCalendar by remember { mutableStateOf(activity?.addToCalendar ?: false) }
    var calendars by remember { mutableStateOf(activity?.calendars?.toSet() ?: setOf(COMMUNITY_CALENDAR)) }
    var notice by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    // B-015 + form standard (Standardy, board 10): what is missing is said under its field; "Zapisz" scrolls to the first one.
    var tried by remember { mutableStateOf(false) }
    val nameFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val whoInView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val nameInView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val whenInView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val margin = androidx.compose.ui.geometry.Rect(0f, -180f, 1f, 160f)

    // Default recipient of a new reminder: the people of the activity (students with an account), else me.
    val defaultRecipients = students.filter { it.id in chosen }.mapNotNull { it.memberId }.ifEmpty { listOf(me.id) }

    fun save() {
        tried = true
        // The first missing field, from the top of the form.
        when {
            chosen.isEmpty() -> return run { scope.launch { whoInView.bringIntoView(margin) } }
            name.isBlank() -> return run { scope.launch { nameInView.bringIntoView(margin); nameFocus.requestFocus() } }
            !end.isAfter(start) -> return run { scope.launch { whenInView.bringIntoView(margin) } }
        }
        val request = ExtraActivityRequest(
            studentIds = chosen.toList(),
            name = name.trim(),
            place = place.trim().ifBlank { null },
            startDate = date.toString(),
            startTime = start.toString(),
            endTime = end.toString(),
            recurrence = rule,
            reminders = reminders,
            addToCalendar = addToCalendar,
            calendars = if (addToCalendar) calendars.toList() else emptyList(),
        )
        saving = true
        scope.launch {
            try {
                if (activity != null) {
                    api.updateExtra(activity.id, request)
                    onSaved("Zapisano zmiany „${request.name}”.")
                } else {
                    val result = api.addExtras(request)
                    onSaved(result.queued?.message ?: "Dodano „${request.name}”.")
                }
            } catch (e: ServerError) {
                notice = e.message
            } finally {
                saving = false
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
      Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle(if (activity == null) "Nowe zajęcia dodatkowe" else "Zmień zajęcia", "", onBack, help = pl.ambif.ambify.ui.help.Help.EXTRAS)
            notice?.let { pl.ambif.ambify.ui.components.MessageBar(pl.ambif.ambify.ui.components.MessageKind.INFO, it) }

            LuxuryCard(contentPadding = PaddingValues(14.dp), spacing = 10.dp, modifier = Modifier.bringIntoViewRequester(whoInView)) {
                LuxurySectionTitle("DLA KOGO")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (if (activity == null) allowed else students.filter { it.id == activity.studentId }).forEach { student ->
                        val on = student.id in chosen
                        PersonChip(student.name, student.avatar, on) {
                            if (activity == null) chosen = if (on) chosen - student.id else chosen + student.id
                        }
                    }
                }
                if (tried && chosen.isEmpty()) pl.ambif.ambify.ui.components.FieldError("Wybierz, dla kogo są zajęcia.")
                Text(
                    when (others) {
                        Mode.ALLOWED -> "Możesz dodawać zajęcia każdemu uczniowi."
                        Mode.APPROVAL -> "Zajęcia dla innych osób zapiszą się po zatwierdzeniu przez Admina lub Ownera."
                        Mode.DENIED -> "Twoja rola dodaje zajęcia tylko sobie (uczeń połączony z Twoim kontem)."
                    },
                    fontSize = 11.sp,
                    color = Luxury.Disabled,
                )
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Nazwa zajęć") }, singleLine = true,
                    isError = tried && name.isBlank(),
                    modifier = Modifier.fillMaxWidth().focusRequester(nameFocus).bringIntoViewRequester(nameInView),
                )
                if (tried && name.isBlank()) pl.ambif.ambify.ui.components.FieldError("Wpisz nazwę zajęć.")
                OutlinedTextField(value = place, onValueChange = { place = it }, label = { Text("Miejsce (opcjonalnie)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }

            LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), spacing = 4.dp, modifier = Modifier.bringIntoViewRequester(whenInView)) {
                Row(modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LuxurySectionTitle("KIEDY", modifier = Modifier.width(52.dp))
                    FieldButton("${DayShort[date.dayOfWeek.value - 1]} ${date.dayMonth()}", Modifier.weight(1f)) { picker = "date" }
                    FieldButton(start.short(), Modifier.width(70.dp)) { picker = "start" }
                    FieldButton(end.short(), Modifier.width(70.dp)) { picker = "end" }
                }
                if (tried && !end.isAfter(start)) pl.ambif.ambify.ui.components.FieldError("Koniec musi być po początku.")
                LuxuryDivider()
                LinkRow("Powtarzanie", describe(rule, date)) { picker = "rule" }
            }

            LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), spacing = 4.dp) {
                LuxurySectionTitle("PRZYPOMNIENIA")
                reminders.forEachIndexed { index, reminder ->
                    val member = members.firstOrNull { it.id == reminder.memberId }
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { editing = index },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PersonAvatar(member?.name ?: "?", member?.avatar, size = 26.dp, zoom = AvatarZoom.HOLD)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                (if (reminder.kind == ReminderKind.ALARM) "Budzik" else "Powiadomienie") + " · " + (member?.name ?: "?"),
                                fontSize = 15.sp,
                                color = if (reminder.kind == ReminderKind.ALARM) Substitution else Luxury.Text,
                            )
                            Text(beforeLabel(reminder.minutesBefore) + " przed", fontSize = 12.sp, color = Luxury.TextMuted)
                        }
                        LuxuryOpenMark(size = 36.dp)
                    }
                    LuxuryDivider()
                }
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable { editing = -1 },
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text("+  Dodaj przypomnienie", color = Luxury.GoldText, fontSize = 15.sp) }
                if (others == Mode.DENIED || me.mode(Action.TIMETABLE_REMIND_OTHERS) == Mode.APPROVAL) {
                    Text("Przypomnienie dla innej osoby może wymagać zatwierdzenia.", fontSize = 11.sp, color = Luxury.Disabled)
                }
            }

            LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), spacing = 6.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { addToCalendar = !addToCalendar },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = addToCalendar,
                        onCheckedChange = { addToCalendar = it },
                        colors = CheckboxDefaults.colors(checkedColor = Luxury.GoldButton, checkmarkColor = Luxury.OnGold),
                    )
                    Text("Dodaj do kalendarza", fontSize = 15.sp)
                }
                if (addToCalendar) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val on = COMMUNITY_CALENDAR in calendars
                        Chip("${me.familyName ?: G.Nom} (AMBiFy)", on) {
                            calendars = if (on) calendars - COMMUNITY_CALENDAR else calendars + COMMUNITY_CALENDAR
                        }
                        Chip("Google — wkrótce", false, enabled = false) {}
                    }
                    if (COMMUNITY_CALENDAR in calendars) Text("Zajęcia pokażą się w Kalendarzu ${G.gen}.", fontSize = 11.sp, color = Luxury.TextMuted)
                }
            }

        }
        // B-015: pinned under the form, right above the keyboard; "Anuluj" left, the main action right (B-026).
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onBack)
            AppButton(
                if (activity == null && chosen.size > 1) "Zapisz dla ${chosen.size} osób" else "Zapisz",
                ButtonRole.MAIN, Modifier.weight(1f), busy = saving,
            ) { save() }
        }
      }
    }

    when (picker) {
        "date" -> DateDialog(date, onDismiss = { picker = null }) { date = it }
        "start" -> TimeDialog("Początek", start, onDismiss = { picker = null }) {
            val length = java.time.Duration.between(start, end)
            start = it
            if (!length.isNegative) end = it.plus(length).takeIf { e -> e.isAfter(it) } ?: end
        }
        "end" -> TimeDialog("Koniec", end, onDismiss = { picker = null }) { end = it }
        "rule" -> RecurrenceDialog(rule, date, onDismiss = { picker = null }) { rule = it }
    }
    editing?.let { index ->
        val existing = reminders.getOrNull(index)
        ReminderDialog(
            members = members,
            existing = existing,
            defaultRecipients = defaultRecipients,
            activityName = name.ifBlank { "Zajęcia" },
            onDismiss = { editing = null },
            onDelete = existing?.let { { reminders = reminders - it; editing = null } },
        ) { added ->
            reminders = if (existing != null) reminders.toMutableList().apply { removeAt(index); addAll(index, added) } else reminders + added
            editing = null
        }
    }
}

private val Brushless = androidx.compose.ui.graphics.SolidColor(Luxury.Faint)

/** "w 1. środę": the weekday after "w". */
private val DayAccusative = listOf("poniedziałek", "wtorek", "środę", "czwartek", "piątek", "sobotę", "niedzielę")


/** "Co tydzień w pn, wt · do 5.01.2027 · pomija dni wolne" — what the rule means, in words. */
internal fun describe(rule: Recurrence, start: LocalDate): String {
    val every = rule.interval.coerceAtLeast(1)
    val base = when (rule.frequency) {
        Frequency.NONE -> return "Jednorazowo, ${start.dayMonth()}.${start.year}"
        Frequency.DAILY -> if (every == 1) "Codziennie" else "Co $every dni"
        Frequency.WEEKLY -> {
            val days = rule.weekdays.ifEmpty { listOf(start.dayOfWeek.value) }.sorted().joinToString(", ") { DayShort[it - 1].lowercase() }
            (if (every == 1) "Co tydzień" else "Co $every tyg.") + " w $days"
        }
        Frequency.MONTHLY -> (if (every == 1) "Co miesiąc" else "Co $every mies.") + when (rule.monthMode) {
            MonthMode.DAY_OF_MONTH -> " ${start.dayOfMonth}. dnia"
            MonthMode.NTH_WEEKDAY -> " w ${(start.dayOfMonth - 1) / 7 + 1}. ${DayAccusative[start.dayOfWeek.value - 1]}"
        }
        Frequency.YEARLY -> if (every == 1) "Co rok ${start.dayMonth()}" else "Co $every lata ${start.dayMonth()}"
    }
    val end = when {
        rule.endDate != null -> LocalDate.parse(rule.endDate).let { " · do ${it.dayMonth()}.${it.year}" }
        rule.count != null -> " · ${rule.count} razy"
        else -> " · bez końca"
    }
    return base + end + if (rule.skipSchoolFree) " · pomija dni wolne" else ""
}

@Composable
internal fun PersonChip(name: String, avatar: pl.ambif.ambify.shared.Avatar?, on: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .border(1.dp, if (on) Luxury.GoldLink else Luxury.Outline, RoundedCornerShape(21.dp))
            .then(if (on) Modifier.background(Luxury.GoldBase.copy(alpha = 0.14f)) else Modifier)
            .clickable(onClick = onClick)
            .padding(start = 6.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PersonAvatar(name, avatar, size = 26.dp, zoom = AvatarZoom.HOLD)
        Text(name, fontSize = 15.sp, color = if (on) Luxury.GoldLight else Luxury.TextMuted, fontFamily = pl.ambif.ambify.ui.theme.Luxury.HeadingFont)
    }
}

@Composable
internal fun GridChip(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // B-046: an equal tile of the "Kiedy" grid; at a big font the label shrinks instead of breaking (like B-036).
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .then(if (on) Modifier.background(Luxury.GoldFill) else Modifier.border(1.dp, Luxury.Outline, RoundedCornerShape(18.dp)))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, maxLines = 1, softWrap = false,
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 13.sp, stepSize = 0.5.sp),
            fontFamily = Luxury.HeadingFont,
            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
            color = if (on) Luxury.OnGold else Luxury.TextMuted,
        )
    }
}

@Composable
internal fun Chip(
    label: String,
    on: Boolean,
    enabled: Boolean = true,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .then(if (on) Modifier.background(Luxury.GoldFill) else Modifier.border(1.dp, Luxury.Outline, RoundedCornerShape(17.dp)))
            .then(
                if (onLongClick == null) Modifier.clickable(enabled = enabled, onClick = onClick)
                else Modifier.combinedClickable(enabled = enabled, onLongClickLabel = onLongClickLabel, onLongClick = onLongClick, onClick = onClick),
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontFamily = Luxury.HeadingFont,
            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
            color = when {
                on -> Luxury.OnGold
                enabled -> Luxury.TextMuted
                else -> Luxury.Disabled
            },
        )
    }
}

@Composable
internal fun FieldButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Luxury.Surface)
            .border(1.dp, Luxury.Faint, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 14.sp) }
}

@Composable
internal fun LinkRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            Text(value, fontSize = 12.sp, color = Luxury.TextMuted)
        }
        LuxuryOpenMark(size = 36.dp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateDialog(date: LocalDate, onDismiss: () -> Unit, notBefore: LocalDate? = null, onPick: (LocalDate) -> Unit) {
    // B-033: days before [notBefore] cannot be picked (greyed in the calendar).
    val first = notBefore?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = first == null || utcTimeMillis >= first
            override fun isSelectableYear(year: Int) = notBefore == null || year >= notBefore.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            AppButton("OK", ButtonRole.MAIN) {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }
        },
        // Material's date window lays the buttons out itself: here they keep their own width.
        dismissButton = { AppButton("Anuluj", ButtonRole.NORMAL, Modifier.padding(end = 8.dp), onClick = onDismiss) },
    ) { DatePicker(state = state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(title: String, time: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = true)
    pl.ambif.ambify.ui.theme.LuxuryAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = state) },
        confirmButton = {
            AppButton("OK", ButtonRole.MAIN, Modifier.fillMaxWidth()) {
                onPick(LocalTime.of(state.hour, state.minute))
                onDismiss()
            }
        },
        dismissButton = { AppButton("Anuluj", ButtonRole.NORMAL, Modifier.fillMaxWidth(), onClick = onDismiss) },
    )
}

/** How often: quick choices like a phone alarm, or own rule like Outlook (every N units, days, end). */
@Composable
internal fun RecurrenceDialog(initial: Recurrence, start: LocalDate, onDismiss: () -> Unit, onDone: (Recurrence) -> Unit) {
    var rule by remember { mutableStateOf(initial) }
    var picking by remember { mutableStateOf(false) }
    val weekday = start.dayOfWeek.value
    val presets = listOf(
        "Nie powtarza się" to Recurrence(Frequency.NONE),
        "Codziennie" to Recurrence(Frequency.DAILY),
        "Co tydzień w ${DayShort[weekday - 1].lowercase()}" to Recurrence(Frequency.WEEKLY, weekdays = listOf(weekday)),
        "Co miesiąc ${start.dayOfMonth}. dnia" to Recurrence(Frequency.MONTHLY),
    ).map { (label, preset) -> label to preset.copy(skipSchoolFree = rule.skipSchoolFree) }
    LuxuryPopup(onDismiss = onDismiss) {
        Text("Powtarzanie", style = MaterialTheme.typography.titleLarge)
        Text(describe(rule, start), fontSize = 13.sp, color = Luxury.GoldText)
        LuxurySectionTitle("SZYBKI WYBÓR")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.forEach { (label, preset) -> Chip(label, rule == preset) { rule = preset } }
        }
        LuxuryDivider()
        LuxurySectionTitle("WŁASNE")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Co", fontSize = 15.sp)
            Stepper(rule.interval, 1..99) { rule = rule.copy(interval = it, frequency = if (rule.frequency == Frequency.NONE) Frequency.WEEKLY else rule.frequency) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Frequency.DAILY to "dzień", Frequency.WEEKLY to "tydz.", Frequency.MONTHLY to "mies.", Frequency.YEARLY to "rok").forEach { (frequency, label) ->
                Chip(label, rule.frequency == frequency) { rule = rule.copy(frequency = frequency) }
            }
        }
        if (rule.frequency == Frequency.WEEKLY) {
            val days = rule.weekdays.ifEmpty { listOf(weekday) }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DayShort.forEachIndexed { index, label ->
                    val day = index + 1
                    val on = day in days
                    Box(modifier = Modifier.weight(1f)) {
                        Chip(label, on) {
                            val next = if (on) days - day else days + day
                            if (next.isNotEmpty()) rule = rule.copy(weekdays = next.sorted())
                        }
                    }
                }
            }
        }
        if (rule.frequency == Frequency.MONTHLY) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("dnia ${start.dayOfMonth}.", rule.monthMode == MonthMode.DAY_OF_MONTH) { rule = rule.copy(monthMode = MonthMode.DAY_OF_MONTH) }
                Chip("w ${(start.dayOfMonth - 1) / 7 + 1}. ${DayAccusative[weekday - 1]}", rule.monthMode == MonthMode.NTH_WEEKDAY) {
                    rule = rule.copy(monthMode = MonthMode.NTH_WEEKDAY)
                }
            }
        }
        if (rule.frequency != Frequency.NONE) {
            LuxuryDivider()
            LuxurySectionTitle("KOŃCZY SIĘ")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Nigdy", rule.endDate == null && rule.count == null) { rule = rule.copy(endDate = null, count = null) }
                Chip(rule.endDate?.let { LocalDate.parse(it).let { d -> "Do ${d.dayMonth()}.${d.year}" } } ?: "Do dnia…", rule.endDate != null) { picking = true }
                Chip("Po ${rule.count ?: 10} razach", rule.count != null) { rule = rule.copy(endDate = null, count = rule.count ?: 10) }
            }
            rule.count?.let { count -> Stepper(count, 1..500) { rule = rule.copy(count = it) } }
        }
        Row(
            modifier = Modifier.fillMaxWidth().clickable { rule = rule.copy(skipSchoolFree = !rule.skipSchoolFree) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = rule.skipSchoolFree,
                onCheckedChange = { rule = rule.copy(skipSchoolFree = it) },
                colors = CheckboxDefaults.colors(checkedColor = Luxury.GoldButton, checkmarkColor = Luxury.OnGold),
            )
            Text("Pomijaj ferie i dni wolne (dni bez lekcji w Vulcanie)", fontSize = 14.sp)
        }
        PopupButtons {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton("Gotowe", ButtonRole.MAIN, Modifier.weight(1f)) { onDone(rule); onDismiss() }
            }
        }
    }
    if (picking) {
        DateDialog(rule.endDate?.let(LocalDate::parse) ?: start.plusMonths(3), onDismiss = { picking = false }) {
            rule = rule.copy(endDate = it.toString(), count = null)
        }
    }
}

@Composable
private fun Stepper(value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StepButton("−", value > range.first) { onChange(value - 1) }
        Text("$value", fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(32.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StepButton("+", value < range.last) { onChange(value + 1) }
    }
}

@Composable
private fun StepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, Luxury.Faint, RoundedCornerShape(18.dp)).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 18.sp, color = if (enabled) Luxury.Text else Luxury.Disabled, fontFamily = pl.ambif.ambify.ui.theme.Luxury.HeadingFont) }
}

/**
 * A reminder: for whom (one or more members; each gets it on their own phone), how (notification or alarm) and
 * when. Changing an existing one edits that person's reminder.
 */
@Composable
internal fun ReminderDialog(
    members: List<Member>,
    existing: Reminder?,
    defaultRecipients: List<String>,
    activityName: String,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    /** B-046: when it starts (a one-off Calendar event), for the preview "— pt 27.11 o 17:00"; null = not shown. */
    startAt: java.time.LocalDateTime? = null,
    /** B-046: an all-day event — the time counts from 8:00 on its day (Michał 10.12.2026). */
    allDay: Boolean = false,
    onDone: (List<Reminder>) -> Unit,
) {
    var who by remember { mutableStateOf(existing?.let { setOf(it.memberId) } ?: defaultRecipients.toSet()) }
    var kind by remember { mutableStateOf(existing?.kind ?: ReminderKind.NOTIFICATION) }
    var minutes by remember { mutableStateOf(existing?.minutesBefore?.takeIf { it in ReminderPresets } ?: 15) }
    // B-046 (plansza 4b): "Inne" = an own number and unit; an existing reminder outside the grid opens there.
    val own0 = existing?.minutesBefore?.takeIf { it !in ReminderPresets }?.let(::splitMinutes)
    var own by remember { mutableStateOf(own0 != null) }
    var number by remember { mutableStateOf(own0?.first?.toString().orEmpty()) }
    var unit by remember { mutableStateOf(own0?.second ?: ReminderUnit.MIN) }
    var tried by remember { mutableStateOf(false) }
    val ownMinutes = number.toIntOrNull()?.let { it.toLong() * unit.minutes }
    val ownError = when {
        !own -> null
        ownMinutes == null || ownMinutes <= 0 -> "Wpisz, ile wcześniej."
        ownMinutes > Reminder.MAX_MINUTES -> "Najwyżej 30 dni/4 tyg. wcześniej."
        else -> null
    }
    val chosen = if (own) ownMinutes?.toInt()?.takeIf { ownError == null } else minutes
    // B-046: the own time and its message are below the fold on a small screen — show them (standard of forms).
    val ownInView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var asked by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(own, asked) { if (own) { kotlinx.coroutines.delay(120); ownInView.bringIntoView() } }
    LuxuryPopup(onDismiss = onDismiss) {
        Text("Przypomnienie", style = MaterialTheme.typography.titleLarge)
        LuxurySectionTitle("DLA KOGO")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            members.forEach { member ->
                val on = member.id in who
                PersonChip(member.name, member.avatar, on) {
                    who = if (existing != null) setOf(member.id) else if (on) who - member.id else who + member.id
                }
            }
        }
        Text("Każdy wybrany dostaje przypomnienie na swoim telefonie.", fontSize = 11.sp, color = Luxury.Disabled)
        LuxurySectionTitle("JAK")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(ReminderKind.NOTIFICATION to "Powiadomienie", ReminderKind.ALARM to "Budzik").forEach { (option, label) ->
                val on = kind == option
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, if (on) Luxury.GoldLink else Luxury.Outline, RoundedCornerShape(14.dp))
                        .then(if (on) Modifier.background(Luxury.GoldBase.copy(alpha = 0.14f)) else Modifier)
                        .clickable { kind = option },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 6.dp),
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
                        color = if (on) Luxury.GoldLight else Luxury.TextMuted,
                    )
                }
            }
        }
        Text(
            if (kind == ReminderKind.ALARM) "Dzwoni na pełnym ekranie, także przy wyciszonym telefonie — z drzemką 5 min."
            else chosen?.let { "Zwykłe powiadomienie: „$activityName za ${beforeLabel(it)}”." } ?: "Zwykłe powiadomienie z nazwą i czasem.",
            fontSize = 11.sp,
            color = Luxury.Disabled,
        )
        LuxurySectionTitle("KIEDY")
        // B-046 (plansza 4b): a fixed 2 × 4 grid of equal tiles — always two lines, also on the S24 with a big font.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (ReminderPresets.map { it as Int? } + null).chunked(4).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    line.forEach { option ->
                        if (option == null) GridChip("Inne", own, Modifier.weight(1f)) { own = true }
                        else GridChip(presetLabel(option), !own && minutes == option, Modifier.weight(1f)) { minutes = option; own = false; tried = false }
                    }
                }
            }
        }
        if (own) Column(modifier = Modifier.bringIntoViewRequester(ownInView), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = number,
                    onValueChange = { typed -> number = typed.filter(Char::isDigit).take(3) },
                    singleLine = true,
                    isError = tried && ownError != null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                    textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                    modifier = Modifier.width(80.dp),
                )
                Row(
                    modifier = Modifier.weight(1f).height(50.dp).border(1.dp, Luxury.Outline, RoundedCornerShape(12.dp)).padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    ReminderUnit.entries.forEach { option ->
                        val on = unit == option
                        Box(
                            modifier = Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(9.dp))
                                .then(if (on) Modifier.background(Luxury.GoldFill) else Modifier)
                                .clickable { unit = option },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                option.label, maxLines = 1, softWrap = false,
                                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
                                color = if (on) Luxury.OnGold else Luxury.TextMuted,
                                fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
            if (tried && ownError != null) pl.ambif.ambify.ui.components.FieldError(ownError)
            chosen?.let { value ->
                val how = if (kind == ReminderKind.ALARM) "Budzik" else "Powiadomienie"
                val at = startAt?.minusMinutes(value.toLong())?.let { at ->
                    val day = listOf("pn", "wt", "śr", "czw", "pt", "sob", "nd")[at.dayOfWeek.value - 1]
                    " — $day ${at.dayOfMonth}.${"%02d".format(at.monthValue)} o ${at.hour}:${"%02d".format(at.minute)}"
                }.orEmpty()
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Luxury.Outline, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text("$how ${beforeLabel(value)} przed$at.", fontSize = 13.sp, color = Luxury.TextMuted)
                    if (allDay) Text("Przy wydarzeniu na cały dzień liczymy od 8:00 tego dnia.", fontSize = 11.sp, color = Luxury.Disabled)
                }
            }
        }
        // B-026: deleting is not next to saving — it is at the end of the content.
        onDelete?.let { delete -> AppButton("Usuń przypomnienie", ButtonRole.DANGER, Modifier.fillMaxWidth().padding(top = 6.dp), onClick = delete) }
        PopupButtons {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton(if (existing == null) "Dodaj" else "Zapisz", ButtonRole.MAIN, Modifier.weight(1f), enabled = who.isNotEmpty()) {
                    tried = true
                    asked++
                    chosen?.let { value -> onDone(who.map { Reminder(it, kind, value) }) }
                }
            }
        }
    }
}
