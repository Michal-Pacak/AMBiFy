package pl.ambif.ambify.server

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import pl.ambif.ambify.server.accounts.AccessTokens
import pl.ambif.ambify.server.accounts.AccountService
import pl.ambif.ambify.server.accounts.UserSession
import pl.ambif.ambify.server.attention.AttentionService
import pl.ambif.ambify.server.calendar.CalendarService
import pl.ambif.ambify.shared.AttentionDecision
import pl.ambif.ambify.shared.AttentionKind
import pl.ambif.ambify.shared.CalendarChange
import pl.ambif.ambify.shared.CalendarChangeKind
import pl.ambif.ambify.shared.CalendarSyncRequest
import pl.ambif.ambify.shared.EventTarget
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.LoginRequest
import pl.ambif.ambify.shared.ModuleId
import pl.ambif.ambify.shared.RegisterRequest
import pl.ambif.ambify.shared.SetupRequest
import pl.ambif.ambify.shared.Tokens

class AttentionTest {
    private val tokens = testTokens()
    private var no = 0

    private fun AccountService.session(issued: Tokens): UserSession {
        val token = tokens.verifier.verify(issued.accessToken)
        return UserSession(token.subject, token.getClaim(AccessTokens.SESSION_CLAIM).asString())
    }

    @Test
    fun `requests from the calendar wait for the Owner, described, and go away when decided`() {
        val dir = Files.createTempDirectory("ambify-attention")
        val database = Db.open(dir.resolve("a.db").toString())
        val accounts = AccountService(database, tokens)
        val calendar = CalendarService(database, accounts)
        val attention = AttentionService(database, accounts)
        val owner = accounts.session(accounts.setup(SetupRequest("Pacakowie", "Michał", "michal@example.com", "sekretne1", "S24")))
        org.jetbrains.exposed.v1.jdbc.transactions.transaction(database) {
            pl.ambif.ambify.server.accounts.Users.update({ pl.ambif.ambify.server.accounts.Users.id eq owner.userId }) { it[pl.ambif.ambify.server.accounts.Users.platformAdmin] = false }
        }
        accounts.register(RegisterRequest(accounts.createInvitation(owner).code, "Kuba", "kuba@example.com", "haslo1234", "X"))
        val kuba = accounts.session(accounts.login(LoginRequest("kuba@example.com", "haslo1234", "X")))
        fun add(title: String, date: String) = CalendarChange("c${no++}", CalendarChangeKind.CREATE_EVENT, 0, "e$no", EventValues(
            title = title, startDate = date, endDate = date, startTime = "15:00", endTime = "18:00", forWho = listOf(EventTarget(userId = owner.userId)),
        ))
        calendar.sync(kuba, CalendarSyncRequest(0, listOf(add("Urodziny Janka", "2026-12-12"), add("Mecz", "2026-12-13"), add("Kino", "2026-12-14"))))

        assertTrue(attention.attention(kuba).items.isEmpty())
        val items = attention.attention(owner).items
        assertEquals(3, items.size)
        val first = items.first()
        assertEquals(AttentionKind.REQUEST, first.kind)
        assertEquals(ModuleId.CALENDAR, first.module)
        assertEquals("Kuba", first.personName)
        assertEquals("Urodziny Janka", first.title)
        assertEquals("sob. 12.12 · 15:00–18:00 · dla: Michał", first.detail)
        assertEquals("2026-12-12", first.link!!.date)

        val result = attention.decide(owner, AttentionDecision(items.take(2).map { it.id }, approve = true))
        assertEquals(2, result.done)
        val again = attention.decide(owner, AttentionDecision(listOf(items.first().id, items.last().id), approve = false))
        assertEquals(1, again.done)
        assertEquals(listOf("Ta prośba została już rozpatrzona."), again.failed)
        assertTrue(attention.attention(owner).items.isEmpty())
    }
}
