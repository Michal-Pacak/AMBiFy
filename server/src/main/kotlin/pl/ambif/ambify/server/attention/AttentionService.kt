package pl.ambif.ambify.server.attention

import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import pl.ambif.ambify.server.accounts.AccountService
import pl.ambif.ambify.server.accounts.ApiException
import pl.ambif.ambify.server.accounts.PermissionRequests
import pl.ambif.ambify.server.accounts.UserSession
import pl.ambif.ambify.server.accounts.Users
import pl.ambif.ambify.server.lists.ListConflicts
import pl.ambif.ambify.server.lists.ListItems
import pl.ambif.ambify.server.lists.ListsTable
import pl.ambif.ambify.shared.Action
import pl.ambif.ambify.shared.Attention
import pl.ambif.ambify.shared.AttentionDecision
import pl.ambif.ambify.shared.AttentionItem
import pl.ambif.ambify.shared.AttentionKind
import pl.ambif.ambify.shared.AttentionLink
import pl.ambif.ambify.shared.AttentionResult
import pl.ambif.ambify.shared.ItemField
import pl.ambif.ambify.shared.Mode
import pl.ambif.ambify.shared.ModuleId

/**
 * "Czeka na Ciebie" (plansza 16): what in the current circle waits for the person, from every module. Requests they
 * may decide (any module that queues them) and unresolved conflicts on lists they created. Nothing is hidden or
 * skipped here: a thing leaves when someone decides it.
 */
class AttentionService(private val database: Database, private val accounts: AccountService) {
    private val json = Json { ignoreUnknownKeys = true }

    fun attention(session: UserSession, knows: (Action) -> Boolean = { true }): Attention = transaction(database) {
        val membership = accounts.membership(session)
        val organizationId = membership.organizationId
        val me = membership.user[Users.id]
        val requests = PermissionRequests.join(Users, JoinType.INNER, PermissionRequests.requesterId, Users.id).selectAll()
            .where { (PermissionRequests.organizationId eq organizationId) and (PermissionRequests.status eq PENDING) }
            .orderBy(PermissionRequests.createdAt)
            .mapNotNull { row ->
                val action = Action.entries.firstOrNull { it.name == row[PermissionRequests.action] } ?: return@mapNotNull null
                if (!knows(action) || accounts.can(membership, action) != Mode.ALLOWED) return@mapNotNull null
                val module = action.module ?: return@mapNotNull null
                val described = runCatching { accounts.requestDescribers[action]?.invoke(organizationId, row[PermissionRequests.payload]) }.getOrNull()
                AttentionItem(
                    id = row[PermissionRequests.id],
                    kind = AttentionKind.REQUEST,
                    module = module,
                    personId = row[PermissionRequests.requesterId],
                    personName = row[Users.name],
                    title = described?.title ?: row[PermissionRequests.summary],
                    detail = described?.detail.orEmpty(),
                    createdAt = row[PermissionRequests.createdAt],
                    link = described?.link ?: AttentionLink(module),
                    change = described?.change,
                    fields = described?.fields.orEmpty(),
                )
            }
        // Plansza 16b, 4b: notes about my requests approved only in part.
        val notes = accounts.notesFor(organizationId, me).mapNotNull { row ->
            val action = Action.entries.firstOrNull { it.name == row[PermissionRequests.action] } ?: return@mapNotNull null
            val module = action.module ?: return@mapNotNull null
            AttentionItem(
                id = row[PermissionRequests.id],
                kind = AttentionKind.INFO,
                module = module,
                personId = row[PermissionRequests.decidedBy],
                personName = row[PermissionRequests.decidedBy]?.let { id -> Users.selectAll().where { Users.id eq id }.singleOrNull()?.get(Users.name) }.orEmpty(),
                title = row[PermissionRequests.decisionNote].orEmpty(),
                createdAt = row[PermissionRequests.decidedAt] ?: row[PermissionRequests.createdAt],
            )
        }
        val names = accounts.membersOf(organizationId).associate { it[Users.id] to it[Users.name] }
        val conflicts = ListConflicts.join(ListsTable, JoinType.INNER, ListConflicts.listId, ListsTable.id).selectAll()
            .where { (ListConflicts.organizationId eq organizationId) and (ListConflicts.resolved eq false) and (ListsTable.createdBy eq me) and (ListsTable.deleted eq false) }
            .orderBy(ListConflicts.createdAt)
            .map { row ->
                val versions = runCatching { json.parseToJsonElement(row[ListConflicts.versions]).jsonArray }.getOrNull()
                val last = versions?.lastOrNull()?.jsonObject
                val who = last?.get("userId")?.jsonPrimitive?.contentOrNull
                val item = ListItems.selectAll().where { ListItems.id eq row[ListConflicts.itemId] }.singleOrNull()
                val itemName = item?.let { runCatching { json.parseToJsonElement(it[ListItems.values]).jsonObject["name"]?.jsonPrimitive?.contentOrNull }.getOrNull() }
                val field = ItemField.entries.firstOrNull { it.name == row[ListConflicts.field] }
                AttentionItem(
                    id = row[ListConflicts.id],
                    kind = AttentionKind.CONFLICT,
                    module = ModuleId.LISTS,
                    personId = who,
                    personName = who?.let { names[it] } ?: last?.get("userName")?.jsonPrimitive?.contentOrNull.orEmpty(),
                    title = "Konflikt: ${itemName ?: "pozycja"}",
                    detail = listOfNotNull(field?.label?.let { "zmienione naraz: ${it.lowercase()}" }, "lista ${row[ListsTable.name]}").joinToString(" · "),
                    createdAt = row[ListConflicts.createdAt],
                    link = AttentionLink(ModuleId.LISTS, listId = row[ListConflicts.listId]),
                )
            }
        Attention(requests + conflicts + notes)
    }

    /** Many requests at once ("Zatwierdź wszystkie", "Odrzuć zaznaczone"): each on its own, the rest goes on. */
    fun decide(session: UserSession, decision: AttentionDecision): AttentionResult {
        if (decision.ids.size > MAX_AT_ONCE) throw ApiException(HttpStatusCode.BadRequest, "too_many", "Za dużo naraz.")
        val failed = mutableListOf<String>()
        var done = 0
        decision.ids.distinct().forEach { id ->
            try {
                // Fields (plansza 16b, 4b) only for a single request.
                accounts.decide(session, id, decision.approve, decision.fields?.takeIf { decision.ids.size == 1 }?.toSet())
                done++
            } catch (e: ApiException) {
                failed += e.message
            }
        }
        return AttentionResult(done, failed)
    }

    /** "OK" on notes ([AttentionKind.INFO]) — only the requester's own. */
    fun dismiss(session: UserSession, dismiss: pl.ambif.ambify.shared.AttentionDismiss) {
        if (dismiss.ids.size > MAX_AT_ONCE) throw ApiException(HttpStatusCode.BadRequest, "too_many", "Za dużo naraz.")
        accounts.dismissNotes(session, dismiss.ids)
    }

    companion object {
        const val PENDING = "PENDING"
        const val MAX_AT_ONCE = 500
    }
}
