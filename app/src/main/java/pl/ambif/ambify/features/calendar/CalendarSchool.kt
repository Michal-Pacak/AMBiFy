package pl.ambif.ambify.features.calendar

import pl.ambif.ambify.core.words.G
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import pl.ambif.ambify.features.account.ScreenTitle
import pl.ambif.ambify.features.calendar.data.BreakLine
import pl.ambif.ambify.features.timetable.DateDialog
import pl.ambif.ambify.features.timetable.FieldButton
import pl.ambif.ambify.shared.BreakKind
import pl.ambif.ambify.shared.CalendarEvent
import pl.ambif.ambify.shared.EventKind
import pl.ambif.ambify.shared.PolishHolidays
import pl.ambif.ambify.shared.Region
import pl.ambif.ambify.shared.SchoolYears
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.ButtonRole
import pl.ambif.ambify.ui.components.FieldError
import pl.ambif.ambify.ui.components.MessageBar
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.icons.AppIcons
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryAlertDialog
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxuryPopup
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

// --- Plansza 6b: the SCHOOL section, the voivodeship and the school days off ---

/** The next winter holidays of [region] by the MEN calendar ("1–14.02.2027"), or null. */
internal fun winterHolidays(region: Region?, today: LocalDate): String? =
    SchoolYears.breaks(region, today, today.plusYears(1)).firstOrNull { it.kind == BreakKind.WINTER }
        ?.let { "${range(LocalDate.parse(it.from), LocalDate.parse(it.to))}.${LocalDate.parse(it.to).year}" }

/** The school days off of the circle, the coming ones first, then the past ones (newest first). */
internal fun schoolDaysOff(events: List<CalendarEvent>, today: LocalDate): List<CalendarEvent> {
    val all = events.filter { it.values.kind == EventKind.SCHOOL_DAY_OFF && !it.deleted }
    val (past, coming) = all.partition { LocalDate.parse(it.values.endDate).isBefore(today) }
    return coming.sortedBy { it.values.startDate } + past.sortedByDescending { it.values.startDate }
}

private fun dates(from: LocalDate, to: LocalDate): String {
    val day = listOf("pn.", "wt.", "śr.", "czw.", "pt.", "sob.", "ndz.")[from.dayOfWeek.value - 1]
    return if (from == to) "$day ${from.dayMonth()}.${from.year}" else "${range(from, to)}.${to.year}"
}

/** Plansza 6b.1: the SCHOOL section of the Calendar settings (shared by the circle). */
@Composable
internal fun SchoolSection(region: Region?, daysOff: Int, today: LocalDate, canEdit: Boolean, onRegion: () -> Unit, onDaysOff: () -> Unit) {
    LuxurySectionTitle("SZKOŁA · WSPÓLNE DLA ${G.GEN}")
    LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
        SchoolRow(
            "Województwo",
            region?.let { r -> winterHolidays(r, today)?.let { "ferie zimowe $it" } } ?: "nie wybrane — ferie się nie pokażą",
            region?.label ?: "wybierz", canEdit || region != null, canEdit, onRegion,
        )
        LuxuryDivider()
        // Everyone may open the list (to see the days); only those the matrix lets add or change them.
        SchoolRow("Dni wolne w szkole", "ustalone przez szkołę, np. dzień dyrektora", "$daysOff", true, true, onDaysOff)
    }
    Text(
        "Święta liczymy sami, przerwy i ferie są z kalendarza roku szkolnego MEN. Dni wolne ustalone przez szkołę trzeba wpisać tutaj.",
        fontSize = 12.sp, color = Luxury.TextMuted,
    )
}

@Composable
private fun SchoolRow(title: String, sub: String, value: String, valueGold: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(enabled = enabled, onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = Luxury.Text)
            Text(sub, fontSize = 12.sp, color = Luxury.Quiet)
        }
        Text(value, fontSize = 15.sp, color = if (valueGold && enabled) Luxury.GoldText else Luxury.TextMuted)
        if (enabled) Icon(AppIcons.Forward, contentDescription = null, tint = Luxury.GoldText, modifier = Modifier.size(18.dp))
    }
}

