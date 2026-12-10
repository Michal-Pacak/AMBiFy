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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.ambif.ambify.features.account.ScreenTitle
import pl.ambif.ambify.features.calendar.data.CalendarFilter
import pl.ambif.ambify.features.calendar.data.CalendarSettingsLocal
import pl.ambif.ambify.features.calendar.data.CalendarViewKind
import pl.ambif.ambify.features.calendar.data.ColorBy
import pl.ambif.ambify.features.calendar.data.ExtraType
import pl.ambif.ambify.features.calendar.data.colorOf
import pl.ambif.ambify.features.timetable.Chip
import pl.ambif.ambify.features.timetable.LinkRow
import pl.ambif.ambify.shared.CalendarCategory
import pl.ambif.ambify.shared.CalendarColors
import pl.ambif.ambify.shared.Calendars
import pl.ambif.ambify.shared.Member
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

/** The names of the 8 colours, for TalkBack (order of [CalendarHues]). */
private val HueNames = listOf("niebieski", "różowy", "zielony", "fioletowy", "koralowy", "limonkowy", "brązowy", "granatowy")

// --- 2.1 „Pokaż w kalendarzu” ---

/**
 * Plansza 2.1: the funnel. People and roles as chips, "Tylko ja" / "Wszyscy" in one tap, the circle's categories
 * (and "bez kategorii"), the fixed types below. Every tap is saved at once (the last setting stays — 27.11).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterPopup(
    ui: CalendarUi,
    roles: List<Role>,
    onChange: (CalendarFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val filter = ui.settings.filter
    fun toggle(set: Set<String>, id: String) = if (id in set) set - id else set + id
    LuxuryPopup(
        onDismiss = onDismiss,
        header = { Text("Pokaż w kalendarzu", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Luxury.Text) },
        footer = { AppButton("Zamknij", ButtonRole.MAIN, Modifier.fillMaxWidth(), onClick = onDismiss) },
    ) {
        LuxurySectionTitle("OSOBY")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ui.members.forEach { m ->
                val on = m.id !in filter.hiddenPeople
                Chip(if (m.id == ui.viewer.userId) "${m.name} (Ty)" else m.name, on) {
                    onChange(filter.copy(hiddenPeople = toggle(filter.hiddenPeople, m.id)))
                }
            }
        }
        val circleRoles = roles.filter { r -> ui.members.any { it.role.id == r.id } }
        if (circleRoles.size > 1) {
            LuxurySectionTitle("ROLE")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                circleRoles.forEach { r ->
                    Chip(r.name, r.id !in filter.hiddenRoles) { onChange(filter.copy(hiddenRoles = toggle(filter.hiddenRoles, r.id))) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton("Tylko ja", ButtonRole.NORMAL, Modifier.weight(1f), compact = true) {
                onChange(filter.copy(hiddenPeople = ui.members.map { it.id }.filter { it != ui.viewer.userId }.toSet(), hiddenRoles = emptySet()))
            }
            AppButton("Wszyscy", ButtonRole.NORMAL, Modifier.weight(1f), compact = true) {
                onChange(filter.copy(hiddenPeople = emptySet(), hiddenRoles = emptySet()))
            }
        }
        LuxurySectionTitle("KATEGORIE")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (ui.data.categories.map { it.id to it.name } + (CalendarFilter.NO_CATEGORY to "bez kategorii")).forEach { (id, name) ->
                Chip(name, id !in filter.hiddenCategories) { onChange(filter.copy(hiddenCategories = toggle(filter.hiddenCategories, id))) }
            }
        }
        LuxurySectionTitle("DODATKOWO")
        listOf(ExtraType.HOLIDAYS to "Święta i dni wolne", ExtraType.BREAKS to "Przerwy szkolne", ExtraType.ACTIVITIES to "Zajęcia dodatkowe").forEach { (type, label) ->
            val on = type !in filter.hiddenTypes
            SwitchRow(label, on) { onChange(filter.copy(hiddenTypes = if (on) filter.hiddenTypes + type else filter.hiddenTypes - type)) }
        }
    }
}

@Composable
private fun SwitchRow(label: String, on: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onToggle), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 15.sp, color = Luxury.Text, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(checkedTrackColor = Luxury.GoldButton, checkedThumbColor = Luxury.OnGold))
    }
}

// --- 2.3 Ustawienia Kalendarza ---

/**
 * Plansza 2.3. Personal: colouring and the start view (and the first day of the week). Shared by the circle: the
 * people's colours and the categories — changed by those the matrix lets ("Kategorie kręgu"), others see them only.
 * The SCHOOL section (plansza 6b.1): the voivodeship and the school days off, changed by "Dni wolne w szkole".
 */
