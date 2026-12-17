package pl.ambif.ambify.features.calendar

import pl.ambif.ambify.core.words.G
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable as click
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import pl.ambif.ambify.features.account.ScreenTitle
import pl.ambif.ambify.features.calendar.data.EventOccurrence
import pl.ambif.ambify.features.timetable.beforeLabel
import pl.ambif.ambify.features.timetable.describe
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.Member
import pl.ambif.ambify.shared.ReminderKind
import pl.ambif.ambify.shared.Role
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.ButtonRole
import pl.ambif.ambify.ui.components.MessageBar
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.icons.AppIcons
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxuryPopup
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

/** Which occurrences a change of a repeated event touches (plansza 3.4: "Tylko to" by default). */
internal enum class Scope { ONLY, FOLLOWING, ALL }

/**
 * Plansza 3: the details of an event. Only the fields that are filled; "Edytuj" / "Usuń" when the permission table
 * allows (own events always), else the grey note "Nie możesz edytować…" — without naming who may (Standardy).
 */
@Composable
internal fun EventDetails(
    ui: CalendarUi,
    o: EventOccurrence,
    roles: List<Role>,
    canEdit: Boolean,
    /** The request of this event in "Czeka na Ciebie", when I may decide it. */
    request: pl.ambif.ambify.shared.AttentionItem? = null,
    /** Plansza 5.2 / 16b.4: the approver decides right here; fields = the keys approved (null = all). */
    onDecide: ((Boolean, List<String>?) -> Unit)? = null,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val v = o.values
    val members: List<Member> = ui.members
    // Plansza 16b.4: a change waiting for me — the whole event in ONE card, each changed field was → will be with a
    // square (checked); unchecked = that change is not taken (4b).
    val changes = request?.fields.orEmpty().takeIf { request?.change == pl.ambif.ambify.shared.AttentionChange.EDIT }.orEmpty()
    var taken by remember(request?.id) { mutableStateOf(changes.map { it.key }.toSet()) }
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle("", "", onBack, help = pl.ambif.ambify.ui.help.Help.CALENDAR)
            val fromGoogle = o.event.createdBy == pl.ambif.ambify.shared.GoogleCalendar.AUTHOR
            Text(v.title, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = Luxury.Text)
            if (fromGoogle) Tag("z Google", Luxury.Info)
            val time = when {
                o.multiDay -> "${o.start.longTitle()} – ${o.end.longTitle()}"
                v.allDay -> "${o.start.longTitle()} · cały dzień"
                else -> "${o.start.longTitle()} · ${v.startTime}–${v.endTime}"
            }
            Text(time.replaceFirstChar { it.uppercase() }, fontSize = 15.sp, color = Luxury.TextMuted)
            when {
                o.event.pending && onDecide != null -> MessageBar(MessageKind.INFO, "Czeka na Twoją decyzję", "Dodane „po zatwierdzeniu”. Inni zobaczą je, gdy stukniesz [[Zatwierdź]].")
                o.event.pending -> MessageBar(MessageKind.INFO, "Czeka na zatwierdzenie", "Inni zobaczą je, gdy zatwierdzi je Admin albo Owner w **Czeka na Ciebie**.")
                o.event.id in ui.waiting -> MessageBar(MessageKind.STATUS, "Czeka na wysłanie", "Zapisane w telefonie; wyślemy, gdy będzie połączenie.", icon = AppIcons.Offline)
            }
            if (changes.isNotEmpty()) {
                ChangeCard(ui, o, request!!, changes, taken) { key -> taken = if (key in taken) taken - key else taken + key }
            } else LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp), spacing = 0.dp) {
                val who = if (v.forAll) "wszyscy" else ui.people(o).orEmpty().joinToString(", ") { if (it.id == ui.viewer.userId) "Ty" else it.name }
                Field("Dla kogo", who)
                v.place?.let { place ->
                    LuxuryDivider()
                    // "Miejsce z pinezką = stuknięcie otwiera mapę" (plansza 3.1).
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp)).clickable {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place)))) }
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Miejsce", fontSize = 13.sp, color = Luxury.TextMuted, modifier = Modifier.width(110.dp))
                        Icon(AppIcons.Pin, contentDescription = null, tint = Luxury.GoldText)
                        Text(place, fontSize = 15.sp, color = Luxury.GoldLink, modifier = Modifier.weight(1f).padding(start = 6.dp))
                    }
                }
                ui.data.category(v.categoryId)?.let { LuxuryDivider(); Field("Kategoria", it.name) }
                val rule = o.event.values.recurrence
                LuxuryDivider()
                Field("Powtarza się", if (rule.frequency == Frequency.NONE) "nie" else describe(rule, java.time.LocalDate.parse(o.event.values.startDate)))
                if (v.reminders.isNotEmpty()) {
                    LuxuryDivider()
                    Field("Przypomnienie", v.reminders.joinToString(", ") { r ->
                        val name = members.firstOrNull { it.id == r.memberId }?.name ?: "?"
                        "$name · ${if (r.kind == ReminderKind.ALARM) "budzik" else "powiadomienie"} ${beforeLabel(r.minutesBefore)} przed"
                    })
                }
            }
            if (changes.isEmpty()) v.description?.let {
                LuxurySectionTitle("OPIS")
                Text(it, fontSize = 15.sp, color = Luxury.Text, lineHeight = 21.sp)
            }
            // Bottom right, small: who added it and when, who sees it (plansza 3.1).
            val added = o.event.createdAt.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }
            val author = members.firstOrNull { it.id == o.event.createdBy }?.name ?: o.event.createdByName.ifEmpty { "Ty" }
            val seen = if (v.viewers.isEmpty()) "${G.adj("cały", "cała", "całe")} ${G.nom}" else v.viewers.joinToString(", ") { t ->
                t.userId?.let { id -> members.firstOrNull { it.id == id }?.name } ?: roles.firstOrNull { it.id == t.roleId }?.name ?: "?"
            }
            Text(
                (if (fromGoogle) "Dodano w Kalendarzu Google" else "Dodał(a) $author") + (added?.let { " · ${it.dayOfMonth}.%02d, ${it.hour}:%02d".format(it.monthValue, it.minute) } ?: "") + "\nWidzi: $seen",
                fontSize = 12.sp, color = Luxury.Quiet, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth(),
            )
            if (!canEdit) MessageBar(MessageKind.INFO, "Nie możesz edytować tego wydarzenia.", "Skontaktuj się z Ownerem ${G.gen}.")
        }
        if (onDecide != null && changes.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Short labels: one line also with large text (S24, 05.12). One change = no "1 z 1".
                AppButton("Odrzuć", ButtonRole.DANGER, Modifier.weight(1f)) { onDecide(false, null) }
                AppButton(if (changes.size == 1) "Zatwierdź" else "Zatwierdź ${taken.size} z ${changes.size}", ButtonRole.MAIN, Modifier.weight(1.4f), enabled = taken.isNotEmpty()) {
                    onDecide(true, if (taken.size == changes.size) null else changes.map { it.key }.filter { it in taken })
                }
            }
        } else if (onDecide != null) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Odrzuć", ButtonRole.DANGER, Modifier.weight(1f)) { onDecide(false, null) }
                AppButton("Zatwierdź", ButtonRole.MAIN, Modifier.weight(1f)) { onDecide(true, null) }
            }
        } else if (canEdit) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Usuń", ButtonRole.DANGER, Modifier.weight(1f), onClick = onDelete)
                AppButton("Edytuj", ButtonRole.MAIN, Modifier.weight(1f), onClick = onEdit)
            }
        }
    }
}

