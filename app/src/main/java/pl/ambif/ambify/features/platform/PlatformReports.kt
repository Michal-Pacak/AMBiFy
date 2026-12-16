package pl.ambif.ambify.features.platform

import pl.ambif.ambify.core.words.G
import pl.ambif.ambify.ui.components.ButtonRole
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.shared.ReportKind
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import pl.ambif.ambify.BuildConfig
import pl.ambif.ambify.core.network.ServerApi
import pl.ambif.ambify.core.network.ServerError
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.features.reports.ReportRow
import pl.ambif.ambify.features.reports.ServerShot
import pl.ambif.ambify.features.reports.StatusChip
import pl.ambif.ambify.features.reports.ZoomDialog
import pl.ambif.ambify.features.reports.day
import pl.ambif.ambify.features.settings.SettingsLayout
import pl.ambif.ambify.features.timetable.FramedButton
import pl.ambif.ambify.features.timetable.GoldButton
import pl.ambif.ambify.shared.PlatformReport
import pl.ambif.ambify.shared.ReportRules
import pl.ambif.ambify.shared.ReportStatus
import pl.ambif.ambify.shared.ReportUpdate
import pl.ambif.ambify.ui.components.MessageBar
import pl.ambif.ambify.ui.components.MessageChip
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.help.Help
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryOpenButton
import pl.ambif.ambify.ui.theme.LuxuryPopup
import pl.ambif.ambify.ui.theme.LuxurySectionTitle
import pl.ambif.ambify.ui.theme.PopupButtons

/** All reports as last fetched, shared by the card, the list and one report. */
private object PlatformReportsStore {
    val all = MutableStateFlow<List<PlatformReport>?>(null)
    suspend fun refresh(api: ServerApi) { runCatching { api.platformReports() }.onSuccess { all.value = it } }
}

/** The card at the top of the Platform screen (board 4): counts and the way in. */
@Composable
internal fun PlatformReportsCard(onOpen: () -> Unit) {
    val api = LocalAppSession.current.api
    val all by PlatformReportsStore.all.collectAsState()
    LaunchedEffect(Unit) { PlatformReportsStore.refresh(api) }
    val fresh = all.orEmpty().count { it.report.status == ReportStatus.SENT || it.report.status == ReportStatus.TRIAGE }
    val fixing = all.orEmpty().count { it.report.status == ReportStatus.IN_FIX }
    LuxuryCard(contentPadding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // B-008: the chip sits under the title (beside it, it got squeezed and broke into letters on the S24).
                LuxurySectionTitle("Błędy i pomysły")
                if (fresh > 0) MessageChip(MessageKind.STATUS, "$fresh ${pl.ambif.ambify.features.lists.plural(fresh, "nowe", "nowe", "nowych")}")
                Text(
                    if (all == null) "Wczytuję…" else "$fixing w naprawie · ${all.orEmpty().size} razem",
                    fontSize = 14.sp, color = Luxury.TextMuted,
                )
            }
            LuxuryOpenButton("Otwórz: Zgłoszenia", onClick = onOpen, modifier = Modifier.padding(start = 12.dp))
        }
    }
}

private enum class Filter(val label: String, val statuses: Set<ReportStatus>) {
    // B-017: "Wszystkie" first and chosen by default.
    ALL("Wszystkie", ReportStatus.entries.toSet()),
    // 0.8.1: "W analizie" is still new — nothing decided yet.
    NEW("Nowe", setOf(ReportStatus.SENT, ReportStatus.TRIAGE)),
    ACCEPTED("Przyjęte", setOf(ReportStatus.ACCEPTED)),
    FIXING("W naprawie", setOf(ReportStatus.IN_FIX)),
    DONE("Naprawione", setOf(ReportStatus.FIXED)),
    // 0.7.10: "Odrzucone" instead of "Wyjaśnione".
    REJECTED("Odrzucone", setOf(ReportStatus.REJECTED)),
}