@Composable
internal fun CalendarSettingsScreen(
    ui: CalendarUi,
    canEditShared: Boolean,
    onBack: () -> Unit,
    canSchoolDays: Boolean,
    onRegion: (pl.ambif.ambify.shared.Region) -> Unit,
    onDaysOff: () -> Unit,
    onLocal: ((CalendarSettingsLocal) -> CalendarSettingsLocal) -> Unit,
    onPersonColor: (String, Int) -> Unit,
    onSaveCategory: (CalendarCategory) -> Unit,
    onDeleteCategory: (CalendarCategory) -> Unit,
) {
    var picker by remember { mutableStateOf<String?>(null) }
    var personFor by remember { mutableStateOf<Member?>(null) }
    // A category being edited; id "" = a new one.
    var category by remember { mutableStateOf<CalendarCategory?>(null) }
    var regionOpen by remember { mutableStateOf(false) }
    val s = ui.settings
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Ustawienia Kalendarza", "", onBack = onBack, help = pl.ambif.ambify.ui.help.Help.CALENDAR)
        LuxurySectionTitle("KOLORUJ WEDŁUG")
        Segmented(listOf(ColorBy.PEOPLE to "Osób", ColorBy.CATEGORIES to "Kategorii"), s.colorBy) { by -> onLocal { it.copy(colorBy = by) } }
        LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
            LinkRow("Widok startowy", viewName(s.startView)) { picker = "view" }
            LuxuryDivider()
            LinkRow("Tydzień zaczyna się w", if (s.weekStart == 7) "niedzielę" else "poniedziałek") { picker = "week" }
        }
        if (!canEditShared) MessageBar(MessageKind.INFO, "Nie możesz zmieniać kolorów ani kategorii.", "Skontaktuj się z Ownerem ${G.gen}.")
        LuxurySectionTitle("KOLORY OSÓB · WSPÓLNE DLA ${G.GEN}")
        LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
            ui.members.forEachIndexed { i, m ->
                if (i > 0) LuxuryDivider()
                ColorRow(ui.memberColor(m.id), if (m.id == ui.viewer.userId) "${m.name} (Ty)" else m.name, canEditShared) { personFor = m }
            }
        }
        LuxurySectionTitle("KATEGORIE ${G.GEN}")
        LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
            ui.data.categories.forEachIndexed { i, c ->
                if (i > 0) LuxuryDivider()
                ColorRow(hue(c.color), c.name, canEditShared) { category = c }
            }
            if (canEditShared) {
                LuxuryDivider()
                val full = ui.data.categories.size >= Calendars.MAX_CATEGORIES
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = !full) {
                        category = CalendarCategory("", "", firstFree(ui.data.categories.map { it.color }), position = 0)
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("+ Dodaj kategorię", fontSize = 15.sp, color = if (full) Luxury.Quiet else Luxury.GoldText, modifier = Modifier.weight(1f))
                    Text("${ui.data.categories.size} z ${Calendars.MAX_CATEGORIES}", fontSize = 13.sp, color = Luxury.TextMuted)
                }
            }
        }
        // Plansza 6b.1.
        SchoolSection(ui.data.region, schoolDaysOff(ui.data.events, ui.today).size, ui.today, canSchoolDays, onRegion = { regionOpen = true }, onDaysOff = onDaysOff)
        androidx.compose.foundation.layout.Spacer(Modifier.heightIn(min = 24.dp))
    }
    if (regionOpen) RegionPopup(ui.data.region, ui.today, onDismiss = { regionOpen = false }, onSave = onRegion)
    when (picker) {
        "view" -> ChoicePopup("Widok startowy", CalendarViewKind.entries.map { it to viewName(it) }, s.startView, { picker = null }) { v -> onLocal { it.copy(startView = v) } }
        "week" -> ChoicePopup("Tydzień zaczyna się w", listOf(1 to "poniedziałek", 7 to "niedzielę"), s.weekStart, { picker = null }) { d -> onLocal { it.copy(weekStart = d) } }
    }
    personFor?.let { m ->
        // Decision 05.12: a person's colour only from the palette, one taken by someone else is not offered
        // (unless the circle has more people than colours).
        val others = ui.members.filter { it.id != m.id }
        val taken = if (ui.members.size > CalendarColors.COUNT) emptySet() else others.map { ui.data.colorOf(it.id, ui.members) }.toSet()
        PersonColorPopup(m.name, ui.data.colorOf(m.id, ui.members), taken, onDismiss = { personFor = null }) { onPersonColor(m.id, it) }
    }
    category?.let { c ->
        val uses = ui.data.events.count { e -> e.values.categoryId == c.id || e.exceptions.any { it.values?.categoryId == c.id } }
        CategoryPopup(c, ui.data.categories, uses, onDismiss = { category = null }, onSave = onSaveCategory, onDelete = onDeleteCategory)
    }
}

