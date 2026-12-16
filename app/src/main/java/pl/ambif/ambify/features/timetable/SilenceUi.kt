package pl.ambif.ambify.features.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Instant
import kotlinx.coroutines.launch
import java.time.ZoneId
import pl.ambif.ambify.features.home.savedAt
import pl.ambif.ambify.modules.timetable.SilenceScheduler
import pl.ambif.ambify.shared.Lesson
import pl.ambif.ambify.shared.Member
import pl.ambif.ambify.shared.SchoolSilence
import pl.ambif.ambify.shared.SilencePhone
import pl.ambif.ambify.shared.Student
import pl.ambif.ambify.shared.StudentSilence
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.AvatarZoom
import pl.ambif.ambify.ui.components.ButtonRole
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.components.PersonAvatar
import pl.ambif.ambify.ui.icons.AppIcons
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxuryPopup
import pl.ambif.ambify.ui.theme.LuxurySectionTitle
import pl.ambif.ambify.ui.theme.PopupButtons
import pl.ambif.ambify.ui.theme.Luxury

/** What the student's phone is like now, for the sound symbol: has sound, silenced, or the silence does not work. */
enum class SoundState { LOUD, QUIET, NONE }

/** From the phones' reports: phones without consent or not heard from in 3 days do not count. */
internal fun StudentSilence?.sound(now: Long = System.currentTimeMillis()): SoundState {
    val working = this?.phones.orEmpty().filter { it.working(now) }
    return when {
        working.isEmpty() -> SoundState.NONE
        working.any { it.quiet } -> SoundState.QUIET
        else -> SoundState.LOUD
    }
}

/** Whether a student gets the sound symbol: school silence on, a parent's command, or a phone that reports. */
internal fun StudentSilence?.shown(student: Student) =
    this != null && (student.silent || override != null || phones.isNotEmpty() || schedules.isNotEmpty())

private fun SilencePhone.working(now: Long) = allowed && now - seenAt < SchoolSilence.QUIET_AFTER_MILLIS

private val SoundState.color: Color
    get() = when (this) {
        SoundState.LOUD -> MessageKind.SUCCESS.color
        SoundState.QUIET -> MessageKind.ERROR.color
        SoundState.NONE -> Luxury.Disabled
    }

private val SoundState.icon: ImageVector
    get() = when (this) {
        SoundState.LOUD -> AppIcons.SpeakerOn
        SoundState.QUIET -> AppIcons.SpeakerOff
        SoundState.NONE -> AppIcons.SpeakerUnknown
    }

private val SoundState.label: String
    get() = when (this) {
        SoundState.LOUD -> "ma dźwięk"
        SoundState.QUIET -> "wyciszony"
        SoundState.NONE -> "cisza nie działa"
    }

/**
 * School silence (0.7.10): the sound symbol of a student's phone — a small phone and a speaker in the state's colour
 * (green: has sound, red: silenced, grey: does not work). Only a view in 0.7.10; a tap opens [SilencePhonePopup].
 */
@Composable
internal fun SoundSymbol(state: SoundState, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Stan telefonu", onClick = onClick) else Modifier)
            .padding(start = 4.dp, end = 0.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // One sign with a small gap (Michał 03.12): the icons have empty space at their sides, so the speaker moves 3 dp in.
        Icon(AppIcons.Phone, contentDescription = null, tint = state.color, modifier = Modifier.size(15.dp))
        Icon(
            state.icon, contentDescription = "Telefon: ${state.label}", tint = state.color,
            modifier = Modifier.size(20.dp).offset(x = (-3).dp),
        )
    }
}

private fun clock(at: Long): String {
    val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime()
    return "${time.hour}:%02d".format(time.minute)
}

