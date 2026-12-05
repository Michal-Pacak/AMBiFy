package pl.ambif.ambify.features.timetable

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch
import pl.ambif.ambify.core.network.ServerError
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.features.account.ScreenTitle
import pl.ambif.ambify.shared.SilenceSchedule
import pl.ambif.ambify.shared.SilenceScheduleRequest
import pl.ambif.ambify.shared.SilenceSchedules
import pl.ambif.ambify.shared.Student
import pl.ambif.ambify.shared.StudentSilence
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.ButtonRole
import pl.ambif.ambify.ui.components.FieldError
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxuryOpenMark
import pl.ambif.ambify.ui.theme.LuxuryPopup
import pl.ambif.ambify.ui.theme.PopupButtons

private val DayLetters = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd")
private val DayShortNames = listOf("pn", "wt", "śr", "cz", "pt", "sb", "nd")

/** "pt 12.12" */
internal fun shortDate(date: LocalDate) = "${DayShortNames[date.dayOfWeek.value - 1]} ${date.dayOfMonth}.%02d".format(date.monthValue)

/** The pause as a short text ("wstrzymany na dziś", "… do pt 12.12", "… do odwołania"); null when it does not hold. */
internal fun SilenceSchedule.pauseText(today: LocalDate = LocalDate.now()): String? {
    val until = pausedUntil ?: return null
    return when {
        until == SilenceSchedules.FOREVER -> "wstrzymany do odwołania"
        until < today.toString() -> null
        until == today.toString() -> "wstrzymany na dziś"
        else -> "wstrzymany do ${shortDate(LocalDate.parse(until))}"
    }
}

/** B-033: "cz 28.01", with the year when it is not this year ("cz 28.01.2027"). */
internal fun onceDate(date: LocalDate, today: LocalDate = LocalDate.now()) =
    shortDate(date) + if (date.year != today.year) ".${date.year}" else ""

/** "21:00–6:00 · codziennie"; a one-time one: "8:00–12:00 · cz 28.01.2027". */
internal fun SilenceSchedule.hoursText() = "${SilenceSchedules.clock(from)}–${SilenceSchedules.clock(to)} · " +
    (date?.let { onceDate(LocalDate.parse(it)) } ?: SilenceSchedules.daysText(days))

/** B-033 (plansza 15b): weekly ones first (in the order added), then one-time ones from the nearest day, then the past ones. */
internal fun List<SilenceSchedule>.ordered(today: LocalDate = LocalDate.now()): List<SilenceSchedule> =
    sortedWith(compareBy<SilenceSchedule>({ if (it.date == null) 0 else if (it.over(today)) 2 else 1 }, { it.date ?: "" }))

private fun SilenceSchedule.request(pausedUntil: String? = this.pausedUntil, enabled: Boolean = this.enabled) =
    SilenceScheduleRequest(studentId, name, from, to, days, enabled, pausedUntil, date)

/** One schedule in the "Wyciszanie telefonu" card: a tap edits it, the switch turns it on or off for good. */
@Composable
internal fun ScheduleRow(schedule: SilenceSchedule, enabled: Boolean, onEdit: () -> Unit, onSwitch: (Boolean) -> Unit) {
    val pause = schedule.pauseText()
    // B-033: a one-time one after its day — grey, "minął"; the phone skips it, a tap still edits it (a new day).
    val over = schedule.over(LocalDate.now())
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onEdit)
            .then(if (over) Modifier.alpha(0.5f) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(schedule.name, fontSize = 15.sp)
            Text(
                schedule.hoursText() + (if (over) " · minął" else "") + (pause?.takeIf { schedule.enabled }?.let { " · $it" } ?: ""),
                fontSize = 12.sp,
                color = if (pause != null && schedule.enabled) MessageKind.WARNING.color else Luxury.TextMuted,
            )
        }
        androidx.compose.material3.Switch(
            checked = schedule.enabled,
            enabled = enabled && !over,
            onCheckedChange = onSwitch,
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Luxury.GoldButton, checkedThumbColor = Luxury.OnGold),
        )
    }
}

/** Saves a schedule's switch or pause without opening the form. */
internal suspend fun saveScheduleQuick(api: pl.ambif.ambify.core.network.ServerApi, schedule: SilenceSchedule, enabled: Boolean = schedule.enabled, pausedUntil: String? = schedule.pausedUntil) =
    api.saveSchedule(schedule.id, schedule.request(pausedUntil, enabled))

