package pl.ambif.ambify.features.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pl.ambif.ambify.core.network.ServerError
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.core.session.SessionState
import pl.ambif.ambify.core.words.G
import pl.ambif.ambify.shared.CommunitySummary
import pl.ambif.ambify.shared.GroupWord
import pl.ambif.ambify.shared.GroupWordChoice
import pl.ambif.ambify.shared.GroupWords
import pl.ambif.ambify.shared.WordGender
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.ButtonRole
import pl.ambif.ambify.ui.components.FieldError
import pl.ambif.ambify.ui.components.HowTo
import pl.ambif.ambify.ui.components.HowToSteps
import pl.ambif.ambify.ui.components.HowToToggle
import pl.ambif.ambify.ui.components.RichText
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryAlertDialog
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

/** The own word being typed or fixed (board 13, screens 2 and 3). */
private data class OwnDraft(val typed: String = "", val word: GroupWord? = null)

private const val OWN = "own"

/**
 * Board 13b, screen 3 (B-023): how I call one community — a panel from the bottom with the tiles of board 13,
 * "Własne…" and "Popraw odmianę". [communityName]: null while founding one (no name yet). [onSave] does the saving
 * (to the server, or into the founding form); a [ServerError] stays in the panel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupWordSheet(communityName: String?, initial: GroupWord, onDismiss: () -> Unit, onSave: suspend (GroupWord) -> Unit) {
    val scope = rememberCoroutineScope()
    var picked by rememberSaveable { mutableStateOf(initial.key ?: OWN) }
    var draft by remember { mutableStateOf(if (initial.key == null) OwnDraft(initial.nom, initial) else OwnDraft()) }
    var fixing by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var fieldError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val chosen: GroupWord? = if (picked == OWN) draft.word else GroupWords.PRESETS[picked]

    fun save() {
        if (picked == OWN && draft.typed.isBlank()) {
            fieldError = "Wpisz słowo."
            return
        }
        val word = chosen ?: return
        busy = true
        error = null
        scope.launch {
            try {
                onSave(word)
                onDismiss()
            } catch (e: ServerError) {
                error = e.message
            } catch (e: Exception) {
                error = "Nie udało się zapisać. Sprawdź internet i spróbuj ponownie."
            } finally {
                busy = false
            }
        }
    }

    // B-015 (board 8 of Standardy): the buttons stay pinned right above the keyboard, the rest scrolls above them —
    // also in "Popraw odmianę" (Michał 12.12: the keyboard covered the buttons and the forms).
    val forms = remember(fixing, draft.typed) { draft.word?.let { FormsState(draft.typed, it) } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Luxury.Surface,
        contentColor = Luxury.Text,
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (fixing && forms != null) {
                    FormsEditor(forms)
                    return@Column
                }
                RichText(
                    if (communityName == null) "Typ nowej grupy" else "Typ grupy **$communityName**",
                    fontSize = 19.sp, color = Luxury.Text,
                )
                Text("Kafelki to podpowiedzi — możesz wpisać cokolwiek („Własne…”). Typ widzisz tylko Ty i tylko w tej grupie.", fontSize = 13.sp, lineHeight = 18.sp, color = Luxury.TextMuted)
                Tiles(picked) { key ->
                    picked = key
                    fieldError = null
                }
                if (picked == OWN) {
                    OwnField(draft.typed, fieldError) { typed ->
                        val clean = typed.take(GroupWords.MAX_LENGTH)
                        draft = OwnDraft(clean, clean.takeIf { it.isNotBlank() }?.let(GroupWords::guess))
                        fieldError = null
                    }
                }
                chosen?.let { word ->
                    Preview(word, card = picked == OWN)
                    if (picked == OWN) {
                        LuxurySectionTitle("Rodzaj")
                        GenderChips(word.gender) { gender -> draft = draft.copy(word = word.copy(gender = gender)) }
                        Text(
                            "Popraw odmianę  ›",
                            color = Luxury.GoldText, fontSize = 15.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { fixing = true }.heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 12.dp),
                        )
                    }
                }
            }
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!fixing) error?.let { FieldError(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (fixing && forms != null) {
                        AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f)) { fixing = false }
                        AppButton("Gotowe", ButtonRole.MAIN, Modifier.weight(1f)) {
                            forms.done()?.let { fixed -> draft = draft.copy(word = fixed); fixing = false }
                        }
                    } else {
                        AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), enabled = !busy, onClick = onDismiss)
                        AppButton("Zapisz", ButtonRole.MAIN, Modifier.weight(1f), busy = busy) { save() }
                    }
                }
            }
        }
    }
}

/** Board 13b, screens 2 and 4: "Typ grupy: *grupa* [✎ Zmień]". */
@Composable
fun GroupWordRow(word: GroupWord, onChange: () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Typ grupy:", fontSize = 15.sp, color = Luxury.Text)
        RichText("**${word.nom}**", fontSize = 15.sp)
        ChangeChip(onChange)
    }
}

