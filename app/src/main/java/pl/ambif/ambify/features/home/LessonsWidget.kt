package pl.ambif.ambify.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import pl.ambif.ambify.shared.WidgetSlot
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import pl.ambif.ambify.features.timetable.Substitution
import pl.ambif.ambify.features.timetable.cancelled
import pl.ambif.ambify.features.timetable.sound
import pl.ambif.ambify.features.timetable.shown
import pl.ambif.ambify.features.timetable.dayMonth
import pl.ambif.ambify.features.timetable.extrasOn
import pl.ambif.ambify.features.timetable.short
import pl.ambif.ambify.features.timetable.shortTime
import pl.ambif.ambify.features.timetable.span
import pl.ambif.ambify.shared.ChangeKind
import pl.ambif.ambify.shared.DashboardWidget
import pl.ambif.ambify.shared.ExtraActivity
import pl.ambif.ambify.shared.Lesson
import pl.ambif.ambify.shared.Student
import pl.ambif.ambify.shared.TimetableWeek
import pl.ambif.ambify.shared.WidgetHeight
import pl.ambif.ambify.ui.components.AvatarZoom
import pl.ambif.ambify.ui.components.PersonAvatar
import pl.ambif.ambify.ui.icons.AppIcons
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxuryOpenButton
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

/** The timetable weeks the Dashboard has (this one and the next), and when they were saved if from the phone's copy. */
data class TimetableData(
    val weeks: List<TimetableWeek>,
    val offlineSince: Long? = null,
    /** 0.7.10: the school silence of the students' phones (for those who switch it), else null. */
    val silence: List<pl.ambif.ambify.shared.StudentSilence>? = null,
) {
    val students: List<Student> get() = weeks.flatMap { it.students }.distinctBy { it.id }

    /** B-014 pkt 3: the oldest last good update from the diaries in these weeks. */
    val diarySyncedAt: Long? get() = weeks.mapNotNull { it.diarySyncedAt }.minOrNull()

    fun days(studentId: String): Map<LocalDate, List<Lesson>> =
        weeks.flatMap { it.lessons[studentId].orEmpty() }.groupBy { LocalDate.parse(it.date) }

    fun extras(student: Student, date: LocalDate): List<ExtraActivity> =
        weeks.firstOrNull { LocalDate.parse(it.monday).let { m -> !date.isBefore(m) && date.isBefore(m.plusDays(7)) } }
            ?.extrasOn(student, date).orEmpty()
}

private val Cancelled: androidx.compose.ui.graphics.Color get() = Luxury.Error
private val ChipBorder: androidx.compose.ui.graphics.Color get() = Luxury.Outline

/**
 * "Lekcje": the coming lessons of one person and, at the bottom, always a time: the end of lessons today, or after
 * lessons the start on the next school day. Several people = a switch of people (the choice is remembered on this
 * phone). Only its controls answer a touch (person, the gear = settings, the gold mark = Plan lekcji, "+ N kolejne" =
 * the whole day); elsewhere the card only floats. [interactive] false: a picture of it (dragged, preview).
 */