/**
 * 0.7.12 (Kalendarz, plansza 15): a new schedule or a change — name, from–to (past midnight allowed), the days it
 * starts on; "Wstrzymaj" for a time without changing the hours; "Usuń harmonogram". The first schedule of a student
 * starts as "Noc 21:00–6:00 codziennie".
 */
@Composable
internal fun ScheduleFormScreen(
    student: Student,
    schedule: SilenceSchedule?,
    first: Boolean,
    onBack: () -> Unit,
    onSaved: (List<StudentSilence>, String) -> Unit,
) {
    val api = LocalAppSession.current.api
    val scope = rememberCoroutineScope()
    val firstName = student.name.substringBefore(' ')
    val template = schedule == null && first
    var name by rememberSaveable { mutableStateOf(schedule?.name ?: if (template) "Noc" else "") }
    var from by rememberSaveable { mutableStateOf(schedule?.from ?: if (template) 21 * 60 else 16 * 60) }
    var to by rememberSaveable { mutableStateOf(schedule?.to ?: if (template) 6 * 60 else 18 * 60) }
    var days by rememberSaveable { mutableStateOf(schedule?.days ?: if (template) (1..7).toList() else (1..5).toList()) }
    var paused by rememberSaveable { mutableStateOf(schedule?.pausedUntil) }
    // B-033 (plansza 15b): "Powtarzaj: Co tydzień / Jednorazowo" — a one-time one has a day instead of the days.
    var once by rememberSaveable { mutableStateOf(schedule?.date != null) }
    var date by rememberSaveable { mutableStateOf(schedule?.date) }
    var datePicking by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf<String?>(null) }
    var pausing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val nameFocus = remember { FocusRequester() }
    BackHandler(onBack = onBack)

    fun send(block: suspend () -> Pair<List<StudentSilence>, String>) {
        saving = true
        scope.launch {
            try {
                val (fresh, message) = block()
                onSaved(fresh, message)
            } catch (e: ServerError) {
                notice = e.message
            } finally {
                saving = false
            }
        }
    }

    fun save() {
        tried = true
        when {
            name.isBlank() -> return run { nameFocus.requestFocus() }
            from == to -> return
            once && date == null -> return
            !once && days.isEmpty() -> return
        }
        val request = if (once) SilenceScheduleRequest(student.id, name.trim(), from, to, emptyList(), schedule?.enabled ?: true, null, date)
        else SilenceScheduleRequest(student.id, name.trim(), from, to, days, schedule?.enabled ?: true, paused)
        send {
            if (schedule == null) api.addSchedule(request) to "Dodano harmonogram „${request.name}”."
            else api.saveSchedule(schedule.id, request) to "Zapisano „${request.name}”."
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle("Harmonogram ciszy", "", onBack, help = pl.ambif.ambify.ui.help.Help.DIARY)
            notice?.let { pl.ambif.ambify.ui.components.MessageBar(MessageKind.ERROR, it) }
            LuxuryCard(contentPadding = PaddingValues(14.dp), spacing = 10.dp) {
                Text("Telefon: ${student.name}", fontSize = 13.sp, color = Luxury.TextMuted)
                OutlinedTextField(
                    value = name, onValueChange = { if (it.length <= SilenceSchedules.MAX_NAME) name = it },
                    label = { Text("Nazwa") }, singleLine = true, isError = tried && name.isBlank(),
                    modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
                )
                if (tried && name.isBlank()) FieldError("Wpisz nazwę, np. „Noc” albo „Odrabianie lekcji”.")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Od", fontSize = 12.sp, color = Luxury.TextMuted)
                        TimeField(SilenceSchedules.clock(from), tried && from == to) { picker = "from" }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(if (to < from) "Do · następnego dnia" else "Do", fontSize = 12.sp, color = if (to < from) Luxury.GoldText else Luxury.TextMuted)
                        TimeField(SilenceSchedules.clock(to), tried && from == to) { picker = "to" }
                    }
                }
                if (tried && from == to) FieldError("Godzina końca musi być inna niż początku.")
                Text("Powtarzaj", fontSize = 12.sp, color = Luxury.TextMuted)
                RepeatSwitch(once) { once = it }
                if (once) {
                    Text("Dzień", fontSize = 12.sp, color = Luxury.TextMuted)
                    DateField(date?.let { onceDate(LocalDate.parse(it)) } ?: "Wybierz dzień", date == null, tried && date == null) { datePicking = true }
                    if (tried && date == null) FieldError("Wybierz dzień.")
                    Text(
                        "Telefon ${firstName.ifBlank { "ucznia" }} milknie całkowicie tylko tego dnia, w tych godzinach. Może sam włączyć dźwięk — zobaczysz to.",
                        fontSize = 12.sp, lineHeight = 16.sp, color = Luxury.TextMuted,
                    )
                } else {
                Text("Dni", fontSize = 12.sp, color = Luxury.TextMuted)
                // B-032: the 7 circles share the card's width (at most 38 dp) — on a zoomed S24 "Nd" was squeezed.
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val circle = minOf(38.dp, (maxWidth - 6.dp * 6) / 7)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..7).forEach { day ->
                        val on = day in days
                        Box(
                            modifier = Modifier.size(circle).clip(CircleShape)
                                .border(1.dp, if (on) Luxury.GoldLink else if (tried && days.isEmpty()) MessageKind.ERROR.color else Luxury.Outline, CircleShape)
                                .then(if (on) Modifier.background(Luxury.GoldBase.copy(alpha = 0.16f)) else Modifier)
                                .clickable(role = Role.Checkbox) { days = if (on) days - day else (days + day).sorted() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(DayLetters[day - 1], fontSize = 12.sp, color = if (on) Luxury.GoldLight else Luxury.TextMuted, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal)
                        }
                    }
                }
                }
                if (tried && days.isEmpty()) FieldError("Wybierz co najmniej jeden dzień.")
                Text(
                    if (to < from) "Dzień = dzień rozpoczęcia (piątek ${SilenceSchedules.clock(from)} → sobota ${SilenceSchedules.clock(to)} to „Pt”)."
                    else "Telefon ${firstName.ifBlank { "ucznia" }} milknie całkowicie w tych godzinach. Może sam włączyć dźwięk — zobaczysz to.",
                    fontSize = 12.sp, lineHeight = 16.sp, color = Luxury.TextMuted,
                )
                }
                if (schedule != null && !once) {
                    LuxuryDivider()
                    val pausedNow = schedule.copy(pausedUntil = paused).pauseText()
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp)).clickable { pausing = true },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(if (pausedNow != null) "Wstrzymany" else "Wstrzymaj", fontSize = 15.sp)
                            Text(pausedNow?.removePrefix("wstrzymany ") ?: "teraz: działa", fontSize = 12.sp, color = if (pausedNow != null) MessageKind.WARNING.color else Luxury.TextMuted)
                        }
                        LuxuryOpenMark(size = 36.dp)
                    }
                }
            }
            if (schedule != null) {
                Text(
                    "Usuń harmonogram", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MessageKind.ERROR.color,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { deleting = true }.padding(vertical = 10.dp, horizontal = 4.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onBack)
            AppButton("Zapisz", ButtonRole.MAIN, Modifier.weight(1f), busy = saving) { save() }
        }
    }

    when (picker) {
        "from" -> TimeDialog("Od", LocalTime.of(from / 60, from % 60), { picker = null }) { from = it.hour * 60 + it.minute }
        "to" -> TimeDialog("Do", LocalTime.of(to / 60, to % 60), { picker = null }) { to = it.hour * 60 + it.minute }
    }
    if (datePicking) {
        val today = LocalDate.now()
        DateDialog(date?.let { LocalDate.parse(it) } ?: today, onDismiss = { datePicking = false }, notBefore = today) { picked ->
            if (!picked.isBefore(today)) date = picked.toString()
        }
    }
    if (pausing && schedule != null) {
        PauseDialog(schedule.copy(name = name.ifBlank { schedule.name }), firstName, paused, onDismiss = { pausing = false }) { until ->
            pausing = false
            paused = until
            // The pause is saved at once (with the hours as they were saved), like the switch on the card.
            send { saveScheduleQuick(api, schedule, pausedUntil = until) to (if (until == null) "„${schedule.name}” znowu działa." else "„${schedule.name}” wstrzymany.") }
        }
    }
    if (deleting && schedule != null) {
        LuxuryPopup(onDismiss = { deleting = false }) {
            Text("Usunąć „${schedule.name}”?", fontSize = 20.sp, fontFamily = Luxury.HeadingFont, fontWeight = FontWeight.Medium)
            Text(
                if (schedule.date != null) "Telefon ${firstName} nie wyciszy się według tego harmonogramu."
                else "Telefon ${firstName} przestanie się wyciszać według tego harmonogramu. Żeby przerwać go tylko na jakiś czas, użyj „Wstrzymaj”.",
                fontSize = 14.sp, lineHeight = 20.sp, color = Luxury.TextMuted,
            )
            PopupButtons {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f)) { deleting = false }
                    AppButton("Usuń", ButtonRole.DANGER_CONFIRM, Modifier.weight(1f)) {
                        deleting = false
                        send { api.deleteSchedule(schedule.id) to "Usunięto „${schedule.name}”." }
                    }
                }
            }
        }
    }
}

