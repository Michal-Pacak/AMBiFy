package pl.ambif.ambify.features.calendar

import android.content.Intent
import android.net.Uri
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
    /** Plansza 5.2: the approver decides right here (the request of this event in "Czeka na Ciebie"). */
    onDecide: ((Boolean) -> Unit)? = null,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val v = o.values
    val members: List<Member> = ui.members
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle("", "", onBack)
            Text(v.title, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = Luxury.Text)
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
            LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp), spacing = 0.dp) {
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
            v.description?.let {
                LuxurySectionTitle("OPIS")
                Text(it, fontSize = 15.sp, color = Luxury.Text, lineHeight = 21.sp)
            }
            // Bottom right, small: who added it and when, who sees it (plansza 3.1).
            val added = o.event.createdAt.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }
            val author = members.firstOrNull { it.id == o.event.createdBy }?.name ?: o.event.createdByName.ifEmpty { "Ty" }
            val seen = if (v.viewers.isEmpty()) "cały krąg" else v.viewers.joinToString(", ") { t ->
                t.userId?.let { id -> members.firstOrNull { it.id == id }?.name } ?: roles.firstOrNull { it.id == t.roleId }?.name ?: "?"
            }
            Text(
                "Dodał(a) $author" + (added?.let { " · ${it.dayOfMonth}.%02d, ${it.hour}:%02d".format(it.monthValue, it.minute) } ?: "") + "\nWidzi: $seen",
                fontSize = 12.sp, color = Luxury.Quiet, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth(),
            )
            if (!canEdit) MessageBar(MessageKind.INFO, "Nie możesz edytować tego wydarzenia.", "Skontaktuj się z Ownerem kręgu.")
        }
        if (onDecide != null) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Odrzuć", ButtonRole.DANGER, Modifier.weight(1f)) { onDecide(false) }
                AppButton("Zatwierdź", ButtonRole.MAIN, Modifier.weight(1f)) { onDecide(true) }
            }
        } else if (canEdit) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Usuń", ButtonRole.DANGER, Modifier.weight(1f), onClick = onDelete)
                AppButton("Edytuj", ButtonRole.MAIN, Modifier.weight(1f), onClick = onEdit)
            }
        }
    }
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
