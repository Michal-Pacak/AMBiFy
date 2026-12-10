package pl.ambif.ambify.features.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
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
import pl.ambif.ambify.core.words.G
import pl.ambif.ambify.shared.GroupWord
import pl.ambif.ambify.shared.GroupWordChoice
import pl.ambif.ambify.shared.GroupWords
import pl.ambif.ambify.shared.WordGender
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.ButtonRole
import pl.ambif.ambify.ui.components.FieldError
import pl.ambif.ambify.ui.components.RichText
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryAlertDialog
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

/** The own word being typed or fixed (screen 2 and 3 of board 13); [fixed]: forms changed by hand. */
private data class OwnDraft(val typed: String = "", val word: GroupWord? = null, val fixed: Set<Int> = emptySet())

/**
 * Board 13, screens 1–3 (B-023): how I call a community. [first]: right after signing in (screen 1, [Pomiń] =
 * "Społeczność"); otherwise from Ustawienia → Aplikacja or dialogue 1b ([Anuluj]).
 */
@Composable
fun GroupWordScreen(first: Boolean, onDone: (saved: GroupWord?) -> Unit, onCancel: () -> Unit) {
    val session = LocalAppSession.current
    val scope = rememberCoroutineScope()
    val current = G.word
    // Screen 1: nothing picked yet ("Społeczność" is what [Pomiń] gives); otherwise the word I have now.
    var picked by rememberSaveable { mutableStateOf(if (first) null else current.key ?: OWN) }
    var draft by remember { mutableStateOf(if (current.key == null && !first) OwnDraft(current.nom, current) else OwnDraft()) }
    var fixing by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var fieldError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val chosen: GroupWord? = when (picked) {
        null -> null
        OWN -> draft.word
        else -> GroupWords.PRESETS[picked]
    }

    fun send(choice: GroupWordChoice) {
        busy = true
        error = null
        scope.launch {
            try {
                session.setGroupWord(choice)
                onDone(choice.word)
            } catch (e: ServerError) {
                error = e.message
            } catch (e: Exception) {
                error = "Nie udało się zapisać. Sprawdź internet i spróbuj ponownie."
            } finally {
                busy = false
            }
        }
    }

    fun save() {
        if (picked == OWN && draft.typed.isBlank()) {
            fieldError = "Wpisz słowo."
            return
        }
        val word = chosen ?: return
        send(GroupWordChoice(word = word, done = true))
    }

    if (fixing && draft.word != null) {
        FormsEditor(
            draft = draft,
            onCancel = { fixing = false },
            onDone = { fixed -> draft = fixed; fixing = false },
        )
        return
    }

    SettingsLayout(
        title = if (first) "" else "Nazwa grupy",
        onBack = if (first) null else onCancel,
        help = pl.ambif.ambify.ui.help.Help.GROUP_WORD,
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                error?.let { FieldError(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppButton(if (first) "Pomiń" else "Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), enabled = !busy) {
                        if (first) send(GroupWordChoice(word = null, done = true)) else onCancel()
                    }
                    AppButton("Zapisz", ButtonRole.MAIN, Modifier.weight(1f), enabled = picked != null, busy = busy) { save() }
                }
                if (first) Text(
                    "Pominięte = „Społeczność”. Zmienisz w Ustawienia → Aplikacja.",
                    fontSize = 12.sp, color = Luxury.Quiet, modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        },
    ) {
        if (first) {
            Text("Jak nazywacie swoją grupę?", fontSize = 24.sp, fontWeight = FontWeight.Medium, color = Luxury.GoldText)
            Text(
                "Ludzie, z którymi dzielisz listy, plan lekcji i kalendarz. Wybierz słowo, którego używacie — zobaczysz je w całej aplikacji. Tylko u Ciebie: inni wybierają swoje.",
                fontSize = 15.sp, color = Luxury.TextMuted,
            )
        }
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
}

private const val OWN = "own"

@Composable
private fun Tiles(picked: String?, onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupWords.CHOICES.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { word -> Tile(word.nom.replaceFirstChar { it.uppercaseChar() }, picked == word.key, Modifier.weight(1f)) { onPick(word.key!!) } }
            }
        }
        Tile("Własne…", picked == OWN, Modifier.fillMaxWidth()) { onPick(OWN) }
    }
}

@Composable
private fun Tile(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (on) Luxury.GoldButton.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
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
            placeholder = { Text("np. zbiór ciołków", color = Luxury.Quiet) },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Luxury.GoldButton, unfocusedBorderColor = Luxury.GoldLink),
        )
        error?.let { FieldError(it) }
    }
}

