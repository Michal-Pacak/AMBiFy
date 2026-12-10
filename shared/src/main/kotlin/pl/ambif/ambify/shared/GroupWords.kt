package pl.ambif.ambify.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 0.8.2 (B-023, canvas Standardy, board 13): each person picks how the app calls a community — "Krąg", "Rodzina",
 * "Ekipa", "Grono" or an own word. It belongs to the person (their account), never to the community.
 */
@Serializable
enum class WordGender { M, F, N }

/**
 * One word with every form the app's texts use. [nom] is the base form, lower case as in the middle of a sentence
 * ("Załóż krąg"); a text that starts with it capitalises it itself. A phrase of several words declines its first word.
 */
@Serializable
data class GroupWord(
    val nom: String,
    /** nie ma… (kogo? czego?) */
    val gen: String,
    /** widzę… (kogo? co?) */
    val acc: String,
    /** zarządzam… (kim? czym?) */
    val ins: String,
    /** mówię o… (kim? czym?) */
    val loc: String,
    /** to są… */
    val nomPl: String,
    /** nie ma… (many) */
    val genPl: String,
    /** z… (many) */
    val insPl: String,
    /** w… (many) */
    val locPl: String,
    val gender: WordGender,
    /** A preset's key ([GroupWords.PRESETS]); null for an own word. */
    val key: String? = null,
) {
    /** The adjective or pronoun for this word's gender: `adj("Twój", "Twoja", "Twoje")`. */
    fun adj(m: String, f: String, n: String): String = when (gender) {
        WordGender.M -> m
        WordGender.F -> f
        WordGender.N -> n
    }

    /** Every form, for checks (an own word must give a non-blank form each). */
    val forms: List<String> get() = listOf(nom, gen, acc, ins, loc, nomPl, genPl, insPl, locPl)
}

/** Where the person stands with the question (board 13): screen 1 once, or the 1b dialogue on every start. */
@Serializable
enum class GroupWordAsk {
    /** Only TEST 0.7.186 (screen 1 after signing in); since board 13b the server never sends it. */
    NEW,
    /** An account from before 0.8.2: dialogue 1b on every cold start until set or "Nie pytaj więcej". */
    LEGACY,
}

/**
 * PUT [AccountPaths.GROUP_WORD]: [word] saves it for [communityId] (null = the current community; a null word keeps
 * the one there is); either way dialogue 1b stops when [done].
 */
@Serializable
data class GroupWordChoice(val word: GroupWord? = null, val done: Boolean = true, val communityId: String? = null)

object GroupWords {
    val KRAG = GroupWord("krąg", "kręgu", "krąg", "kręgiem", "kręgu", "kręgi", "kręgów", "kręgami", "kręgach", WordGender.M, "krag")
    val RODZINA = GroupWord("rodzina", "rodziny", "rodzinę", "rodziną", "rodzinie", "rodziny", "rodzin", "rodzinami", "rodzinach", WordGender.F, "rodzina")
    val EKIPA = GroupWord("ekipa", "ekipy", "ekipę", "ekipą", "ekipie", "ekipy", "ekip", "ekipami", "ekipach", WordGender.F, "ekipa")
    val GRONO = GroupWord("grono", "grona", "grono", "gronem", "gronie", "grona", "gron", "gronami", "gronach", WordGender.N, "grono")

    val KLASA = GroupWord("klasa", "klasy", "klasę", "klasą", "klasie", "klasy", "klas", "klasami", "klasach", WordGender.F, "klasa")
    val DRUZYNA = GroupWord("drużyna", "drużyny", "drużynę", "drużyną", "drużynie", "drużyny", "drużyn", "drużynami", "drużynach", WordGender.F, "druzyna")

    /**
     * The word of everyone by default (board 13b, 10.12): before the first community, in a community nobody named,
     * in texts about all communities at once, and in texts from the server (D4).
     */
    val GRUPA = GroupWord("grupa", "grupy", "grupę", "grupą", "grupie", "grupy", "grup", "grupami", "grupach", WordGender.F, "grupa")

    /** Only TEST 0.7.186 used it (the word after [Pomiń]); kept so a stored one still decodes. */
    val SPOLECZNOSC = GroupWord(
        "społeczność", "społeczności", "społeczność", "społecznością", "społeczności",
        "społeczności", "społeczności", "społecznościami", "społecznościach", WordGender.F, "spolecznosc",
    )

    /** The tiles of the choice, in order (D1: Krąg too; D6: Klasa, Drużyna). */
    val CHOICES = listOf(GRUPA, RODZINA, EKIPA, GRONO, KLASA, DRUZYNA, KRAG)
    val PRESETS = (CHOICES + SPOLECZNOSC).associateBy { it.key!! }

    /** The word texts from the server use (D4): pages, e-mails, "Co nowego", answers to reports, server pushes. */
    val SERVER = GRUPA

    const val MAX_LENGTH = 30

    private val json = Json { ignoreUnknownKeys = true }

    /** As kept in the database: a preset's key, or an own word as JSON. */
    fun encode(word: GroupWord): String = word.key?.takeIf { it in PRESETS } ?: json.encodeToString(GroupWord.serializer(), word.copy(key = null))

    fun decode(stored: String?): GroupWord? = when {
        stored.isNullOrBlank() -> null
        stored.startsWith("{") -> runCatching { json.decodeFromString(GroupWord.serializer(), stored) }.getOrNull()
        else -> PRESETS[stored]
    }

