package pl.ambif.ambify.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import pl.ambif.ambify.server.releases.AppReleases
import pl.ambif.ambify.server.releases.changelogPage
import pl.ambif.ambify.server.releases.polishDate
import pl.ambif.ambify.shared.AppPaths
import pl.ambif.ambify.shared.AppRelease

class ReleasesTest {
    private val dir: File = Files.createTempDirectory("ambify-releases").toFile()

    private fun publish(minVersionCode: Int = 0) {
        dir.resolve("ambify-0.7.0.apk").writeBytes(byteArrayOf(1, 2, 3))
        val release = AppRelease(10, "0.7.0", listOf("Listy zakupów"), "ambify-0.7.0.apk", "abc", 3, minVersionCode, "2026-11-03")
        dir.resolve(AppReleases.LATEST).writeText(Json.encodeToString(release))
    }

    private fun publishKids() {
        val kids = dir.resolve(AppReleases.KIDS_DIR).apply { mkdirs() }
        kids.resolve("ambify-0.7.0-11.apk").writeBytes(byteArrayOf(4, 5))
        val release = AppRelease(11, "0.7.0", emptyList(), "ambify-0.7.0-11.apk", "def", 2, 0, "2026-11-06")
        kids.resolve(AppReleases.LATEST).writeText(Json.encodeToString(release))
    }

    private fun app(block: suspend io.ktor.server.testing.ApplicationTestBuilder.() -> Unit) = testApplication {
        val database = Db.open(dir.resolve("test.db").path)
        application { module(database, Diagnostics(emptyList()), testTokens(), releases = AppReleases(dir)) }
        block()
    }

    @Test
    fun nothingPublishedYet() = app {
        assertEquals(HttpStatusCode.NotFound, client.get(AppPaths.LATEST).status)
        assertContains(client.get(AppPaths.DOWNLOAD).bodyAsText(), "nie jest jeszcze opublikowana")
    }

    @Test
    fun newestReleaseAndItsFileWithoutSigningIn() = app {
        publish()
        val latest = Json.decodeFromString<AppRelease>(client.get(AppPaths.LATEST).bodyAsText())
        assertEquals(10, latest.versionCode)
        // Never below what the server itself still supports.
        assertEquals(Diagnostics.MIN_APP_VERSION_CODE, latest.minVersionCode)

        val apk = client.get("${AppPaths.APK}/ambify-0.7.0.apk")
        assertEquals(HttpStatusCode.OK, apk.status)
        assertEquals(listOf<Byte>(1, 2, 3), apk.bodyAsBytes().toList())

        val page = client.get(AppPaths.DOWNLOAD).bodyAsText()
        assertContains(page, "${AppPaths.APK}/ambify-0.7.0.apk")
        assertContains(page, "3 listopada 2026")
    }

    @Test
    fun higherMinimumFromThePublishWins() = app {
        publish(minVersionCode = 9)
        assertEquals(9, Json.decodeFromString<AppRelease>(client.get(AppPaths.LATEST).bodyAsText()).minVersionCode)
    }

    @Test
    fun onlyPublishedApkFiles() {
        publish()
        dir.resolve("secret.txt").writeText("x")
        val releases = AppReleases(dir)
        assertNull(releases.apk("secret.txt"))
        assertNull(releases.apk("../ambify-0.7.0.apk"))
        assertNull(releases.apk("ambify-0.6.0.apk"))
        assertEquals("ambify-0.7.0.apk", releases.apk("ambify-0.7.0.apk")?.name)
    }

    @Test
    fun kidsChannelIsSeparateFromTheMainOne() = app {
        publish()      // zwykły kanał: versionCode 10
        publishKids()  // kanał kids: versionCode 11, osobny plik
        assertEquals(10, Json.decodeFromString<AppRelease>(client.get(AppPaths.LATEST).bodyAsText()).versionCode)
        assertEquals(11, Json.decodeFromString<AppRelease>(client.get(AppPaths.KIDS_LATEST).bodyAsText()).versionCode)

        val apk = client.get("${AppPaths.KIDS_APK}/ambify-0.7.0-11.apk")
        assertEquals(HttpStatusCode.OK, apk.status)
        assertEquals(listOf<Byte>(4, 5), apk.bodyAsBytes().toList())
        // APK zwykłego kanału nie jest widoczny przez kanał kids i odwrotnie.
        assertEquals(HttpStatusCode.NotFound, client.get("${AppPaths.KIDS_APK}/ambify-0.7.0.apk").status)
    }

    @Test
    fun kidsDownloadPageWarnsToInstallOnlyOnAChildPhone() = app {
        publishKids()
        val page = client.get(AppPaths.KIDS_DOWNLOAD).bodyAsText()
        assertContains(page, "${AppPaths.KIDS_APK}/ambify-0.7.0-11.apk")
        assertContains(page, "tylko na telefonie dziecka")
    }

    @Test
    fun kidsChannelEmptyWhenNothingPublishedThere() = app {
        publish() // tylko zwykły kanał
        assertEquals(HttpStatusCode.NotFound, client.get(AppPaths.KIDS_LATEST).status)
    }

    @Test
    fun datesInPolish() {
        assertEquals("3 listopada 2026", polishDate("2026-11-03"))
        assertEquals("zle", polishDate("zle"))
    }

    @Test
    fun changelogPageShowsVersionsSectionsAndNestedPoints() {
        val page = changelogPage(
            """
            # Lista zmian AMBiFy
            <!-- komentarz dla autora -->
            ## 0.7.1 · 22 listopada 2026
            ### Listy
            - Pamięć <produktów>
              - wiele naraz
            - Zamknij
            ## 0.7.0 · 18 listopada 2026
            - Listy
            """.trimIndent(),
        )
        assertTrue("0.7.1" in page && "22 listopada 2026" in page && "LISTY" in page)
        assertTrue("<li>Pamięć &lt;produktów&gt;</li><ul><li>wiele naraz</li></ul><li>Zamknij</li>" in page)
        assertTrue("komentarz" !in page)
        assertEquals(2, Regex("<section class=\"card\">").findAll(page).count())
        assertTrue("pojawi się" in changelogPage(null))
    }

    @Test
    fun changelogPageShowsBoldInsteadOfStars() {
        // B-018: "**…**" from app/changelog.md is bold on the page, not stars; text stays escaped.
        val page = changelogPage(
            """
            ## 0.7.9 · 27 listopada 2026
            - **„Zgłoś błąd”** w Ustawieniach, plan o **4:00** i <b>
            Zwykły tekst z **ważnym** słowem
            - samotne ** zostaje
            """.trimIndent(),
        )
        assertTrue("<li><strong>„Zgłoś błąd”</strong> w Ustawieniach, plan o <strong>4:00</strong> i &lt;b&gt;</li>" in page)
        assertTrue("Zwykły tekst z <strong>ważnym</strong> słowem" in page)
        assertTrue("<li>samotne ** zostaje</li>" in page)
    }
}