/** D1: what the team decided a report is; "Wszystkie" also shows the ones not decided yet. */
private enum class KindFilter(val label: String, val kinds: Set<ReportKind?>) {
    ALL("Wszystkie", setOf(null, ReportKind.BUG, ReportKind.IDEA)),
    BUGS("Błędy", setOf(ReportKind.BUG)),
    IDEAS("Pomysły", setOf(ReportKind.IDEA)),
}

/** The list (board 4): filters by state; who, circle, screen, when; "Dla dzieci" only here. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlatformReportsScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val api = LocalAppSession.current.api
    val all by PlatformReportsStore.all.collectAsState()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var kindFilter by rememberSaveable { mutableStateOf(KindFilter.ALL) }
    LaunchedEffect(Unit) { PlatformReportsStore.refresh(api) }
    SettingsLayout(title = "Zgłoszenia", onBack = onBack, help = Help.PLATFORM_REPORTS) {
        // D1 (Kalendarz, board 9) + Michał 03.12: two drop-down lists side by side; other options only after a tap.
        val ofKind = all.orEmpty().filter { it.kind in kindFilter.kinds }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterDropdown(
                "Rodzaj", KindFilter.entries.map { k -> k to "${k.label} (${all.orEmpty().count { it.kind in k.kinds }})" },
                kindFilter, Modifier.weight(1f),
            ) { kindFilter = it }
            FilterDropdown(
                "Stan", Filter.entries.map { f -> f to "${f.label} (${ofKind.count { it.report.status in f.statuses }})" },
                filter, Modifier.weight(1f),
            ) { filter = it }
        }
        val shown = ofKind.filter { it.report.status in filter.statuses }
        if (all != null && shown.isEmpty()) {
            MessageBar(MessageKind.INFO, "Nic tu nie ma")
        } else if (shown.isNotEmpty()) {
            LuxuryCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), spacing = 0.dp) {
                shown.forEachIndexed { i, item ->
                    val meta = listOfNotNull(item.reporterName, item.circle, item.report.screen, day(item.report.createdAt)).joinToString(" · ")
                    ReportRow(item.report.text, meta, dot = false, onClick = { onOpen(item.report.id) }) {
                        if (item.kids) MessageChip(MessageKind.INFO, "Dla dzieci")
                        item.kind?.let { KindPill(it) }
                        item.number?.let { Text(it, fontSize = 12.sp, color = Luxury.GoldText) }
                    }
                }
            }
        }
    }
}

/** Starts of the optional comment for "Odrzuć" (0.7.10); none is needed. */
private val Reasons = listOf(
    "Tak ma działać" to "Tak ma działać: ",
    "Nie da się powtórzyć" to "Nie udało nam się tego powtórzyć. Jeśli zdarzy się znowu, zgłoś to od razu — zrzut bardzo pomoże.",
    "Już naprawione" to "To już działa w nowszej wersji. Zaktualizuj aplikację w ${pl.ambif.ambify.ui.components.HowTo.path("Ustawienia", "Aplikacja")} przyciskiem [[Sprawdź]] i zobacz jeszcze raz.",
    "Pomysł, nie błąd" to "Dzięki za pomysł! Zapisaliśmy go na listę rzeczy do rozważenia.",
)

private sealed interface Sheet {
    data object Fix : Sheet
    data object Reject : Sheet
    data object Join : Sheet
}