    /** A word the server accepts: a preset as it is, or an own word with every form filled and not too long. */
    fun valid(word: GroupWord): Boolean =
        if (word.key != null) word.key in PRESETS && PRESETS[word.key] == word
        else word.forms.all { it.isNotBlank() && it.length <= MAX_LENGTH + 10 } && word.nom.length <= MAX_LENGTH

    /**
     * Guesses the forms of an own word (board 13, screen 2), like list units in 0.7.2: the first word declines by its
     * ending, the rest stays as typed. A typed preset ("Ekipa") gives the preset. The person can fix every form.
     */
    fun guess(typed: String): GroupWord {
        val text = typed.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return GRUPA.copy(key = null)
        val first = text.substringBefore(' ')
        val rest = text.substringAfter(' ', "").let { if (it.isEmpty()) "" else " $it" }
        val head = first.replaceFirstChar { it.lowercaseChar() }
        PRESETS.values.firstOrNull { it.nom == head && rest.isEmpty() }?.let { return it }
        val d = decline(head)
        return GroupWord(
            nom = head + rest, gen = d[0] + rest, acc = d[1] + rest, ins = d[2] + rest, loc = d[3] + rest,
            nomPl = d[4] + rest, genPl = d[5] + rest, insPl = d[6] + rest, locPl = d[7] + rest,
            gender = genderOf(head),
        )
    }

    fun genderOf(word: String): WordGender = when {
        word.endsWith("ość") || word.endsWith("a") -> WordGender.F
        word.endsWith("o") || word.endsWith("e") || word.endsWith("ę") || word.endsWith("um") -> WordGender.N
        else -> WordGender.M
    }

    /** gen, acc, ins, loc, nomPl, genPl, insPl, locPl of one word; an unknown ending keeps the word as it is. */
    private fun decline(w: String): List<String> {
        val vowels = "aąeęioóuy"
        return when {
            w.endsWith("ość") -> {
                val s = w.dropLast(1) + "ci"
                listOf(s, w, s + "ą", s, s, s, s + "ami", s + "ach")
            }
            w.endsWith("ia") -> {
                val s = w.dropLast(1)
                listOf(s + "i", s + "ę", s + "ą", s + "i", s + "e", s + "i", s + "ami", s + "ach")
            }
            w.endsWith("a") && w.length > 1 && w[w.length - 2] !in vowels -> {
                val s = w.dropLast(1)
                val y = if (s.last() in "kgjl") "i" else "y"
                listOf(s + y, s + "ę", s + "ą", softLoc(s, feminine = true), s + y, genPlural(s), s + "ami", s + "ach")
            }
            w.endsWith("o") && w.length > 1 && w[w.length - 2] !in vowels -> {
                val s = w.dropLast(1)
                listOf(s + "a", w, s + "em", softLoc(s, feminine = false), s + "a", genPlural(s), s + "ami", s + "ach")
            }
            w.isNotEmpty() && w.last() !in vowels && w.last().isLetter() -> {
                val s = alternate(w)
                val iem = if (s.last() in "kg") "iem" else "em"
                val pl = when {
                    s.last() in "kg" -> s + "i"
                    s.endsWith("cz") || s.endsWith("sz") || s.endsWith("rz") || s.last() in "żjlc" -> s + "e"
                    else -> s + "y"
                }
                listOf(s + "u", w, s + iem, softLoc(s, feminine = false, masculine = true), pl, s + "ów", s + "ami", s + "ach")
            }
            else -> List(8) { w }
        }
    }

    /** krąg → kręg-, zbiór → zbior-, stół → stoł-: the vowel of the last syllable before the ending changes. */
    private fun alternate(w: String): String {
        if (w.length < 3) return w
        val v = w[w.length - 2]
        return when {
            v == 'ó' && w.last() !in "jl" -> w.dropLast(2) + "o" + w.last()
            v == 'ą' -> w.dropLast(2) + "ę" + w.last()
            else -> w
        }
    }

    /** The locative: rodzina → rodzinie, paczka → paczce, zbiór → zbiorze, gang → gangu. */
    private fun softLoc(s: String, feminine: Boolean, masculine: Boolean = false): String {
        val end2 = s.takeLast(2)
        return when {
            end2 == "ch" -> if (masculine || !feminine) s + "u" else s.dropLast(2) + "sze"
            s.last() == 'k' -> if (feminine) s.dropLast(1) + "ce" else s + "u"
            s.last() == 'g' -> if (feminine) s.dropLast(1) + "dze" else s + "u"
            s.last() == 'h' -> if (feminine) s.dropLast(1) + "sze" else s + "u"
            end2 == "st" -> s.dropLast(2) + "ście"
            s.last() == 'r' && end2 != "rz" -> s + "ze"
            s.last() == 'ł' -> s.dropLast(1) + "le"
            s.last() == 't' -> s.dropLast(1) + "cie"
            s.last() == 'd' -> s + "zie"
            s.last() == 's' && end2 != "sz" -> s.dropLast(1) + "sie"
            s.last() == 'z' && end2 !in setOf("rz", "cz", "sz", "dz") -> s.dropLast(1) + "zie"
            s.last() in "nmbpwf" -> s + "ie"
            else -> if (feminine) s + "y" else s + "u"
        }
    }

    /** rodzin, paczek, ekip: the stem, with "e" between a consonant and a final k (paczk → paczek). */
    private fun genPlural(s: String): String =
        if (s.length >= 2 && s.last() == 'k' && s[s.length - 2] !in "aąeęioóuy") s.dropLast(1) + "ek" else s
}