/** Plansza 6b.2: the voivodeship decides the winter holidays. */
@Composable
internal fun RegionPopup(current: Region?, today: LocalDate, onDismiss: () -> Unit, onSave: (Region) -> Unit) {
    var chosen by remember { mutableStateOf(current) }
    LuxuryPopup(
        onDismiss = onDismiss,
        header = {
            Text("Województwo", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Luxury.Text)
            Text("Od niego zależy termin ferii zimowych.", fontSize = 13.sp, color = Luxury.TextMuted)
        },
        footer = {
            chosen?.let { r -> winterHolidays(r, today)?.let { MessageBar(MessageKind.INFO, "Ferie zimowe: $it", "w województwie ${r.label.removeSuffix("kie")}kim") } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton("Zapisz", ButtonRole.MAIN, Modifier.weight(1f)) { chosen?.let { if (it != current) onSave(it) }; onDismiss() }
            }
        },
    ) {
        // Polish order: "łódzkie" after "lubuskie", "małopolskie" before "mazowieckie".
        val polish = java.text.Collator.getInstance(java.util.Locale.forLanguageTag("pl"))
        Region.entries.sortedWith(compareBy(polish) { it.label }).forEach { r ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(10.dp)).clickable { chosen = r },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = r == chosen, onClick = { chosen = r }, colors = RadioButtonDefaults.colors(selectedColor = Luxury.GoldButton))
                Text(r.label, fontSize = 15.sp, color = Luxury.Text)
            }
        }
    }
}

/** Plansza 6b.3: the days off set by the school; Owner/Admin add, change and delete them. */
@Composable
internal fun DaysOffScreen(
    events: List<CalendarEvent>,
    today: LocalDate,
    canEdit: Boolean,
    onBack: () -> Unit,
    onSave: (CalendarEvent?, String, LocalDate, LocalDate) -> Unit,
    onDelete: (CalendarEvent) -> Unit,
) {
    // The day off being edited; "new" = a new one.
    var editing by remember { mutableStateOf<String?>(null) }
    val list = schoolDaysOff(events, today)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Dni wolne w szkole", "", onBack = onBack, help = pl.ambif.ambify.ui.help.Help.CALENDAR)
        if (!canEdit) MessageBar(MessageKind.INFO, "Nie możesz zmieniać dni wolnych.", "Skontaktuj się z Ownerem ${G.gen}.")
        LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
            if (list.isEmpty()) Text("Nie ma jeszcze żadnego dnia wolnego.", fontSize = 14.sp, color = Luxury.Quiet, modifier = Modifier.padding(vertical = 14.dp))
            list.forEachIndexed { i, e ->
                if (i > 0) LuxuryDivider()
                val from = LocalDate.parse(e.values.startDate)
                val to = LocalDate.parse(e.values.endDate)
                val past = to.isBefore(today)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = canEdit) { editing = e.id }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(e.values.title, fontSize = 15.sp, color = if (past) Luxury.Quiet else Luxury.Text)
                        Text(dates(from, to) + if (past) " · minął" else "", fontSize = 12.sp, color = Luxury.Quiet)
                    }
                    if (canEdit) Icon(AppIcons.Forward, contentDescription = null, tint = Luxury.GoldText, modifier = Modifier.size(18.dp))
                }
            }
            if (canEdit) {
                if (list.isNotEmpty()) LuxuryDivider()
                Text(
                    "+ Dodaj dzień wolny", fontSize = 15.sp, color = Luxury.GoldText,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { editing = "new" }.padding(vertical = 15.dp),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    editing?.let { id ->
        val event = list.firstOrNull { it.id == id }
        DayOffPopup(event, today, onDismiss = { editing = null }, onSave = { name, from, to -> onSave(event, name, from, to) }, onDelete = { event?.let(onDelete) })
    }
}

/** Plansza 6b.3: name, from–to; always all day, for the whole circle, without reminders. */
@Composable
internal fun DayOffPopup(event: CalendarEvent?, today: LocalDate, onDismiss: () -> Unit, onSave: (String, LocalDate, LocalDate) -> Unit, onDelete: () -> Unit) {
    var name by remember { mutableStateOf(event?.values?.title.orEmpty()) }
    var from by remember { mutableStateOf(event?.values?.startDate?.let(LocalDate::parse) ?: today) }
    var to by remember { mutableStateOf(event?.values?.endDate?.let(LocalDate::parse) ?: today) }
    var picker by remember { mutableStateOf<String?>(null) }
    var tried by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val nameError = if (name.isBlank()) "Wpisz nazwę." else null
    LuxuryPopup(
        onDismiss = onDismiss,
        header = { Text(if (event == null) "Nowy dzień wolny" else "Dzień wolny", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Luxury.Text) },
        footer = {
            if (event != null) AppButton("Usuń", ButtonRole.DANGER, Modifier.fillMaxWidth()) { asking = true }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton("Zapisz", ButtonRole.MAIN, Modifier.weight(1f)) {
                    tried = true
                    if (nameError == null) { onSave(name.trim(), from, to); onDismiss() }
                }
            }
        },
    ) {
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(80) }, label = { Text("Nazwa") }, singleLine = true,
            isError = tried && nameError != null, modifier = Modifier.fillMaxWidth(),
        )
        if (tried && nameError != null) FieldError(nameError)
        DateRow("Od", from) { picker = "from" }
        DateRow("Do", to) { picker = "to" }
        MessageBar(MessageKind.INFO, "Cały dzień, dla ${G.adj("całego", "całej", "całego")} ${G.gen}", "Zajęcia z „Pomijaj dni wolne” tego dnia się nie pokażą.")
    }
    when (picker) {
        // "Do" follows "Od" forward, and cannot be before it.
        "from" -> DateDialog(from, onDismiss = { picker = null }) { d -> from = d; if (to.isBefore(d)) to = d }
        "to" -> DateDialog(to, onDismiss = { picker = null }, notBefore = from) { to = it }
    }
    if (asking && event != null) {
        LuxuryAlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Usunąć „${event.values.title}”?") },
            text = { Text("Dzień wolny zniknie z kalendarza ${G.adj("całego", "całej", "całego")} ${G.gen}.") },
            dismissButton = { AppButton("Anuluj", ButtonRole.NORMAL) { asking = false } },
            confirmButton = { AppButton("Usuń", ButtonRole.DANGER_CONFIRM) { onDelete(); asking = false; onDismiss() } },
        )
    }
}