/** Plansza 16b.4/4b: ZMIANA OD … — changed fields with squares, then the unchanged ones as plain text, one card. */
@Composable
private fun ChangeCard(
    ui: CalendarUi, o: EventOccurrence, request: pl.ambif.ambify.shared.AttentionItem,
    changes: List<pl.ambif.ambify.shared.AttentionField>, taken: Set<String>, onToggle: (String) -> Unit,
) {
    val v = o.values
    val keys = changes.map { it.key }.toSet()
    LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), spacing = 0.dp) {
        LuxurySectionTitle("ZMIANA OD: ${request.personName.substringBefore(' ').uppercase()} · CZEKA NA CIEBIE", modifier = Modifier.padding(vertical = 6.dp))
        changes.forEach { f ->
            val on = f.key in taken
            val single = changes.size == 1
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Luxury.GoldText.copy(alpha = 0.05f))
                    .then(if (single) Modifier else Modifier.clickable(role = androidx.compose.ui.semantics.Role.Checkbox) { onToggle(f.key) })
                    .semantics { contentDescription = "${f.label}: ${f.before} na ${f.after}, ${if (on) "przyjmuję" else "nie przyjmuję"}" }
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val shape = RoundedCornerShape(6.dp)
                if (!single) Box(Modifier.padding(top = 2.dp).size(22.dp).clip(shape).then(if (on) Modifier.background(Luxury.GoldFill) else Modifier.border(2.dp, Luxury.GoldDeep, shape)), contentAlignment = Alignment.Center) {
                    if (on) Icon(AppIcons.Check, contentDescription = null, tint = Luxury.OnGold, modifier = Modifier.size(15.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${f.label} · ZMIANA", fontSize = 12.sp, color = Luxury.Quiet)
                    if (on) {
                        Text(f.before, fontSize = 14.sp, color = Luxury.Quiet, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                        Text(f.after, fontSize = 15.sp, color = Luxury.GoldText, fontWeight = FontWeight.Medium)
                    } else {
                        Text(f.before, fontSize = 15.sp, color = Luxury.Text)
                        Text("zostaje · odrzucasz: ${f.after}", fontSize = 12.sp, color = Luxury.Quiet)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        val who = if (v.forAll) "wszyscy" else ui.people(o).orEmpty().joinToString(", ") { if (it.id == ui.viewer.userId) "Ty" else it.name }
        val rest = listOfNotNull(
            ("forWho" !in keys).takeIf { it }?.let { "Dla kogo" to who },
            ("place" !in keys && !v.place.isNullOrBlank()).takeIf { it }?.let { "Miejsce" to v.place!! },
            ("category" !in keys).takeIf { it }?.let { ui.data.category(v.categoryId)?.let { c -> "Kategoria" to c.name } },
            ("recurrence" !in keys && o.event.values.recurrence.frequency != Frequency.NONE).takeIf { it }?.let {
                "Powtarza się" to describe(o.event.values.recurrence, java.time.LocalDate.parse(o.event.values.startDate))
            },
            ("description" !in keys && !v.description.isNullOrBlank()).takeIf { it }?.let { "Opis" to v.description!! },
        )
        rest.forEach { (label, value) ->
            LuxuryDivider()
            Column(Modifier.fillMaxWidth().padding(start = 38.dp, top = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, fontSize = 12.sp, color = Luxury.Quiet)
                Text(value, fontSize = 15.sp, color = Luxury.Text)
            }
        }
    }
    Text(
        if (changes.size == 1) "Zmiana wejdzie po zatwierdzeniu."
        else if (taken.size == changes.size) "Zaznaczone zmiany wejdą po zatwierdzeniu. Odznacz pole, którego nie przyjmujesz."
        else "Nieprzyjęte pola zostaną jak były. ${request.personName.substringBefore(' ')} dostanie informację, co przyjęto.",
        fontSize = 12.sp, color = Luxury.Quiet,
    )
}

@Composable
private fun Field(label: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = Luxury.TextMuted, modifier = Modifier.width(110.dp))
        Text(value, fontSize = 15.sp, color = Luxury.Text, modifier = Modifier.weight(1f))
    }
}

/**
 * Plansza 3.4: "Usunąć wydarzenie?" / "Zapisać zmiany?" for a repeated event — "Tylko to" (default), "To i następne",
 * "Wszystkie". [action] is the button's word ("Usuń" or "Zapisz").
 */
@Composable
internal fun ScopeDialog(title: String, o: EventOccurrence, action: String, danger: Boolean, onDismiss: () -> Unit, onPick: (Scope) -> Unit) {
    var scope by remember { mutableStateOf(Scope.ONLY) }
    val rule = describe(o.event.values.recurrence, java.time.LocalDate.parse(o.event.values.startDate))
    LuxuryPopup(onDismiss = onDismiss, header = null, footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
            AppButton(action, if (danger) ButtonRole.DANGER_CONFIRM else ButtonRole.MAIN, Modifier.weight(1f)) { onPick(scope); onDismiss() }
        }
    }) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Luxury.Text)
        Text("„${o.values.title}” powtarza się: $rule.", fontSize = 14.sp, color = Luxury.TextMuted)
        listOf(
            Scope.ONLY to "Tylko to — ${o.date.dayOfMonth}.%02d".format(o.date.monthValue),
            Scope.FOLLOWING to "To i następne",
            Scope.ALL to "Wszystkie",
        ).forEach { (option, label) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).click { scope = option },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                androidx.compose.material3.RadioButton(selected = scope == option, onClick = { scope = option },
                    colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = Luxury.GoldText))
                Text(label, fontSize = 15.sp, color = Luxury.Text)
            }
        }
    }
}
