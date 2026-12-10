package pl.ambif.ambify.core.words

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import pl.ambif.ambify.shared.GroupWord
import pl.ambif.ambify.shared.GroupWords
import pl.ambif.ambify.shared.Me

/**
 * 0.8.2 (B-023, canvas Standardy, board 13): the word this person uses for a community, in every form.
 * Every text that used to say "krąg" asks here: `"Nazwa ${G.gen}"`, `"${G.Nom} usunięty"`. A Compose state, so screens
 * follow a change at once. Kept on the phone too: right after the update from 0.8.1 (an old copy of the profile,
 * no word in it yet) the app keeps saying "krąg" until the server answers — never "społeczność" for a moment.
 */
object G {
    var word: GroupWord by mutableStateOf(GroupWords.KRAG)
        private set

    private const val PREFS = "group_word"
    private const val KEY = "word"

    /** [signedIn]: a phone signed in before 0.8.2 (no word kept yet) still says "krąg"; a fresh install "społeczność". */
    fun init(context: Context, signedIn: Boolean) {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        word = GroupWords.decode(stored) ?: if (signedIn) GroupWords.KRAG else GroupWords.SPOLECZNOSC
    }

    /** From a profile the server has just sent (it always carries the word since 0.8.2). */
    fun update(context: Context, me: Me) {
        val next = me.groupWord ?: GroupWords.SPOLECZNOSC
        if (next != word) word = next
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, GroupWords.encode(next)).apply()
    }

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