/** "wyłączył(a) ciszę o 10:12" for today's last off, null when there was none today. */
private fun SilencePhone.offToday(now: Long): String? {
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    val off = offs.maxByOrNull { it.offAt }?.takeIf { Instant.ofEpochMilli(it.offAt).atZone(ZoneId.systemDefault()).toLocalDate() == today }
        ?: return null
    return if (off.onAt != null) "dziś ${clock(off.offAt)}–${clock(off.onAt!!)} miał(a) wyłączoną ciszę"
    else "wyłączył(a) ciszę o ${clock(off.offAt)}" + (off.until?.let { " — do końca lekcji (${clock(it)}) telefon ma dźwięk" } ?: "")
}

/** One line about a phone, in the Komunikaty colours: works / waits for consent / not heard from. */
@Composable
private fun PhoneNote(phone: SilencePhone, first: String, now: Long) {
    val (kind, text) = when {
        !phone.allowed -> MessageKind.WARNING to "Czeka na zgodę na telefonie (${phone.name}). Do tego czasu telefon się nie wycisza."
        !phone.working(now) -> MessageKind.INFO to "${phone.name} nie odzywa się od ${savedAt(phone.seenAt)}."
        else -> {
            val off = phone.offToday(now)
            if (off != null && !phone.quiet) MessageKind.INFO to "${phone.name}: $first $off."
            else MessageKind.SUCCESS to "${phone.name} · działa · teraz ${if (phone.quiet) "wyciszony" + (phone.reason()?.let { " ($it)" } ?: "") else "ma dźwięk"} (stan z ${savedAt(phone.seenAt)})."
        }
    }
    Note(kind, text)
}

@Composable
private fun Note(kind: MessageKind, text: String, indent: Boolean = true) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier.padding(start = if (indent) 42.dp else 0.dp, bottom = 6.dp).fillMaxWidth().clip(shape).background(kind.fill).border(1.dp, kind.border, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(kind.icon, contentDescription = null, tint = kind.color, modifier = Modifier.size(15.dp).padding(top = 1.dp))
        Text(text, fontSize = 12.sp, lineHeight = 16.sp, color = kind.color)
    }
}

/** "Noc do 6:00", "cisza w szkole do 13:30", or the parent's name: why the phone is quiet, from its report. */
internal fun SilencePhone.reason(): String? {
    val why = why ?: return null
    val till = until?.let { " do ${clock(it)}" } ?: ""
    return if (why == "Szkoła") "cisza w szkole$till" else "$why$till"
}

/**
 * Plan lekcji → ⚙: "WYCISZANIE TELEFONU" (0.7.12, plansza 15) — per student with an account: "W szkole" (the switch
 * from 0.7.10) and the list of schedules (each with its own switch; a tap edits it; "+ Dodaj harmonogram"), then the
 * state of each of the account's phones and the last week's offs.
 */
