package pl.ambif.ambify.server

import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import pl.ambif.ambify.shared.AccountPaths
import pl.ambif.ambify.shared.AuthPaths
import pl.ambif.ambify.shared.CommunitySummary
import pl.ambif.ambify.shared.CreateCommunityRequest
import pl.ambif.ambify.shared.GroupWordAsk
import pl.ambif.ambify.shared.GroupWordChoice
import pl.ambif.ambify.shared.GroupWords
import pl.ambif.ambify.shared.Me
import pl.ambif.ambify.shared.SetupRequest
import pl.ambif.ambify.shared.Tokens
import pl.ambif.ambify.shared.WordGender

/** 0.8.2 (B-023, canvas Standardy, boards 13 and 13b): my word for each community. */
class GroupWordsTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private lateinit var database: org.jetbrains.exposed.v1.jdbc.Database

    private fun app(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        val dir = Files.createTempDirectory("ambify-words").toFile()
        database = Db.open(dir.resolve("test.db").path)
        application { module(database, Diagnostics(emptyList()), testTokens()) }
        block()
    }

    private suspend fun HttpClient.michal(): Tokens = json.decodeFromString(
        post(AuthPaths.SETUP) {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SetupRequest("Pacakowie", "Michał", "michal@pacak.waw.pl", "sekretne1", "S24")))
        }.bodyAsText(),
    )

    private suspend fun HttpClient.me(t: Tokens): Me = json.decodeFromString(get(AccountPaths.ME) { bearerAuth(t.accessToken) }.bodyAsText())

    private suspend fun HttpClient.choose(t: Tokens, choice: GroupWordChoice): HttpResponse = put(AccountPaths.GROUP_WORD) {
        bearerAuth(t.accessToken)
        contentType(ContentType.Application.Json)
        setBody(json.encodeToString(choice))
    }

    @Test
    fun newAccountIsNotAskedAndSaysGrupa() = app {
        val michal = client.michal()
        val fresh = client.me(michal)
        assertNull(fresh.groupWordAsk, "board 13b: no question after signing in")
        assertNull(fresh.groupWord, "null = grupa")
        // Saving "grupa" keeps null, so it follows the default.
        val grupa: Me = json.decodeFromString(client.choose(michal, GroupWordChoice(GroupWords.GRUPA)).bodyAsText())
        assertNull(grupa.groupWord)
    }

    @Test
    fun legacyAccountKeepsKragUntilItChooses() = app {
        val michal = client.michal()
        // As V025 + V026 leave an account from before 0.8.2.
        transaction(database) {
            exec("UPDATE users SET group_word = 'krag', group_word_ask = 'LEGACY'")
            exec("UPDATE memberships SET group_word = 'krag'")
        }
        val before = client.me(michal)
        assertEquals(GroupWords.KRAG, before.groupWord)
        assertEquals(GroupWordAsk.LEGACY, before.groupWordAsk)
        // [Nie, zostaw] without "Nie pytaj więcej": the app does not call the server at all; with it: done.
        val kept: Me = json.decodeFromString(client.choose(michal, GroupWordChoice(word = null, done = true)).bodyAsText())
        assertEquals(GroupWords.KRAG, kept.groupWord)
        assertNull(kept.groupWordAsk)
    }

    @Test
    fun eachCommunityHasItsOwnWord() = app {
        val michal = client.michal()
        val pacakowie = client.me(michal).communityId!!
        val druzyna: CommunitySummary = json.decodeFromString(
            client.post(AccountPaths.COMMUNITIES) {
                bearerAuth(michal.accessToken)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateCommunityRequest("Orły Ursynów", GroupWords.DRUZYNA)))
            }.bodyAsText(),
        )
        assertEquals(GroupWords.DRUZYNA, druzyna.groupWord, "the word chosen while founding (screen 2)")
        val rodzina: Me = json.decodeFromString(client.choose(michal, GroupWordChoice(GroupWords.RODZINA, communityId = pacakowie)).bodyAsText())
        val words = rodzina.communities.associate { it.id to it.groupWord }
        assertEquals(GroupWords.RODZINA, words[pacakowie])
        assertEquals(GroupWords.DRUZYNA, words[druzyna.id])
        assertEquals(GroupWords.RODZINA, rodzina.groupWord, "Me carries the current community's word")
        assertEquals(HttpStatusCode.NotFound, client.choose(michal, GroupWordChoice(GroupWords.EKIPA, communityId = "nie-ma")).status)
    }

    @Test
    fun ownWordIsSavedAndABrokenOneRefused() = app {
        val michal = client.michal()
        val own = GroupWords.guess("zbiór znajomych")
        val saved: Me = json.decodeFromString(client.choose(michal, GroupWordChoice(own, done = false)).bodyAsText())
        assertEquals(own, saved.groupWord)
        assertEquals(HttpStatusCode.BadRequest, client.choose(michal, GroupWordChoice(own.copy(gen = " "))).status)
        assertEquals(HttpStatusCode.BadRequest, client.choose(michal, GroupWordChoice(GroupWords.EKIPA.copy(gen = "ekipu"))).status)
        val klasa: Me = json.decodeFromString(client.choose(michal, GroupWordChoice(GroupWords.KLASA)).bodyAsText())
        assertEquals(GroupWords.KLASA, klasa.groupWord)
    }

    @Test
    fun guessesTheForms() {
        fun forms(word: String) = GroupWords.guess(word).let { listOf(it.gen, it.acc, it.ins, it.loc, it.nomPl, it.genPl, it.insPl, it.locPl) }
        assertEquals(listOf("zbioru znajomych", "zbiór znajomych", "zbiorem znajomych", "zbiorze znajomych", "zbiory znajomych", "zbiorów znajomych", "zbiorami znajomych", "zbiorach znajomych"), forms("zbiór znajomych"))
        assertEquals(listOf("paczki", "paczkę", "paczką", "paczce", "paczki", "paczek", "paczkami", "paczkach"), forms("Paczka"))
        assertEquals(listOf("bandy", "bandę", "bandą", "bandzie", "bandy", "band", "bandami", "bandach"), forms("banda"))
        assertEquals(listOf("gangu", "gang", "gangiem", "gangu", "gangi", "gangów", "gangami", "gangach"), forms("gang"))
        assertEquals(listOf("zespołu", "zespół", "zespołem", "zespole", "zespoły", "zespołów", "zespołami", "zespołach"), forms("zespół"))
        assertEquals(listOf("stada", "stado", "stadem", "stadzie", "stada", "stad", "stadami", "stadach"), forms("stado"))
        assertEquals(listOf("kompanii", "kompanię", "kompanią", "kompanii", "kompanie", "kompanii", "kompaniami", "kompaniach"), forms("kompania"))
        assertEquals(GroupWords.EKIPA, GroupWords.guess("Ekipa"))
        assertEquals(GroupWords.KRAG, GroupWords.guess("krąg"))
        assertEquals(WordGender.M, GroupWords.guess("zbiór znajomych").gender)
        assertEquals(WordGender.N, GroupWords.guess("bractwo").gender)
        assertEquals("zbiór Znajomych", GroupWords.guess("Zbiór Znajomych").nom, "only the first letter goes small")
    }

    @Test
    fun storedFormRoundTrips() {
        assertEquals("krag", GroupWords.encode(GroupWords.KRAG))
        val own = GroupWords.guess("zbiór znajomych")
        assertEquals(own, GroupWords.decode(GroupWords.encode(own)))
        assertNull(GroupWords.decode(null))
    }
}