/** [✎ Zmień] next to the type (board 13b, screens 2, 4 and 7). */
@Composable
private fun ChangeChip(onChange: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).clickable(onClickLabel = "Zmień typ grupy", onClick = onChange),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "✎ Zmień",
            fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Luxury.GoldText,
            modifier = Modifier.border(1.5.dp, Luxury.GoldButton, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun Tiles(picked: String?, onPick: (String) -> Unit) {
    val all = GroupWords.CHOICES.map { it.key!! to it.nom.replaceFirstChar { c -> c.uppercaseChar() } } + (OWN to "Własne…")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        all.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (key, label) -> Tile(label, picked == key, Modifier.weight(1f)) { onPick(key) } }
            }
        }
    }
}

@Composable
private fun Tile(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (on) Luxury.GoldButton.copy(alpha = 0.16f) else Color.Transparent)
            .border(BorderStroke(1.dp, if (on) Luxury.GoldButton else Luxury.Outline), shape)
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 16.sp, color = if (on) Luxury.GoldText else Luxury.Text, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun OwnField(value: String, error: String?, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Własne słowo", color = Luxury.GoldText, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            isError = error != null,
            placeholder = { Text("np. paczka znajomych", color = Luxury.Quiet) },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Luxury.GoldButton, unfocusedBorderColor = if (error != null) Luxury.Error else Luxury.GoldLink),
        )
        error?.let { FieldError(it) }
    }
}

/** Sentences of the app with the word in them ("TAK TO BĘDZIE WYGLĄDAĆ"). */
@Composable
private fun Preview(word: GroupWord, card: Boolean) {
    val lines = if (card) listOf(
        listOf("Osoby w " to word.loc),
        listOf("Kalendarz " to word.gen),
        listOf("Zarządzaj " to word.ins),
        listOf("Opuść " to word.acc),
        listOf("${word.adj("Twoje", "Twoje", "Twoje")} " to word.nomPl, " · w innych " to word.locPl),
    ) else listOf(
        listOf("Osoby w " to word.loc, " · Kalendarz " to word.gen),
    )
    val content: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("TAK TO BĘDZIE WYGLĄDAĆ", fontSize = 11.sp, letterSpacing = 1.4.sp, color = if (card) Luxury.GoldText else Luxury.Quiet, fontWeight = FontWeight.Bold)
            lines.forEach { parts ->
                Text(buildAnnotatedString {
                    parts.forEach { (plain, form) ->
                        append(plain)
                        withStyle(SpanStyle(color = Luxury.GoldText, fontWeight = FontWeight.Medium)) { append(form) }
                    }
                }, fontSize = 14.sp, color = Luxury.TextMuted)
            }
        }
    }
    if (card) LuxuryCard(contentPadding = PaddingValues(14.dp)) { content() }
    else Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Luxury.Outline, RoundedCornerShape(10.dp)).padding(12.dp),
    ) { content() }
}

@Composable
private fun GenderChips(gender: WordGender, onPick: (WordGender) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(WordGender.M to "Twój", WordGender.F to "Twoja", WordGender.N to "Twoje").forEach { (g, label) ->
            Tile(label, g == gender, Modifier.weight(1f)) { onPick(g) }
        }
    }
}

