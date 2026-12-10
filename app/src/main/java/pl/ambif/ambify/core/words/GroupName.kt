package pl.ambif.ambify.core.words

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import pl.ambif.ambify.shared.GroupWord
import pl.ambif.ambify.shared.GroupWords
import pl.ambif.ambify.shared.Me

/** Every form of one word for a community, for texts: `"Nazwa ${w.gen}"`, `"${w.Nom} usunięty"`. */
abstract class GroupForms {
    abstract val word: GroupWord

    val nom get() = word.nom
    val gen get() = word.gen
    val acc get() = word.acc
    val ins get() = word.ins
    val loc get() = word.loc
    val nomPl get() = word.nomPl
    val genPl get() = word.genPl
    val insPl get() = word.insPl
    val locPl get() = word.locPl

    /** At the start of a sentence or as a title: "Krąg", "Kręgi", "Kręgu". */
    @get:JvmName("getNomCap") val Nom get() = word.nom.cap()
    @get:JvmName("getGenCap") val Gen get() = word.gen.cap()
    @get:JvmName("getAccCap") val Acc get() = word.acc.cap()
    @get:JvmName("getLocCap") val Loc get() = word.loc.cap()
    @get:JvmName("getNomPlCap") val NomPl get() = word.nomPl.cap()

    /** A tile's or section's header (złote WERSALIKI): "KRĘGI", "KRĘGU". */
    val NOM get() = word.nom.uppercase()
    val GEN get() = word.gen.uppercase()
    val NOMPL get() = word.nomPl.uppercase()

    /** The word's gender picks: `G.adj("Twój", "Twoja", "Twoje")`. */
    fun adj(m: String, f: String, n: String) = word.adj(m, f, n)

    private fun String.cap() = replaceFirstChar { it.uppercaseChar() }

    /**
     * For texts that come ready-made with "krąg" in them (labels of [pl.ambif.ambify.shared.Action] from the shared
     * module): each form swapped for mine. "kręgu" after "w"/"tym" is the locative, otherwise the genitive.
     */
    fun swap(text: String): String {
        if (word == GroupWords.KRAG || !text.contains("kręg", ignoreCase = true) && !text.contains("krąg", ignoreCase = true)) return text
        var t = text
        t = t.replace("całego kręgu", "${adj("całego", "całej", "całego")} $gen")
        t = Regex("\\b(w|W) tym kręgu").replace(t) { "${it.groupValues[1]} ${adj("tym", "tej", "tym")} $loc" }
        t = Regex("\\b(w|W|we|o|przy) kręgu").replace(t) { "${it.groupValues[1]} $loc" }
        t = t.replace("kręgu", gen).replace("Kręgu", Gen)
        t = t.replace("kręgiem", ins).replace("kręgami", insPl).replace("kręgach", locPl).replace("kręgów", genPl)
        t = t.replace("Kręgi", NomPl).replace("kręgi", nomPl)
        t = Regex("\\b(przez|na|w|o|Załóż|Zmień|Opuść) krąg").replace(t) { "${it.groupValues[1]} $acc" }
        t = t.replace("Krąg", Nom).replace("krąg", nom)
        return t
    }
}

/** One fixed word: [G.ALL], [G.of]. */
class FixedForms(override val word: GroupWord) : GroupForms()

/**
 * 0.8.2 (B-023, canvas Standardy, boards 13 and 13b): how this person calls the community the screen is about.
 * Each community has its own word (null on the server = "grupa"); [G] is the current community's, or — inside
 * [GroupWordScope] — the one a screen of another community set. Texts about all communities at once use [ALL].
 * A Compose state, so screens follow a change at once. Kept on the phone too: right after the update from 0.8.1
 * (an old copy of the profile) the app keeps saying "krąg" until the server answers.
 */
object G : GroupForms() {
    private var current: GroupWord by mutableStateOf(GroupWords.GRUPA)
    private val scoped = mutableStateListOf<Pair<Any, GroupWord>>()

    override val word: GroupWord get() = scoped.lastOrNull()?.second ?: current

    /** "grupa" — the word for all communities at once, and before the first one (board 13b, screen 8). */
    val ALL = FixedForms(GroupWords.GRUPA)

    /** The forms of a community's word as [pl.ambif.ambify.shared.CommunitySummary.groupWord] gives it. */
    fun of(word: GroupWord?) = FixedForms(word ?: GroupWords.GRUPA)

    private const val PREFS = "group_word"
    private const val KEY = "word"

    /** [signedIn]: a phone signed in before 0.8.2 (no word kept yet) still says "krąg"; a fresh install "grupa". */
    fun init(context: Context, signedIn: Boolean) {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        current = GroupWords.decode(stored) ?: if (signedIn) GroupWords.KRAG else GroupWords.GRUPA
    }

    /** From a profile the server has just sent: the current community's word. */
    fun update(context: Context, me: Me) {
        val next = me.groupWord ?: GroupWords.GRUPA
        if (next != current) current = next
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, GroupWords.encode(next)).apply()
    }

    internal fun enter(token: Any, word: GroupWord) {
        val i = scoped.indexOfFirst { it.first === token }
        if (i < 0) scoped.add(token to word) else if (scoped[i].second != word) scoped[i] = token to word
    }

    internal fun leave(token: Any) {
        scoped.removeAll { it.first === token }
    }
}

/** A screen of one community (maybe not the current one, e.g. opened from Grupy → ⋮): [G] says its word inside. */
@Composable
fun GroupWordScope(word: GroupWord?, content: @Composable () -> Unit) {
    val token = remember { Any() }
    G.enter(token, word ?: GroupWords.GRUPA)
    DisposableEffect(token) { onDispose { G.leave(token) } }
    content()
}