/** B-033: "Co tydzień / Jednorazowo", in the style of the "Dzień / Tydzień" switch of the Plan lekcji. */
@Composable
private fun RepeatSwitch(once: Boolean, onPick: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, Luxury.Faint, RoundedCornerShape(22.dp)).padding(3.dp),
    ) {
        listOf(false to "Co tydzień", true to "Jednorazowo").forEach { (value, label) ->
            val on = value == once
            Box(
                modifier = Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(19.dp))
                    .then(if (on) Modifier.background(Luxury.GoldFill) else Modifier)
                    .clickable(role = Role.RadioButton) { onPick(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 14.sp, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, color = if (on) Luxury.OnGold else Luxury.TextMuted)
            }
        }
    }
}

/** The one-time schedule's day: a tap opens the calendar. */
@Composable
private fun DateField(text: String, empty: Boolean, error: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(12.dp))
            .border(1.dp, if (error) MessageKind.ERROR.color else Luxury.GoldBase, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 18.sp, color = if (empty) Luxury.TextMuted else Luxury.Text, modifier = Modifier.weight(1f))
        androidx.compose.material3.Icon(pl.ambif.ambify.ui.icons.AppIcons.Calendar, contentDescription = null, tint = Luxury.GoldText, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun TimeField(text: String, error: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(12.dp))
            .border(1.dp, if (error) MessageKind.ERROR.color else Luxury.GoldBase, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) { Text(text, fontSize = 18.sp) }
}