@Composable
internal fun SilenceCard(
    students: List<Student>,
    members: List<Member>,
    silence: List<StudentSilence>?,
    busy: String?,
    onSwitch: (Student, Boolean) -> Unit,
    onSchedule: (Student, pl.ambif.ambify.shared.SilenceSchedule?) -> Unit = { _, _ -> },
    onScheduleSwitch: (pl.ambif.ambify.shared.SilenceSchedule, Boolean) -> Unit = { _, _ -> },
) {
    val now = System.currentTimeMillis()
    LuxuryCard {
        LuxurySectionTitle("WYCISZANIE TELEFONU")
        Text(
            "Telefon ucznia sam milknie całkowicie: połączenia, budziki, gry i filmy — w szkole i w godzinach z harmonogramów. Dziecko może samo włączyć dźwięk.",
            fontSize = 13.sp, lineHeight = 18.sp, color = Luxury.TextMuted,
        )
        students.forEachIndexed { index, student ->
            if (index > 0) LuxuryDivider()
            val member = members.firstOrNull { it.id == student.memberId }
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PersonAvatar(student.name, student.avatar, size = 30.dp, zoom = AvatarZoom.HOLD)
                Column(modifier = Modifier.weight(1f)) {
                    Text("${student.name} · ${student.clazz}", fontSize = 15.sp)
                    Text(member?.let { "konto AMBiFy: ${it.name}" } ?: "bez konta AMBiFy", fontSize = 12.sp, color = Luxury.TextMuted)
                }
            }
            if (member != null) {
                val schedules = silence?.firstOrNull { it.studentId == student.id }?.schedules.orEmpty()
                Column(modifier = Modifier.padding(start = 42.dp)) {
                    SubTitle("W SZKOLE")
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Od pierwszej do ostatniej lekcji", fontSize = 15.sp)
                            Text("według planu, z zastępstwami", fontSize = 12.sp, color = Luxury.TextMuted)
                        }
                        Switch(
                            checked = student.silent,
                            enabled = busy == null,
                            onCheckedChange = { onSwitch(student, it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Luxury.GoldButton, checkedThumbColor = Luxury.OnGold),
                        )
                    }
                    SubTitle("HARMONOGRAMY")
                    schedules.ordered().forEach { schedule ->
                        ScheduleRow(schedule, enabled = busy == null, onEdit = { onSchedule(student, schedule) }) { onScheduleSwitch(schedule, it) }
                    }
                    if (silence != null && schedules.size < pl.ambif.ambify.shared.SilenceSchedules.MAX_PER_STUDENT) Text(
                        "+ Dodaj harmonogram", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Luxury.GoldLink,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, enabled = busy == null) { onSchedule(student, null) }
                            .heightIn(min = 44.dp).padding(vertical = 12.dp),
                    )
                }
            }
            when {
                member == null -> pl.ambif.ambify.ui.components.RichText("Najpierw przypisz mu konto w karcie ##Uczniowie i konta## wyżej na tym ekranie.", fontSize = 12.sp, color = Luxury.TextMuted, modifier = Modifier.padding(start = 42.dp, bottom = 6.dp))
                silence == null -> Unit
                !student.silent && silence.firstOrNull { it.studentId == student.id }.let { it?.override == null && it?.schedules.isNullOrEmpty() } -> Unit
                else -> {
                    val entry = silence.firstOrNull { it.studentId == student.id }
                    val override = entry?.override
                    if (override.quietNow(now)) {
                        Note(MessageKind.STATUS, "${override!!.by.substringBefore(' ')} wyciszył(a) telefon o ${clock(override.at)}, ${untilText(override.until)}.")
                    } else if (override?.kind == pl.ambif.ambify.shared.OverrideKind.LOUD && day(override.at) == java.time.LocalDate.now()) {
                        Note(MessageKind.INFO, "Dziś ${clock(override.at)} ${override.by.substringBefore(' ')} włączył(a) dźwięk.")
                    }
                    val phones = entry?.phones.orEmpty()
                    if (phones.isEmpty()) Note(MessageKind.INFO, "Telefon z kontem ${member.name} jeszcze się nie zgłosił. Otwórz na nim AMBiFy.")
                    phones.forEach { PhoneNote(it, student.name.substringBefore(' '), now) }
                    val earlier = phones.flatMap { it.offs }.sortedByDescending { it.offAt }
                        .filter { Instant.ofEpochMilli(it.offAt).atZone(ZoneId.systemDefault()).toLocalDate() != java.time.LocalDate.now() }
                    if (earlier.isNotEmpty()) Text(
                        "Wcześniej wyłączona: " + earlier.take(5).joinToString(" · ") { savedAt(it.offAt) },
                        fontSize = 12.sp, color = Luxury.TextMuted, modifier = Modifier.padding(start = 42.dp, bottom = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SubTitle(text: String) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = Luxury.TextMuted, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
}

/** "do 21:00" / "do odwołania" for a parent's silence. */
private fun untilText(until: Long?) = until?.let { "do ${clock(it)}" } ?: "do odwołania"

/** A parent's silence set and not over yet. */
internal fun pl.ambif.ambify.shared.SilenceOverride?.quietNow(now: Long) =
    this?.kind == pl.ambif.ambify.shared.OverrideKind.QUIET && until.let { it == null || now < it }

/**
 * After a tap on the sound symbol: the student's phones, what they are like now and since when. 0.7.11: for those who
 * switch the silence ([canCommand]) one button — "Włącz dźwięk" when silenced, "Wycisz" (with "Na jak długo?") when
 * it has sound. The command goes through Google; the window waits up to 30 s for the phone to confirm.
 */
@Composable
internal fun SilencePhonePopup(
    student: Student,
    silence: StudentSilence?,
    lessons: List<Lesson>,
    onSettings: (() -> Unit)?,
    canCommand: Boolean = false,
    onChanged: (List<StudentSilence>) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val now = System.currentTimeMillis()
    val first = student.name.substringBefore(' ')
    val state = silence.sound(now)
    val override = silence?.override
    val api = pl.ambif.ambify.core.session.LocalAppSession.current.api
    val bubbles = pl.ambif.ambify.features.reports.LocalAppBubbles.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by androidx.compose.runtime.remember { mutableStateOf(false) }
    var choosing by androidx.compose.runtime.remember { mutableStateOf(false) }

    fun send(quiet: Boolean, until: Long?) {
        busy = true
        scope.launch {
            try {
                val sent = api.silenceCommand(pl.ambif.ambify.shared.SilenceCommand(student.id, quiet, until))
                onChanged(sent)
                val at = sent.firstOrNull { it.studentId == student.id }?.override?.at ?: 0L
                // Wait for a phone to say it did it (it is woken through Google; usually a few seconds).
                var done = false
                repeat(15) {
                    if (done) return@repeat
                    kotlinx.coroutines.delay(2000)
                    val fresh = runCatching { api.silence() }.getOrNull() ?: return@repeat
                    onChanged(fresh)
                    done = fresh.firstOrNull { it.studentId == student.id }?.phones.orEmpty().any { (it.appliedAt ?: 0L) >= at }
                }
                if (done) bubbles?.show(MessageKind.SUCCESS, if (quiet) "$first: telefon wyciszony." else "$first: telefon ma dźwięk.")
                else bubbles?.show(MessageKind.WARNING, "Telefon nie odpowiada", "Polecenie poczeka i wykona się, gdy telefon połączy się z internetem.")
            } catch (e: pl.ambif.ambify.core.network.ServerError) {
                bubbles?.show(MessageKind.ERROR, "Nie udało się", e.message ?: "")
            } finally {
                busy = false
            }
        }
    }

    if (choosing) {
        SilenceDurationPopup(first, onDismiss = { choosing = false }) { until ->
            choosing = false
            send(true, until)
        }
        return
    }
    LuxuryPopup(onDismiss = onDismiss) {
        Text("Telefon: $first", fontSize = 20.sp, fontFamily = Luxury.HeadingFont, fontWeight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoundSymbol(state)
            val until = SchoolSilence.window(lessons, java.time.LocalDate.now().toString())?.second
            Text(
                when (state) {
                    SoundState.QUIET -> when {
                        override.quietNow(now) -> "Wyciszony · ${untilText(override?.until)} (${override?.by?.substringBefore(' ')})"
                        else -> "Wyciszony" + (
                            silence?.phones.orEmpty().firstOrNull { it.quiet && it.why != null }?.reason()?.let { " · $it" }
                                ?: until?.let { " · cisza w szkole do ${it.hour}:%02d".format(it.minute) } ?: ""
                            )
                    }
                    SoundState.LOUD -> "Ma dźwięk"
                    SoundState.NONE -> "Cisza nie działa"
                },
                fontSize = 15.sp, color = state.color,
            )
        }
        val phones = silence?.phones.orEmpty()
        if (phones.isEmpty()) Text("Telefon ucznia jeszcze się nie zgłosił. Otwórz na nim AMBiFy.", fontSize = 13.sp, color = Luxury.TextMuted)
        phones.forEach { phone ->
            val line = buildAnnotatedString {
                withStyle(SpanStyle(color = Luxury.Text)) { append(phone.name) }
                append(" · stan z ${savedAt(phone.seenAt)}")
                when {
                    !phone.allowed -> append(" · brak zgody na „Nie przeszkadzać”")
                    !phone.working(now) -> append(" · nie odzywa się")
                    else -> phone.offToday(now)?.let { append(" · $first $it") }
                }
            }
            Text(line, fontSize = 13.sp, lineHeight = 18.sp, color = Luxury.TextMuted)
        }
        // The latest command no phone has confirmed yet (off, no network): it waits.
        if (override != null && phones.none { (it.appliedAt ?: 0L) >= override.at } && !busy) {
            val what = if (override.kind == pl.ambif.ambify.shared.OverrideKind.QUIET) "wyciszenie ${untilText(override.until)}" else "włączenie dźwięku"
            Note(MessageKind.WARNING, "Czeka na telefon: $what (${override.by.substringBefore(' ')}, ${clock(override.at)}).", indent = false)
        } else if (override?.kind == pl.ambif.ambify.shared.OverrideKind.LOUD && java.time.LocalDate.now() == day(override.at)) {
            Text("Dziś ${clock(override.at)} ${override.by.substringBefore(' ')} włączył(a) dźwięk.", fontSize = 13.sp, color = Luxury.TextMuted)
        }
        if (onSettings != null) Text(
            "Ustawienia ciszy ›", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Luxury.GoldLink,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onDismiss(); onSettings() }.padding(vertical = 6.dp),
        )
        PopupButtons {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Zamknij", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                if (canCommand && state != SoundState.NONE) {
                    // "Włącz dźwięk" is longer: more room, so it stays on one line.
                    if (state == SoundState.QUIET) AppButton("Włącz dźwięk", ButtonRole.MAIN, Modifier.weight(1.5f), busy = busy) { send(false, null) }
                    else AppButton("Wycisz", ButtonRole.MAIN, Modifier.weight(1f), busy = busy) { choosing = true }
                }
            }
        }
    }
}