@Composable
internal fun LessonsWidget(
    widget: DashboardWidget,
    data: TimetableData?,
    now: LocalDateTime,
    store: DashboardStore?,
    interactive: Boolean,
    onSettings: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    myMemberId: String? = null,
) {
    val all = data?.students.orEmpty()
    val people = widget.people.mapNotNull { id -> all.firstOrNull { it.id == id } }.ifEmpty { all }
    var picked by remember(widget.id) { mutableStateOf(store?.person(widget.id)) }
    // B-022: the person picked on this widget, else the student linked to my account, else the first.
    val student = people.firstOrNull { it.id == picked }
        ?: people.firstOrNull { myMemberId != null && it.memberId == myMemberId }
        ?: people.firstOrNull()
    var expanded by remember(widget.id) { mutableStateOf(false) }
    val day = student?.let { LessonsDays.of(data!!.days(it.id), now) }

    LuxuryCard(modifier = modifier, contentPadding = PaddingValues(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 10.dp), spacing = 0.dp) {
        val single = student?.takeIf { people.size == 1 }
        val name = listOfNotNull(single?.name?.substringBefore(' '), day?.dayTag).joinToString(" · ").ifEmpty { null }
        // 0.7.10: the sound symbol of the shown student's phone, when the school silence is on for them.
        var phonePopup by remember { mutableStateOf(false) }
        // The widget's own copy: a parent's command from the window updates it at once.
        var silenceList by remember(data?.silence) { mutableStateOf(data?.silence) }
        val silence = silenceList?.firstOrNull { it.studentId == student?.id }
        val symbol: (@Composable () -> Unit)? = if (student != null && silence.shown(student)) {
            { pl.ambif.ambify.features.timetable.SoundSymbol(silence.sound(), onClick = if (interactive) ({ phonePopup = true }) else null) }
        } else null
        WidgetHeader(
            module = "Lekcje", name = name, interactive = interactive, onSettings = onSettings, onOpen = onOpen, openLabel = "Otwórz Plan lekcji",
            leading = single?.let { s -> { PersonAvatar(s.name, s.avatar, size = 22.dp) } },
            trailing = symbol,
        )
        if (phonePopup && student != null) {
            pl.ambif.ambify.features.timetable.SilencePhonePopup(
                student, silence, data?.weeks.orEmpty().flatMap { it.lessons[student.id].orEmpty() }, onSettings = null,
                canCommand = true, onChanged = { silenceList = it },
            ) { phonePopup = false }
        }
        if (people.size > 1 && widget.slot != WidgetSlot.FULL) {
            // B-001: at half width the chips did not fit; "‹ child ›" like the places in Pogoda, and a swipe.
            PersonArrows(people, student?.id, interactive) { id ->
                picked = id
                expanded = false
                store?.savePerson(widget.id, id)
            }
            Spacer(Modifier.height(4.dp))
        } else if (people.size > 1) {
            PersonSwitch(people, student?.id, interactive) { id ->
                picked = id
                expanded = false
                store?.savePerson(widget.id, id)
            }
            Spacer(Modifier.height(6.dp))
        }
        val inner = Modifier.padding(end = 10.dp)
        when {
            data == null -> Muted("Wczytywanie planu…", inner)
            student == null -> Muted("Brak planu lekcji. Dziennik podłączysz w ${pl.ambif.ambify.ui.components.HowTo.path("Plan lekcji", "⚙ Ustawienia planu")} przyciskiem [[Połącz z eduVulcan]].", inner)
            day == null -> Muted("Brak lekcji w najbliższych dniach.", inner)
            else -> Column(inner) {
                val count = LessonsDays.count(widget.height)
                val shown = if (expanded) day.lessons else day.lessons.drop(day.firstShown).take(count)
                val time = now.toLocalTime()
                shown.forEach { lesson ->
                    val span = lesson.span()
                    val running = day.today && span != null && !time.isBefore(span.first) && time.isBefore(span.second) && !lesson.cancelled
                    val past = day.today && span != null && !time.isBefore(span.second)
                    LessonLine(lesson, running, past)
                }
                val more = day.lessons.size - (day.firstShown + shown.size)
                when {
                    expanded -> MoreLink("Zwiń", interactive) { expanded = false }
                    more > 0 -> MoreLink(LessonsDays.moreLabel(more), interactive) { expanded = true }
                }
                val extras = if (widget.height == WidgetHeight.SMALL && !expanded) emptyList() else data.extras(student, day.date)
                extras.take(if (expanded) extras.size else 2).forEachIndexed { index, extra ->
                    ExtraLine(extra, dashed = index == 0)
                }
                Spacer(Modifier.height(8.dp))
                LuxuryDivider()
                Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    // B-050: at half width with a big font "KONIEC DZIŚ" broke into "KONIE / C DZIŚ"; now whole words
                    // go to the next line ("KONIEC" / "DZIŚ").
                    androidx.compose.foundation.layout.FlowRow(
                        modifier = Modifier.weight(1f).padding(end = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        day.footerLabel.split(' ').forEach { word ->
                            Text(word, autoSize = shrink(10.5f, 7f), fontFamily = pl.ambif.ambify.ui.theme.Luxury.HeadingFont, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                                color = Luxury.TextMuted, maxLines = 1, softWrap = false)
                        }
                    }
                    Text(day.footerTime, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Luxury.GoldLight)
                }
            }
        }
        // B-014 pkt 3 (Kalendarz, board 11, variant B): silent while the plan is fresh; one message when it is not.
        val offline = data?.offlineSince
        val synced = data?.diarySyncedAt
        when {
            offline != null -> WidgetNote(pl.ambif.ambify.ui.components.MessageKind.STATUS, AppIcons.Offline, "Bez połączenia · plan z ${savedAt(offline)}", inner)
            synced != null && pl.ambif.ambify.shared.DiaryUpdates.late(local(synced), now) -> WidgetNote(
                pl.ambif.ambify.ui.components.MessageKind.WARNING, AppIcons.Warning,
                // Half width: short, the whole story is in Plan lekcji (one tap away).
                if (widget.slot == WidgetSlot.FULL) lateText(synced, now) else "Plan z ${savedAt(synced)} — może być nieaktualny", inner,
                onClick = onOpen.takeIf { interactive },
            )
        }
    }
}