private fun viewName(v: CalendarViewKind) = when (v) {
    CalendarViewKind.DAY -> "Dzień"
    CalendarViewKind.WEEK -> "Tydzień"
    CalendarViewKind.MONTH -> "Miesiąc"
    CalendarViewKind.AGENDA -> "Agenda"
}

/** The first colour no category has yet (all taken: the first one). */
private fun firstFree(used: List<Int>): Int = (0 until CalendarColors.COUNT).firstOrNull { it !in used } ?: 0

@Composable
private fun <T> Segmented(options: List<Pair<T, String>>, current: T, onPick: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).border(1.dp, Luxury.Faint, RoundedCornerShape(20.dp)).padding(3.dp)) {
        options.forEach { (value, label) ->
            val on = value == current
            Box(
                Modifier.weight(1f).heightIn(min = 34.dp).clip(RoundedCornerShape(17.dp))
                    .then(if (on) Modifier.background(Luxury.GoldFill) else Modifier).clickable { onPick(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 14.sp, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, color = if (on) Luxury.OnGold else Luxury.TextMuted)
            }
        }
    }
}

@Composable
private fun ColorRow(color: Color, label: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 15.sp, color = Luxury.Text, modifier = Modifier.weight(1f))
        if (enabled) Icon(AppIcons.Forward, contentDescription = null, tint = Luxury.GoldText, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun <T> ChoicePopup(title: String, options: List<Pair<T, String>>, current: T, onDismiss: () -> Unit, onPick: (T) -> Unit) {
    LuxuryPopup(onDismiss = onDismiss) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Luxury.Text)
        options.forEach { (value, label) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable { onPick(value); onDismiss() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, fontSize = 15.sp, color = Luxury.Text, modifier = Modifier.weight(1f))
                if (value == current) Icon(AppIcons.Check, contentDescription = "wybrane", tint = Luxury.GoldText)
            }
        }
    }
}