/** The forms being fixed (board 13, screen 3); [done] gives the word, or marks the first empty form. */
private class FormsState(typed: String, val start: GroupWord) {
    val guessed: List<String> = GroupWords.guess(typed).copy(gender = start.gender).let { g ->
        listOf(g.gen, g.acc, g.ins, g.loc, g.nomPl, g.genPl, g.insPl, g.locPl)
    }
    var forms by mutableStateOf(listOf(start.gen, start.acc, start.ins, start.loc, start.nomPl, start.genPl, start.insPl, start.locPl))
    var missing by mutableStateOf<Int?>(null)

    fun done(): GroupWord? {
        val empty = forms.indexOfFirst { it.isBlank() }
        if (empty >= 0) {
            missing = empty
            return null
        }
        val f = forms.map { it.trim() }
        return start.copy(gen = f[0], acc = f[1], ins = f[2], loc = f[3], nomPl = f[4], genPl = f[5], insPl = f[6], locPl = f[7])
    }
}

/** Board 13, screen 3: every form with a helping question; a changed one has a gold frame. The buttons are the panel's. */
@Composable
private fun FormsEditor(state: FormsState) {
    val questions = listOf(
        "nie ma…" to "kogo? czego?", "widzę…" to "kogo? co?", "zarządzam…" to "kim? czym?", "mówię o…" to "kim? czym?",
        "to są…" to "kto? co?", "nie ma…" to "kogo? czego?", "z…" to "kim? czym?", "w…" to "kim? czym?",
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Odmiana: ${state.start.nom}", fontSize = 19.sp, color = Luxury.Text)
        state.forms.forEachIndexed { i, form ->
            if (i == 0) LuxurySectionTitle("Jedna")
            if (i == 4) LuxurySectionTitle("Kilka")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.width(110.dp)) {
                    Text(questions[i].first, fontSize = 14.sp, color = Luxury.TextMuted)
                    Text(questions[i].second, fontSize = 11.sp, color = Luxury.Quiet)
                }
                Column(Modifier.weight(1f)) {
                    val changed = form != state.guessed[i]
                    OutlinedTextField(
                        value = form,
                        onValueChange = { v -> state.forms = state.forms.toMutableList().also { it[i] = v.take(GroupWords.MAX_LENGTH + 10) }; state.missing = null },
                        singleLine = true,
                        isError = state.missing == i,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Luxury.GoldButton,
                            unfocusedBorderColor = if (changed) Luxury.GoldButton else Luxury.Outline,
                        ),
                    )
                    if (state.missing == i) FieldError("Wpisz tę formę.")
                }
            }
        }
        Text(
            "Przywróć zgadniętą odmianę",
            color = Luxury.GoldText, fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { state.forms = state.guessed; state.missing = null }.heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 12.dp),
        )
    }
}

/**
 * Board 13b, screen 7 (dialogue 1b, changed 12.12): for accounts from before 0.8.2 — information, not a question, shown
 * once: the current community's type with [✎ Zmień] beside it, and where to change it later. Any close ([Rozumiem],
 * a tap outside, a saved type) ends it for good; [✎ Zmień] → the panel, [Anuluj] there comes back here.
 */
@Composable
fun GroupWordLegacyHost(community: CommunitySummary, onClose: () -> Unit) {
    val session = LocalAppSession.current
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    fun done() {
        scope.launch { runCatching { session.setGroupWord(GroupWordChoice(word = null, done = true, communityId = community.id)) } }
        onClose()
    }
    if (choosing) {
        GroupWordSheet(community.name, community.groupWord ?: GroupWords.GRUPA, onDismiss = { choosing = false }) { word ->
            // A saved type ends the information too (the server stops it).
            session.setGroupWord(GroupWordChoice(word = word, done = true, communityId = community.id))
            onClose()
        }
        return
    }
    val w = G.of(community.groupWord)
    LuxuryAlertDialog(
        onDismissRequest = ::done,
        title = { Text("Nowość: typ grupy") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Od dzisiaj sam decydujesz, jak nazywasz ludzi, z którymi dzielisz aplikację.")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("W „${community.name}” typ grupy to dziś")
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        RichText("**${w.Nom}**")
                        ChangeChip { choosing = true }
                    }
                }
                GroupTypeHowTo(community.name, tail = "Każda grupa może mieć u Ciebie inny typ.")
            }
        },
        confirmButton = { AppButton("Rozumiem", ButtonRole.MAIN, Modifier.fillMaxWidth(), onClick = ::done) },
    )
}