private fun day(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

/**
 * "Wycisz telefon …": how long. "Do odwołania" is chosen at the start, so "Wycisz" right away keeps it silent until
 * the sound is given back; 30 min / 1 / 2 h, or "Do godziny…" with a clock (today, or tomorrow when already past).
 */
@Composable
private fun SilenceDurationPopup(first: String, onDismiss: () -> Unit, onPick: (Long?) -> Unit) {
    val context = LocalContext.current
    var choice by androidx.compose.runtime.remember { mutableStateOf(4) }
    var time by androidx.compose.runtime.remember {
        mutableStateOf(java.time.LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0))
    }
    val options = listOf("30 min", "1 godz.", "2 godz.", "Do godziny…", "Do odwołania")
    fun until(): Long? {
        val now = java.time.LocalDateTime.now()
        val end = when (choice) {
            0 -> now.plusMinutes(30)
            1 -> now.plusHours(1)
            2 -> now.plusHours(2)
            3 -> now.toLocalDate().atTime(time).let { if (it.isAfter(now)) it else it.plusDays(1) }
            else -> return null
        }
        return end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    LuxuryPopup(onDismiss = onDismiss) {
        Text("Wycisz telefon: $first", fontSize = 20.sp, fontFamily = Luxury.HeadingFont, fontWeight = FontWeight.Medium)
        Text("Na jak długo?", fontSize = 13.sp, color = Luxury.TextMuted)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { index, label ->
                val on = index == choice
                Text(
                    label, fontSize = 14.sp, color = if (on) Luxury.GoldLight else Luxury.TextMuted,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.dp, if (on) Luxury.GoldLink else Luxury.Outline, RoundedCornerShape(18.dp))
                        .then(if (on) Modifier.background(Luxury.GoldBase.copy(alpha = 0.16f)) else Modifier)
                        .clickable(role = Role.RadioButton) {
                            choice = index
                            if (index == 3) {
                                android.app.TimePickerDialog(context, { _, h, m -> time = java.time.LocalTime.of(h, m) }, time.hour, time.minute, true).show()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        if (choice == 3) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
                    .border(1.dp, Luxury.GoldBase, RoundedCornerShape(12.dp))
                    .clickable { android.app.TimePickerDialog(context, { _, h, m -> time = java.time.LocalTime.of(h, m) }, time.hour, time.minute, true).show() }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${time.hour}:%02d".format(time.minute), fontSize = 18.sp, modifier = Modifier.weight(1f))
                Text("stuknij, by zmienić", fontSize = 12.sp, color = Luxury.TextMuted)
            }
        }
        val end = until()
        Text(
            if (end == null) "Dźwięk wróci, gdy go włączysz. $first może sam wyłączyć ciszę — zobaczysz to."
            else "Dźwięk wróci sam ${if (day(end) == java.time.LocalDate.now()) "dziś" else "jutro"} o ${clock(end)}.",
            fontSize = 13.sp, lineHeight = 18.sp, color = Luxury.TextMuted,
        )
        PopupButtons {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton("Wycisz", ButtonRole.MAIN, Modifier.weight(1f)) { onPick(until()) }
            }
        }
    }
}

/**
 * On the student's phone: while the silence is switched on and Android does not let AMBiFy use "Do not disturb",
 * a window asks for it at every start of the app ("Później" hides it until the next start). Back in the app the
 * phone follows the plan again and tells the parents.
 */
@Composable
fun SilenceAccessHost() {
    val context = LocalContext.current
    val needed by SilenceScheduler.accessNeeded.collectAsState()
    val fetchScope = androidx.compose.runtime.rememberCoroutineScope()
    var later by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                runCatching { SilenceScheduler.sync(context) }
                if (SilenceScheduler.load(context).wanted) SilenceScheduler.report(context)
                // 0.7.11: back in the app — what the parents set (in case a push did not arrive).
                fetchScope.launch { runCatching { SilenceScheduler.fetch(context) } }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (!needed || later) return
    val who = SilenceScheduler.requestedBy(context)?.substringBefore(' ')
    LuxuryPopup(onDismiss = { later = true }) {
        Text(if (SilenceScheduler.requestedForSchool(context)) "Cisza w szkole" else "Wyciszanie telefonu", fontSize = 20.sp, fontFamily = Luxury.HeadingFont, fontWeight = FontWeight.Medium)
        Text(
            buildAnnotatedString {
                if (who != null) withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = Luxury.Text)) { append(who) } else append("Rodzic")
                append(
                    SilenceScheduler.requestedFor(context).let { what ->
                    if (what.isNotEmpty()) " włączył(a) dla Ciebie wyciszanie telefonu $what." else " chce móc wyciszać Twój telefon z AMBiFy."
                },
                )
            },
            fontSize = 14.sp, lineHeight = 20.sp, color = Luxury.TextMuted,
        )
        Text("Na następnym ekranie znajdź AMBiFy i zezwól jej na dostęp do „Nie przeszkadzać”.", fontSize = 14.sp, lineHeight = 20.sp, color = Luxury.TextMuted)
        Text("W razie potrzeby dźwięk włączysz sam: „Wyłącz ciszę” w powiadomieniu.", fontSize = 13.sp, lineHeight = 18.sp, color = Luxury.TextMuted)
        PopupButtons {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Później", ButtonRole.NORMAL, Modifier.weight(1f)) { later = true }
                AppButton("Zezwól", ButtonRole.MAIN, Modifier.weight(1f)) {
                    runCatching { context.startActivity(SilenceScheduler.accessIntent()) }
                }
            }
        }
    }
}