/**
 * "Wstrzymaj „Noc”": Tylko dziś / Do dnia… / Do odwołania — the schedule stays, its periods starting until then are
 * skipped and it comes back by itself. When it is paused: "Wznów" ends the pause.
 */
@Composable
internal fun PauseDialog(schedule: SilenceSchedule, firstName: String, current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val today = LocalDate.now()
    val active = schedule.copy(pausedUntil = current).pauseText(today) != null
    var choice by remember { mutableStateOf(0) }
    var date by remember { mutableStateOf(today.plusDays(7)) }
    var picking by remember { mutableStateOf(false) }
    LuxuryPopup(onDismiss = onDismiss) {
        Text("Wstrzymaj „${schedule.name}”", fontSize = 20.sp, fontFamily = Luxury.HeadingFont, fontWeight = FontWeight.Medium)
        if (active) Text("Teraz: ${schedule.copy(pausedUntil = current).pauseText(today)}.", fontSize = 13.sp, color = MessageKind.WARNING.color)
        listOf("Tylko dziś" to "od jutra działa", "Do dnia…" to shortDate(date), "Do odwołania" to "").forEachIndexed { index, (label, side) ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.RadioButton) { choice = index; if (index == 1) picking = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = choice == index, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = Luxury.GoldBase))
                Text(label, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
                Text(side, fontSize = 12.sp, color = Luxury.TextMuted)
            }
        }
        val start = SilenceSchedules.clock(schedule.from)
        Text(
            when (choice) {
                0 -> "Dziś o $start telefon $firstName nie wyciszy się. Harmonogram wróci sam jutro."
                1 -> "Do ${shortDate(date)} włącznie telefon nie wyciszy się według „${schedule.name}”. Wróci sam ${shortDate(date.plusDays(1))}."
                else -> "Harmonogram nie działa, dopóki nie stukniesz „Wznów”."
            },
            fontSize = 13.sp, lineHeight = 18.sp, color = Luxury.TextMuted,
        )
        PopupButtons {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (active) AppButton("Wznów", ButtonRole.NORMAL, Modifier.weight(1f)) { onPick(null) }
                else AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton("Wstrzymaj", ButtonRole.MAIN, Modifier.weight(1f)) {
                    onPick(
                        when (choice) {
                            0 -> today.toString()
                            1 -> date.toString()
                            else -> SilenceSchedules.FOREVER
                        },
                    )
                }
            }
        }
    }
    if (picking) DateDialog(date, onDismiss = { picking = false }) { picked -> if (!picked.isBefore(today)) date = picked }
}
