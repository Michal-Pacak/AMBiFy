package pl.ambif.ambify.shared

import kotlinx.serialization.Serializable

/**
 * "Czeka na Ciebie" (0.8.0, kanwa Kalendarz, plansza 16): everything in the current circle that waits for the
 * person — requests they may decide, conflicts on their lists. A thing leaves only when someone decides it.
 */
object AttentionPaths {
    /** GET [Attention]. */
    const val ATTENTION = "/attention"
    /** POST [AttentionDecision]: approve or reject many requests at once. */
    const val DECIDE = "/attention/decide"
    /** POST [AttentionDismiss]: "OK" on an [AttentionKind.INFO]. */
    const val DISMISS = "/attention/dismiss"
}

@Serializable
enum class AttentionKind {
    /** Done "po zatwierdzeniu": "Odrzuć" / "Zatwierdź". */
    REQUEST,
    /** Two people changed the same thing on a list (Listy): settled on the list, "Pokaż ›" only. */
    CONFLICT,
    /** For the requester: what was done with their request when only part was approved (plansza 16b, 4b). "OK" hides it. */
    INFO,
}

/** Plansza 16b: what a request does — the badge NOWE / ZMIANA / USUNIĘCIE. */
@Serializable
enum class AttentionChange { NEW, EDIT, DELETE }

/** One changed field of an EDIT: [key] for a partial approval, [label] "Termin", [before] → [after] in words. */
@Serializable
data class AttentionField(val key: String, val label: String, val before: String, val after: String)

/** Where "Pokaż ›" leads: the module, and in it the event (on its day), the list or the item. */
@Serializable
data class AttentionLink(
    val module: ModuleId,
    val eventId: String? = null,
    val date: String? = null,
    val listId: String? = null,
)

/**
 * One thing. [personId]/[personName]: who it comes from (the requester; for a conflict the one who changed it last),
 * the groups are module → person. [title]: what ("Urodziny Janka"); [detail]: when and for whom.
 */
@Serializable
data class AttentionItem(
    val id: String,
    val kind: AttentionKind,
    val module: ModuleId,
    val personId: String? = null,
    val personName: String = "",
    val title: String,
    val detail: String = "",
    val createdAt: Long,
    val link: AttentionLink? = null,
    val change: AttentionChange? = null,
    /** EDIT: only the fields that change (plansza 16b, 3 and 4). */
    val fields: List<AttentionField> = emptyList(),
)

@Serializable
data class Attention(val items: List<AttentionItem> = emptyList())

/**
 * [ids]: requests (kind REQUEST) to approve ([approve]) or reject, all at once. [fields]: for ONE request only, the
 * keys of the [AttentionItem.fields] approved (plansza 16b, 4b); the rest stays as it was. Null = everything.
 */
@Serializable
data class AttentionDecision(val ids: List<String>, val approve: Boolean, val fields: List<String>? = null)

@Serializable
data class AttentionDismiss(val ids: List<String>)

/** How it went: [done] decided; [failed] the ones not done, with why (e.g. someone decided first). */
@Serializable
data class AttentionResult(val done: Int, val failed: List<String> = emptyList())
