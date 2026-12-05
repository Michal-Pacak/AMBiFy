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
}

@Serializable
enum class AttentionKind {
    /** Done "po zatwierdzeniu": "Odrzuć" / "Zatwierdź". */
    REQUEST,
    /** Two people changed the same thing on a list (Listy): settled on the list, "Pokaż ›" only. */
    CONFLICT,
}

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
)

@Serializable
data class Attention(val items: List<AttentionItem> = emptyList())

/** [ids]: requests (kind REQUEST) to approve ([approve]) or reject, all at once. */
@Serializable
data class AttentionDecision(val ids: List<String>, val approve: Boolean)

/** How it went: [done] decided; [failed] the ones not done, with why (e.g. someone decided first). */
@Serializable
data class AttentionResult(val done: Int, val failed: List<String> = emptyList())