/** Sentences of the app with the word in them (board 13: "TAK TO BĘDZIE WYGLĄDAĆ"). */
@Composable
private fun Preview(word: GroupWord, card: Boolean) {
    val lines = if (card) listOf(
        listOf("Załóż " to word.acc),
        listOf("Nazwa " to word.gen),
        listOf("Zarządzaj " to word.ins),
        listOf("Osoby w " to word.loc),
        listOf("${word.adj("Twoje", "Twoje", "Twoje")} " to word.nomPl, " · w innych " to word.locPl),
    ) else listOf(
        listOf("Załóż " to word.acc, " · Dołącz do " to word.gen),
        listOf("Osoby w " to word.loc, " · Twoje " to word.nomPl),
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
    if (card) LuxuryCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) { content() }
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

/** Board 13, screen 3: every form with a helping question; a changed one has a gold frame. */
@Composable
private fun FormsEditor(draft: OwnDraft, onCancel: () -> Unit, onDone: (OwnDraft) -> Unit) {
    val start = draft.word!!
    val guessed = remember(draft.typed) { GroupWords.guess(draft.typed).copy(gender = start.gender) }
    var forms by remember { mutableStateOf(listOf(start.gen, start.acc, start.ins, start.loc, start.nomPl, start.genPl, start.insPl, start.locPl)) }
    var missing by remember { mutableStateOf<Int?>(null) }
    val guessedForms = listOf(guessed.gen, guessed.acc, guessed.ins, guessed.loc, guessed.nomPl, guessed.genPl, guessed.insPl, guessed.locPl)
    val questions = listOf(
        "nie ma…" to "kogo? czego?", "widzę…" to "kogo? co?", "zarządzam…" to "kim? czym?", "mówię o…" to "kim? czym?",
        "to są…" to "kto? co?", "nie ma…" to "kogo? czego?", "z…" to "kim? czym?", "w…" to "kim? czym?",
    )
    SettingsLayout(
        title = "Odmiana: ${start.nom}",
        onBack = onCancel,
        help = pl.ambif.ambify.ui.help.Help.GROUP_WORD,
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onCancel)
                AppButton("Gotowe", ButtonRole.MAIN, Modifier.weight(1f)) {
                    val empty = forms.indexOfFirst { it.isBlank() }
                    if (empty >= 0) {
                        missing = empty
                        return@AppButton
                    }
                    val f = forms.map { it.trim() }
                    onDone(draft.copy(word = start.copy(gen = f[0], acc = f[1], ins = f[2], loc = f[3], nomPl = f[4], genPl = f[5], insPl = f[6], locPl = f[7])))
                }
            }
        },
    ) {
        forms.forEachIndexed { i, form ->
            if (i == 0) LuxurySectionTitle("Jedna")
            if (i == 4) LuxurySectionTitle("Kilka")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.width(110.dp)) {
                    Text(questions[i].first, fontSize = 14.sp, color = Luxury.TextMuted)
                    Text(questions[i].second, fontSize = 11.sp, color = Luxury.Quiet)
                }
                Column(Modifier.weight(1f)) {
                    val changed = form != guessedForms[i]
                    OutlinedTextField(
                        value = form,
                        onValueChange = { v -> forms = forms.toMutableList().also { it[i] = v.take(GroupWords.MAX_LENGTH + 10) }; missing = null },
                        singleLine = true,
                        isError = missing == i,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Luxury.GoldButton,
                            unfocusedBorderColor = if (changed) Luxury.GoldButton else Luxury.Outline,
                        ),
                    )
                    if (missing == i) FieldError("Wpisz tę formę.")
                }
            }
        }
        Text(
            "Przywróć zgadniętą odmianę",
            color = Luxury.GoldText, fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { forms = guessedForms; missing = null }.heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 12.dp),
        )
    }
}

/**
 * Board 13, dialogue 1b (D2): for accounts from before 0.8.2, on every cold start until a word is set or
 * „Nie pytaj więcej” is ticked. [onChange]: open the choice ([Tak, zmień]).
 */
@Composable
fun GroupWordLegacyDialog(onClose: () -> Unit, onChange: () -> Unit) {
    val session = LocalAppSession.current
    val scope = rememberCoroutineScope()
    var quiet by remember { mutableStateOf(false) }
    LuxuryAlertDialog(
        onDismissRequest = onClose,
        title = { Text("Nowość: własna nazwa grupy") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Od dzisiaj możesz sam ustalić, jak nazywa się zbiór ludzi, z którymi dzielisz aplikację.")
                RichText("Czy chcesz zamienić obecny **${G.Nom}** na coś innego?")
                RichText("W każdej chwili możesz to zmienić w **Ustawienia → Aplikacja**, „Nazwa grupy”.", fontSize = 13.sp, color = Luxury.TextMuted)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { quiet = !quiet },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Checkbox(checked = quiet, onCheckedChange = { quiet = it }, colors = CheckboxDefaults.colors(checkedColor = Luxury.GoldButton, checkmarkColor = Luxury.OnGold))
                    Text("Nie pytaj więcej", fontSize = 14.sp)
                }
            }
        },
        dismissButton = {
            AppButton("Nie, zostaw", ButtonRole.NORMAL) {
                if (quiet) scope.launch { runCatching { session.setGroupWord(GroupWordChoice(word = null, done = true)) } }
                onClose()
            }
        },
        confirmButton = {
            AppButton("Tak, zmień", ButtonRole.MAIN) {
                if (quiet) scope.launch { runCatching { session.setGroupWord(GroupWordChoice(word = null, done = true)) } }
                onChange()
            }
        },
    )
}

/** Shown once per run of the app: dialogue 1b comes back on the next cold start, not on every return from the background. */
object GroupWordAskedThisRun {
    var value by mutableStateOf(false)
}