@Composable
private fun DateRow(label: String, date: LocalDate, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, fontSize = 15.sp, color = Luxury.Text, modifier = Modifier.size(width = 36.dp, height = 24.dp))
        FieldButton(dates(date, date), Modifier.weight(1f), onClick)
    }
}

// --- Plansza 6.3: the details of a holiday, a break or a school day off ---

/** Read-only, except a day off for those who may change it ([onEdit]). */
@Composable
internal fun DayLinesDetails(
    date: LocalDate,
    holiday: PolishHolidays.Holiday?,
    breaks: List<BreakLine>,
    students: List<Pair<String, String>>,
    canEdit: Boolean,
    onBack: () -> Unit,
    onEdit: (CalendarEvent) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenTitle("", "", onBack = onBack, help = pl.ambif.ambify.ui.help.Help.CALENDAR)
        holiday?.let { h ->
            Tag("ŚWIĘTO", HolidayColor)
            Text(h.name, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Luxury.Text)
            Text("${WEEKDAYS[date.dayOfWeek.value - 1].replaceFirstChar { it.uppercase() }}, ${date.dayOfMonth} ${MONTHS_OF[date.monthValue - 1]} ${date.year} · cały dzień", fontSize = 15.sp, color = Luxury.TextMuted)
            Text("Dzień ustawowo wolny od pracy.", fontSize = 13.sp, color = Luxury.TextMuted)
            Spacer(Modifier.height(12.dp))
        }
        breaks.forEach { line ->
            Tag(if (line.dayOff != null) "WOLNE" else "PRZERWA", BreakColor)
            Text(line.name, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Luxury.Text)
            Text(
                if (line.from == line.to) "${line.from.dayOfMonth} ${MONTHS_OF[line.from.monthValue - 1]} ${line.from.year}"
                else "${range(line.from, line.to)}.${line.to.year}",
                fontSize = 15.sp, color = Luxury.TextMuted,
            )
            Text(
                if (line.dayOff != null) "Dzień wolny ustalony przez szkołę, wpisany w ${G.loc}." else "Według kalendarza roku szkolnego MEN.",
                fontSize = 12.sp, color = Luxury.Quiet,
            )
            line.dayOff?.let { off -> if (canEdit) AppButton("Edytuj", ButtonRole.NORMAL, Modifier.fillMaxWidth()) { onEdit(off) } }
            Spacer(Modifier.height(12.dp))
        }
        // Who has no lessons: the students of the Plan lekcji, once for all the breaks of the day.
        if (breaks.isNotEmpty() && students.isNotEmpty()) {
            LuxurySectionTitle("BEZ LEKCJI")
            LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
                students.forEachIndexed { i, (name, school) ->
                    if (i > 0) LuxuryDivider()
                    // A school's full name is long: under the name, not beside it.
                    Column(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(vertical = 8.dp)) {
                        Text(name, fontSize = 15.sp, color = Luxury.Text)
                        if (school.isNotBlank()) Text(school, fontSize = 12.sp, color = Luxury.Quiet)
                    }
                }
            }
        }
    }
}