/** Half width: one child at a time between arrows; first name over surname, so "Antoni Szarkowski" fits too. */
@Composable
private fun PersonArrows(people: List<Student>, selected: String?, interactive: Boolean, onPick: (String) -> Unit) {
    val index = people.indexOfFirst { it.id == selected }.coerceAtLeast(0)
    val person = people[index]
    fun step(by: Int) = onPick(people[(index + by + people.size) % people.size].id)
    var drag by remember { mutableStateOf(0f) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(end = 10.dp)
            .pointerInput(index, interactive) {
                if (!interactive) return@pointerInput
                detectHorizontalDragGestures(onDragEnd = {
                    if (drag > 40f) step(-1) else if (drag < -40f) step(1)
                    drag = 0f
                }) { change, dx -> change.consume(); drag += dx }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { step(-1) }, enabled = interactive) {
            Icon(AppIcons.Back, contentDescription = "Poprzednie dziecko", tint = Luxury.GoldText, modifier = Modifier.size(18.dp))
        }
        Column(
            modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "Lekcje: ${person.name}, ${index + 1} z ${people.size}" },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            PersonAvatar(person.name, person.avatar, size = 24.dp, zoom = AvatarZoom.HOLD)
            val parts = person.name.trim().split(' ', limit = 2)
            parts.forEach { part ->
                Text(part, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        IconButton(onClick = { step(1) }, enabled = interactive) {
            Icon(AppIcons.Forward, contentDescription = "Następne dziecko: ${people[(index + 1) % people.size].name}", tint = Luxury.GoldText, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun PersonSwitch(people: List<Student>, selected: String?, interactive: Boolean, onPick: (String) -> Unit) {
    val names = people.size <= 2
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        people.forEach { person ->
            val on = person.id == selected
            val shape = RoundedCornerShape(22.dp)
            Row(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(shape)
                    .background(if (on) Luxury.GoldBase.copy(alpha = 0.16f) else Color.Transparent)
                    .border(1.dp, if (on) Luxury.GoldBase else ChipBorder, shape)
                    .clickable(enabled = interactive, role = Role.Tab) { onPick(person.id) }
                    .semantics {
                        this.selected = on
                        contentDescription = "Lekcje: ${person.name}"
                    }
                    .padding(start = 6.dp, end = if (names) 14.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PersonAvatar(person.name, person.avatar, size = 30.dp, zoom = AvatarZoom.HOLD)
                if (names) {
                    Text(person.name.substringBefore(' '), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (on) Luxury.GoldLight else Luxury.TextMuted)
                }
            }
        }
    }
}

/** B-050: a widget line's word never breaks in the middle — at a big font on half width it shrinks instead. */
private fun shrink(max: Float, min: Float = max * 0.7f) =
    androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = min.sp, maxFontSize = max.sp, stepSize = 0.5.sp)

@Composable
private fun LessonLine(lesson: Lesson, running: Boolean, past: Boolean) {
    val span = lesson.span()
    val color = when {
        running -> Luxury.GoldLight
        past || lesson.cancelled -> Luxury.Disabled.copy(alpha = 0.7f)
        else -> Luxury.Text
    }
    // B-050: on a narrow widget (half width, big font) the tags are short, as in the Plan lekcji's week grid.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    val narrow = maxWidth < 220.dp
    Row(modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(span?.first?.short() ?: lesson.time, autoSize = shrink(13f), maxLines = 1, softWrap = false, fontWeight = FontWeight.Medium, color = if (running) Luxury.GoldLight else Luxury.TextMuted, modifier = Modifier.width(48.dp).padding(end = 4.dp))
        Text(
            // B-050: narrow → the week grid's short names (MAT, ANG), so a tag like "zast." leaves room for the subject.
            if (narrow) pl.ambif.ambify.features.timetable.abbreviation(lesson.subject) else lesson.subject,
            fontSize = WidgetText.Item,
            color = if (narrow && !running && !past) when (lesson.change?.kind) {
                ChangeKind.SUBSTITUTION, ChangeKind.CHANGED -> Substitution
                ChangeKind.CANCELLED -> Cancelled
                else -> color
            } else color,
            fontWeight = if (running) FontWeight.Medium else FontWeight.Normal,
            textDecoration = if (lesson.cancelled) TextDecoration.LineThrough else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        val change = lesson.change?.kind
        val (tag, tagColor) = when {
            change == ChangeKind.CANCELLED -> (if (narrow) "odwoł." else "odwołana") to Cancelled
            change == ChangeKind.SUBSTITUTION -> (if (narrow) "zast." else "zastępstwo") to Substitution
            change == ChangeKind.CHANGED -> "zmiana" to Substitution
            running -> (if (lesson.room.isBlank() || narrow) "teraz" else "teraz · s. ${lesson.room}") to Luxury.GoldLight
            else -> "" to Color.Transparent
        }
        // B-050: too narrow for a tag beside the subject (≈115 dp) — the subject takes the tag's colour instead.
        if (tag.isNotEmpty() && !narrow) Text(tag, autoSize = shrink(11f), maxLines = 1, softWrap = false, color = tagColor, modifier = Modifier.padding(start = 6.dp).widthIn(max = 96.dp))
    }
    }
}

@Composable
private fun ExtraLine(extra: ExtraActivity, dashed: Boolean) = androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    val narrow = maxWidth < 220.dp
    val line = Luxury.GoldBase.copy(alpha = 0.35f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (dashed) 4.dp else 0.dp)
            .drawBehind {
                if (dashed) drawLine(line, Offset.Zero, Offset(size.width, 0f), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            }
            .heightIn(min = 28.dp)
            .padding(top = if (dashed) 2.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(extra.startTime.shortTime(), autoSize = shrink(13f), maxLines = 1, softWrap = false, fontWeight = FontWeight.Medium, color = Luxury.TextMuted, modifier = Modifier.width(48.dp).padding(end = 4.dp))
        Text(extra.name, fontSize = 14.sp, color = Luxury.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        // B-050: on a narrow widget the dashed line already says "dodatkowe" — the name gets the room.
        if (!narrow) Text("dodatkowe", autoSize = shrink(11f, 7f), maxLines = 1, softWrap = false, color = Luxury.TextMuted, modifier = Modifier.padding(start = 6.dp).widthIn(max = 96.dp))
    }
}

@Composable
private fun MoreLink(text: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text,
        autoSize = shrink(13f, 6.5f), maxLines = 1, softWrap = false,
        color = Luxury.GoldText,
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(start = 48.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
    )
}

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier, size: Int = 13) {
    pl.ambif.ambify.ui.components.RichText(text, fontSize = size.sp, color = Luxury.TextMuted, modifier = modifier.padding(vertical = 6.dp))
}

/** "dziś, 18:05", "wczoraj, 18:05" or "14.11, 18:05". */
internal fun savedAt(at: Long): String {
    val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    val day = when (time.toLocalDate()) {
        LocalDate.now() -> "dziś"
        LocalDate.now().minusDays(1) -> "wczoraj"
        else -> time.toLocalDate().dayMonth()
    }
    return "$day, ${time.hour}:%02d".format(time.minute)
}

private fun local(at: Long): LocalDateTime = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime()

/** B-014 pkt 3: "Plan z wczoraj, 18:01 — dziennik nie odpowiedział o 4:00. Zastępstw z rana może brakować." */
internal fun lateText(synced: Long, now: LocalDateTime): String {
    val due = pl.ambif.ambify.shared.DiaryUpdates.lastDue(now)
    val missing = if (due.hour < 12) "Zastępstw z rana może brakować." else "Zmian z dzisiaj może brakować."
    return "Plan z ${savedAt(synced)} — dziennik nie odpowiedział o ${due.hour}:00. $missing"
}

/** A small message inside a widget (Komunikaty standard: colour with its icon); [onClick] makes it a link. */
@Composable
private fun WidgetNote(kind: pl.ambif.ambify.ui.components.MessageKind, icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, modifier: Modifier, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier.padding(top = 8.dp).fillMaxWidth().clip(shape).background(kind.fill).border(1.dp, kind.border, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Otwórz Plan lekcji", onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(icon, contentDescription = null, tint = kind.color, modifier = Modifier.size(15.dp).padding(top = 1.dp))
        Text(text, fontSize = 12.sp, lineHeight = 16.sp, color = kind.color)
    }
}