/** Plansza 2.4: the 8 colours, 4 in a row; [taken] ones are dimmed and cannot be tapped. */
@Composable
private fun Palette(chosen: Int, taken: Set<Int>, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        (0 until CalendarColors.COUNT).chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { i ->
                    val busy = i in taken && i != chosen
                    val on = i == chosen
                    Box(
                        Modifier.weight(1f).aspectRatio(1.6f)
                            .clickable(enabled = !busy) { onPick(i) }
                            .semantics { contentDescription = HueNames[i] + when { on -> ", wybrany"; busy -> ", zajęty"; else -> "" } },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.matchParentSize()
                                .then(if (busy) Modifier.alpha(0.2f) else Modifier)  // before the background, or it stays bright
                                .clip(RoundedCornerShape(14.dp)).background(hue(i))
                                .then(if (on) Modifier.border(3.dp, Luxury.Text, RoundedCornerShape(14.dp)) else Modifier),
                        )
                        // Michał 07.12: dimming alone is too little — a taken colour is also crossed out.
                        if (busy) androidx.compose.foundation.Canvas(Modifier.matchParentSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
                            drawLine(Color(0xFFE8E2D4), androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, 0f),
                                strokeWidth = 3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        }
                        if (on) Icon(AppIcons.Check, contentDescription = null, tint = Color(0xFF14141A))
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonColorPopup(name: String, current: Int, taken: Set<Int>, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var chosen by remember { mutableStateOf(current) }
    LuxuryPopup(
        onDismiss = onDismiss,
        header = { Text("Kolor: $name", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Luxury.Text) },
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton("Zapisz", ButtonRole.MAIN, Modifier.weight(1f)) { if (chosen != current) onSave(chosen); onDismiss() }
            }
        },
    ) {
        Palette(chosen, taken) { chosen = it }
        if (taken.isNotEmpty()) Text("Przekreślone kolory mają już inne osoby w ${G.loc}.", fontSize = 12.sp, color = Luxury.TextMuted)
    }
}

@Composable
private fun CategoryPopup(
    category: CalendarCategory,
    all: List<CalendarCategory>,
    uses: Int,
    onDismiss: () -> Unit,
    onSave: (CalendarCategory) -> Unit,
    onDelete: (CalendarCategory) -> Unit,
) {
    val isNew = category.id.isEmpty()
    var name by remember { mutableStateOf(category.name) }
    var color by remember { mutableStateOf(category.color) }
    var tried by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val trimmed = name.trim()
    val error = when {
        trimmed.isEmpty() -> "Wpisz nazwę."
        all.any { it.id != category.id && it.name.equals(trimmed, ignoreCase = true) } -> "Kategoria „$trimmed” już jest."
        else -> null
    }
    LuxuryPopup(
        onDismiss = onDismiss,
        header = { Text(if (isNew) "Nowa kategoria" else "Kategoria", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Luxury.Text) },
        footer = {
            // B-015: the buttons pinned above the keyboard; "Usuń" first, on its own row.
            if (!isNew) AppButton("Usuń", ButtonRole.DANGER, Modifier.fillMaxWidth()) { asking = true }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton("Zapisz", ButtonRole.MAIN, Modifier.weight(1f)) {
                    tried = true
                    if (error == null) {
                        onSave(category.copy(id = category.id.ifEmpty { java.util.UUID.randomUUID().toString() }, name = trimmed, color = color))
                        onDismiss()
                    }
                }
            }
        },
    ) {
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(Calendars.MAX_CATEGORY_NAME) },
            label = { Text("Nazwa") }, singleLine = true, isError = tried && error != null, modifier = Modifier.fillMaxWidth(),
        )
        if (tried && error != null) FieldError(error)
        LuxurySectionTitle("KOLOR")
        // Michał 07.12: each category its own colour — the others' colours crossed out, as for people.
        val taken = all.filter { it.id != category.id }.map { it.color }.toSet()
        Palette(color, taken) { color = it }
        if (taken.isNotEmpty()) Text("Przekreślone kolory mają już inne kategorie.", fontSize = 12.sp, color = Luxury.TextMuted)
    }
    if (asking) {
        pl.ambif.ambify.ui.theme.LuxuryAlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Usunąć „${category.name}”?") },
            text = {
                Text(
                    if (uses == 0) "Żadne wydarzenie nie ma tej kategorii."
                    else "$uses ${wydarzen(uses)} straci kategorię i będzie „bez kategorii”. Same wydarzenia zostają.",
                )
            },
            dismissButton = { AppButton("Anuluj", ButtonRole.NORMAL) { asking = false } },
            confirmButton = { AppButton("Usuń", ButtonRole.DANGER_CONFIRM) { onDelete(category); asking = false; onDismiss() } },
        )
    }
}

private fun wydarzen(n: Int): String = when {
    n == 1 -> "wydarzenie"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "wydarzenia"
    else -> "wydarzeń"
}