/** One report (boards 4 and 7): text, screenshots, the phone's data, and the state change. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlatformReportScreen(reportId: String, onBack: () -> Unit) {
    val api = LocalAppSession.current.api
    val scope = rememberCoroutineScope()
    val all by PlatformReportsStore.all.collectAsState()
    val item = all?.firstOrNull { it.report.id == reportId }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var notice by remember { mutableStateOf<Pair<MessageKind, String>?>(null) }
    var zoom by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (all == null) PlatformReportsStore.refresh(api) }

    /** [done] gets the report as the server answered (B-021: with the number it gave). */
    fun change(update: ReportUpdate, done: (PlatformReport?) -> String) {
        scope.launch {
            try {
                val answer = api.updateReport(reportId, update)
                val fresh = runCatching { kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<PlatformReport>(answer) }.getOrNull()
                PlatformReportsStore.refresh(api)
                sheet = null
                notice = MessageKind.SUCCESS to done(fresh)
            } catch (e: ServerError) {
                notice = MessageKind.ERROR to e.message
            }
        }
    }

    SettingsLayout(title = "Zgłoszenie", onBack = onBack, help = Help.PLATFORM_REPORTS) {
        if (item == null) {
            if (all != null) MessageBar(MessageKind.INFO, "Nie ma tego zgłoszenia")
            return@SettingsLayout
        }
        val report = item.report
        notice?.let { (kind, text) -> MessageBar(kind, text, onClose = { notice = null }) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusChip(report)
            item.number?.let { Text(it, color = Luxury.GoldText, fontWeight = FontWeight.Medium) }
        }
        LuxuryCard(spacing = 10.dp) {
            Text(report.text, fontSize = 15.sp, lineHeight = 21.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                report.shots.forEach { path -> ServerShot(path, Modifier.width(96.dp).height(170.dp).clickable(onClickLabel = "Powiększ") { zoom = path }) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Data("Kto", item.reporterName)
                Data(G.ALL.Nom, item.circle ?: "—")
                Data("Ekran", report.screen ?: "z Ustawień")
                Data("Wersja", "${item.appVersion} (${item.appCode})")
                Data("Telefon", "${item.phone} · Android ${item.android}")
                Data("Wariant", if (item.kids) "dla dzieci" else "zwykła")
                Data("Sieć", item.network ?: "—")
                Data("Kiedy", day(report.createdAt))
            }
            report.explanation?.let { Data("Komentarz", it) }
            report.fixedIn?.let { Data("Naprawa w", it) }
        }
        // D1: the team says what it is; the reporter never chooses.
        LuxurySectionTitle("Rodzaj", modifier = Modifier.padding(start = 4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ReportKind.entries.forEach { k ->
                Chip(k.label, on = item.kind == k) { if (item.kind != k) change(ReportUpdate(kind = k)) { "Rodzaj: ${k.label.lowercase()}." } }
            }
        }
        if (report.status != ReportStatus.FIXED) {
            LuxurySectionTitle("Zmień stan", modifier = Modifier.padding(start = 4.dp))
            // B-021: "Przyjmij do rejestru" is one tap — the server gives the number.
            if (report.status == ReportStatus.SENT || report.status == ReportStatus.TRIAGE) {
                AppButton("Przyjmij do rejestru", ButtonRole.MAIN, Modifier.fillMaxWidth()) {
                    change(ReportUpdate(ReportStatus.ACCEPTED)) { fresh -> fresh?.number?.let { "Przyjęte jako $it." } ?: "Przyjęte do rejestru." }
                }
                // B-021a (0.7.12): the same bug reported again goes under the number it already has.
                if (all.orEmpty().any { it.number != null }) {
                    AppButton("To już jest w rejestrze…", ButtonRole.NORMAL, Modifier.fillMaxWidth()) { sheet = Sheet.Join }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("W naprawie", ButtonRole.NORMAL, Modifier.weight(1f)) { sheet = Sheet.Fix }
                if (report.status != ReportStatus.REJECTED) AppButton("Odrzuć", ButtonRole.NORMAL, Modifier.weight(1f)) { sheet = Sheet.Reject }
            }
        }
    }

    val current = item ?: return
    when (sheet) {
        Sheet.Fix -> FixSheet(current.report.fixedIn, onDismiss = { sheet = null }) { version ->
            change(ReportUpdate(ReportStatus.IN_FIX, fixedIn = version)) { fresh -> if (fresh?.report?.status == ReportStatus.FIXED) "Naprawione w $version — ta wersja już wyszła." else "W naprawie, wersja $version." }
        }
        Sheet.Reject -> RejectSheet(onDismiss = { sheet = null }) { comment ->
            change(ReportUpdate(ReportStatus.REJECTED, explanation = comment)) { if (comment == null) "Odrzucone." else "Odrzucone, komentarz wysłany." }
        }
        Sheet.Join -> JoinSheet(all.orEmpty(), onDismiss = { sheet = null }) { number ->
            change(ReportUpdate(ReportStatus.ACCEPTED, number = number)) { fresh -> "Dołączone do ${fresh?.number ?: number}." }
        }
        null -> Unit
    }
    zoom?.let { path -> ZoomDialog(onClose = { zoom = null }) { ServerShot(path, Modifier.fillMaxSize(), ContentScale.Fit) } }
}

/**
 * "Odrzuć" (0.7.10): the comment is optional. Written, the reporter sees it in "Moje zgłoszenia"; empty, just
 * "Odrzucone". The chips only start a comment.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RejectSheet(onDismiss: () -> Unit, onSend: (String?) -> Unit) {
    var reason by remember { mutableStateOf<Int?>(null) }
    var text by remember { mutableStateOf("") }
    LuxuryPopup(onDismiss = onDismiss) {
        Text("Odrzuć zgłoszenie", fontSize = 20.sp, fontFamily = Luxury.HeadingFont, fontWeight = FontWeight.Medium)
        Text("Zgłaszający zobaczy stan „Odrzucone”. Komentarz jest opcjonalny — jeśli go wpiszesz, też go zobaczy (nie może odpisać).", fontSize = 14.sp, color = Luxury.TextMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Reasons.forEachIndexed { i, (label, start) -> Chip(label, on = i == reason) { reason = i; text = start } }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(ReportRules.MAX_EXPLANATION) },
            label = { Text("Komentarz (opcjonalnie)") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Luxury.GoldBase, unfocusedBorderColor = Luxury.Outline),
        )
        PopupButtons {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton("Odrzuć", ButtonRole.MAIN, Modifier.weight(1f)) {
                    // A chip used as it is goes as it is; a bare start ("Tak ma działać: ") ends with a full stop instead.
                    val comment = text.trim().takeIf { it.isNotEmpty() }?.let { if (it.endsWith(":")) it.dropLast(1) + "." else it }
                    onSend(comment)
                }
            }
        }
    }
}

/**
 * "To już jest w rejestrze…" (B-021a, 0.7.12): the numbers already given, newest first, each with the words of its
 * first report. A tap accepts this report under that number; nothing is typed, so no wrong number can go in.
 */
@Composable
private fun JoinSheet(all: List<PlatformReport>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val numbers = remember(all) {
        all.filter { it.number != null }.groupBy { it.number!! }
            .map { (number, items) -> number to items.minBy { it.report.createdAt }.report.text }
            .sortedByDescending { (number, _) -> number.removePrefix("B-").toIntOrNull() ?: 0 }
    }
    LuxuryPopup(onDismiss = onDismiss) {
        Text("Dołącz do błędu z rejestru", fontSize = 20.sp, fontFamily = Luxury.HeadingFont, fontWeight = FontWeight.Medium)
        Text("Zgłoszenie dostanie ten sam numer. Zgłaszający zobaczy stan „Przyjęte”.", fontSize = 14.sp, color = Luxury.TextMuted)
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
        ) {
            numbers.forEach { (number, text) ->
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                        .clickable(onClickLabel = "Dołącz do $number") { onPick(number) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(number, fontSize = 14.sp, color = Luxury.GoldText, fontWeight = FontWeight.Medium)
                    Text(text.replace('\n', ' '), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
        PopupButtons { AppButton("Anuluj", ButtonRole.NORMAL, Modifier.fillMaxWidth(), onClick = onDismiss) }
    }
}

/**
 * "W naprawie" (B-012): suggests the NEXT version (a released one would turn "Naprawione" at once) and warns under
 * the field when the typed version is already out.
 */
@Composable
private fun FixSheet(current: String?, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val installed = BuildConfig.VERSION_NAME.substringBefore("-")
    val next = remember { installed.split('.').let { p -> (p.dropLast(1) + ((p.last().toIntOrNull() ?: 0) + 1).toString()).joinToString(".") } }
    var value by remember { mutableStateOf(current ?: next) }
    val released = value.isNotBlank() && pl.ambif.ambify.shared.versionAtLeast(installed, value.trim())
    LuxuryPopup(onDismiss = onDismiss) {
        Text("W naprawie", fontSize = 20.sp, fontFamily = Luxury.HeadingFont, fontWeight = FontWeight.Medium)
        OutlinedTextField(
            value = value, onValueChange = { value = it.take(20) }, label = { Text("Wersja z naprawą") }, singleLine = true,
            isError = released,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Luxury.GoldBase, unfocusedBorderColor = Luxury.Outline),
        )
        if (released) pl.ambif.ambify.ui.components.FieldError("Wersja ${value.trim()} już wyszła (ta aplikacja to $installed) — zgłoszenie od razu zmieni się na „Naprawione”.")
        Text("Gdy ta wersja trafi do wszystkich, stan zmieni się sam na „Naprawione”, a zgłaszający zobaczy to w „Co nowego”.", fontSize = 13.sp, color = Luxury.TextMuted, lineHeight = 18.sp)
        PopupButtons {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onDismiss)
                AppButton("Zapisz", ButtonRole.MAIN, Modifier.weight(1f), enabled = value.isNotBlank()) { onSave(value.trim()) }
            }
        }
    }
}

/** BŁĄD / POMYSŁ in the list and the report (board 9 pills). */
@Composable
private fun KindPill(kind: ReportKind) {
    val (bg, fg) = when (kind) {
        ReportKind.BUG -> androidx.compose.ui.graphics.Color(0x1FFF8A80) to androidx.compose.ui.graphics.Color(0xFFFFADA6)
        ReportKind.IDEA -> androidx.compose.ui.graphics.Color(0x26B9A6F2) to androidx.compose.ui.graphics.Color(0xFFC9BAF5)
    }
    Text(
        kind.label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun Data(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, fontSize = 13.sp, color = Luxury.TextMuted, modifier = Modifier.width(86.dp))
        Text(value, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}

/** A filter as a drop-down list: the label above, the chosen option (gold when it is not "Wszystkie") and ▾. */
@Composable
private fun <T> FilterDropdown(label: String, options: List<Pair<T, String>>, chosen: T, modifier: Modifier, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val active = chosen != options.first().first
    val shape = RoundedCornerShape(12.dp)
    Box(modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape)
                .then(if (active) Modifier.background(Luxury.GoldFill) else Modifier.background(Luxury.CardBottom).border(1.dp, Luxury.GoldLink, shape))
                .clickable(role = Role.DropdownList, onClickLabel = "Wybierz: $label") { open = true }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            val color = if (active) Luxury.OnGold else Luxury.Text
            Text(label.uppercase(), fontSize = 11.sp, letterSpacing = 1.sp, color = if (active) Luxury.OnGold else Luxury.GoldText)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(options.first { it.first == chosen }.second, fontSize = 15.sp, color = color, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1)
                Text("▾", fontSize = 16.sp, color = color)
            }
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, text) ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(text, color = if (value == chosen) Luxury.GoldText else Luxury.Text, fontWeight = if (value == chosen) FontWeight.Medium else FontWeight.Normal) },
                    trailingIcon = if (value == chosen) ({ Text("✓", color = Luxury.GoldText) }) else null,
                    onClick = { open = false; onPick(value) },
                )
            }
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier.heightIn(min = 40.dp).clip(shape)
            .then(if (on) Modifier.background(Luxury.GoldFill) else Modifier.border(1.dp, Luxury.GoldLink, shape))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 13.sp, color = if (on) Luxury.OnGold else Luxury.Text, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal) }
}