/**
 * Board 14 (B → C): where to change the type later — the whole path in a sentence, from the module bar to the
 * option, and „Pokaż krok po kroku ›” that unfolds the same way as numbered steps in place of the sentence.
 */
@Composable
private fun GroupTypeHowTo(communityName: String, tail: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!open) RichText(
            "Zmienisz go później w ${HowTo.path("Ustawienia", G.ALL.NomPl, communityName, "Typ grupy")}. $tail",
            fontSize = 13.5.sp, lineHeight = 19.sp, color = Luxury.TextMuted,
        )
        HowToToggle(open) { open = !open }
        if (open) HowToSteps(
            listOf(
                "Otwórz **Ustawienia** na pasku modułów.",
                "Stuknij ${HowTo.OPEN} przy ##${G.ALL.NomPl}##.",
                "Przy **$communityName** stuknij ${HowTo.OPEN}.",
                "W części ##Tylko u mnie## wybierz „Typ grupy”.",
                "Wybierz kafelek albo wpisz własny typ i stuknij [[Zapisz]].",
            ),
        )
    }
}

/** Shown once per run of the app: dialogue 1b comes back on the next cold start, not on every return from the background. */
object GroupWordAskedThisRun {
    var value by mutableStateOf(false)
}

/** D7 (10.12): the community someone has just joined with a code — the welcome comes once, on the Dashboard. */
object GroupWelcome {
    var communityId by mutableStateOf<String?>(null)
}

/**
 * Board 13b, screen 4: after every joining with a code (at sign-up too). Who is there, and how I call it here;
 * [Zaczynamy] keeps "grupa".
 */
@Composable
fun GroupWelcomeDialog(community: CommunitySummary, onClose: () -> Unit) {
    val session = LocalAppSession.current
    var people by remember { mutableStateOf<List<String>?>(null) }
    var choosing by remember { mutableStateOf(false) }
    LaunchedEffect(community.id) {
        val myId = (session.state.value as? SessionState.SignedIn)?.me?.id
        people = runCatching { session.api.forCommunity(community.id).family().members }.getOrNull()
            ?.filter { it.id != myId }
            ?.map { it.name.substringBefore(' ') }
    }
    val word = community.groupWord ?: GroupWords.GRUPA
    if (choosing) {
        GroupWordSheet(community.name, word, onDismiss = { choosing = false }) { picked ->
            session.setGroupWord(GroupWordChoice(word = picked, done = false, communityId = community.id))
        }
    }
    LuxuryAlertDialog(
        onDismissRequest = onClose,
        title = { RichText("Witaj w grupie **${community.name}**!") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                people?.takeIf { it.isNotEmpty() }?.let { names ->
                    val shown = names.take(3)
                    val more = names.size - shown.size
                    Text("Jesteście tu: " + (shown + listOfNotNull(if (more > 0) "$more ${others(more)}" else null)).joinToString(", ") + " i Ty.")
                }
                Text("Wspólny kalendarz, listy i plan dnia — każdy widzi to samo.")
                GroupWordRow(word) { choosing = true }
                GroupTypeHowTo(community.name, tail = "Widzisz go tylko Ty.")
            }
        },
        confirmButton = { AppButton("Zaczynamy", ButtonRole.MAIN, Modifier.fillMaxWidth(), onClick = onClose) },
    )
}

private fun others(n: Int) = when {
    n == 1 -> "inna osoba"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "inne osoby"
    else -> "innych osób"
}
