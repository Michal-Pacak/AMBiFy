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
            else MessageKind.SUCCESS to "${phone.name} · działa · teraz ${if (phone.quiet) "wyciszony" else "ma dźwięk"} (stan z ${savedAt(phone.seenAt)})."
        }
    }
    Note(kind, text)
}

@Composable
private fun Note(kind: MessageKind, text: String) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier.padding(start = 42.dp, bottom = 6.dp).fillMaxWidth().clip(shape).background(kind.fill).border(1.dp, kind.border, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(kind.icon, contentDescription = null, tint = kind.color, modifier = Modifier.size(15.dp).padding(top = 1.dp))
        Text(text, fontSize = 12.sp, lineHeight = 16.sp, color = kind.color)
    }
}

/**
 * Plan lekcji → ⚙: "WYCISZANIE W SZKOLE" — a switch per student with an account (for those who link students), and
 * under it the state of each of the account's phones and the last week's offs.
 */
@Composable
internal fun SilenceCard(
    students: List<Student>,
    members: List<Member>,
    silence: List<StudentSilence>?,
    busy: String?,
    onSwitch: (Student, Boolean) -> Unit,
) {
    val now = System.currentTimeMillis()
    LuxuryCard {
        LuxurySectionTitle("WYCISZANIE W SZKOLE")
        Text(
            "Telefon ucznia sam milknie całkowicie od pierwszej do ostatniej lekcji: połączenia, budziki, gry i filmy. Dziecko może samo włączyć dźwięk.",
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
                Switch(
                    checked = student.silent,
                    enabled = member != null && busy == null,
                    onCheckedChange = { onSwitch(student, it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = Luxury.GoldButton, checkedThumbColor = Luxury.OnGold),
                )
            }
            when {
                member == null -> Text("Najpierw przypisz konto w „Uczniowie i konta”.", fontSize = 12.sp, color = Luxury.TextMuted, modifier = Modifier.padding(start = 42.dp, bottom = 6.dp))
                !student.silent || silence == null -> Unit
                else -> {
                    val phones = silence.firstOrNull { it.studentId == student.id }?.phones.orEmpty()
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

/** After a tap on the sound symbol: the student's phones, what they are like now and since when. */
@Composable
internal fun SilencePhonePopup(student: Student, silence: StudentSilence?, lessons: List<Lesson>, onSettings: (() -> Unit)?, onDismiss: () -> Unit) {
    val now = System.currentTimeMillis()
    val first = student.name.substringBefore(' ')
    val state = silence.sound(now)
    LuxuryPopup(onDismiss = onDismiss) {
        Text("Telefon: $first", fontSize = 20.sp, fontFamily = Luxury.HeadingFont, fontWeight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoundSymbol(state)
            val until = SchoolSilence.window(lessons, java.time.LocalDate.now().toString())?.second
            Text(
                when (state) {
                    SoundState.QUIET -> "Wyciszony" + (until?.let { " · cisza w szkole do ${it.hour}:%02d".format(it.minute) } ?: "")
                    SoundState.LOUD -> "Ma dźwięk"
                    SoundState.NONE -> "Cisza w szkole nie działa"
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
        if (onSettings != null) Text(
            "Ustawienia ciszy ›", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Luxury.GoldLink,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onDismiss(); onSettings() }.padding(vertical = 6.dp),
        )
        PopupButtons { AppButton("Zamknij", ButtonRole.NORMAL, Modifier.fillMaxWidth(), onClick = onDismiss) }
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
    var later by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                runCatching { SilenceScheduler.sync(context) }
                if (SilenceScheduler.load(context).wanted) SilenceScheduler.report(context)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (!needed || later) return
    val who = SilenceScheduler.requestedBy(context)?.substringBefore(' ')
    LuxuryPopup(onDismiss = { later = true }) {
        Text("Cisza w szkole", fontSize = 20.sp, fontFamily = Luxury.HeadingFont, fontWeight = FontWeight.Medium)
        Text(
            buildAnnotatedString {
                if (who != null) withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = Luxury.Text)) { append(who) } else append("Rodzic")
                append(" włączył(a) dla Ciebie wyciszanie telefonu w czasie lekcji, według Twojego planu.")
            },
            fontSize = 14.sp, lineHeight = 20.sp, color = Luxury.TextMuted,
        )
        Text("Na następnym ekranie znajdź AMBiFy i zezwól jej na dostęp do „Nie przeszkadzać”.", fontSize = 14.sp, lineHeight = 20.sp, color = Luxury.TextMuted)
        Text("W razie potrzeby dźwięk włączysz sam: „Wyłącz ciszę na dziś” w powiadomieniu.", fontSize = 13.sp, lineHeight = 18.sp, color = Luxury.TextMuted)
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
