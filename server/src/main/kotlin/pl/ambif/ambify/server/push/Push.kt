package pl.ambif.ambify.server.push

import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.put
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.KeyFactory
import java.security.Signature
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.util.Base64
import kotlin.concurrent.thread
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.slf4j.LoggerFactory
import pl.ambif.ambify.server.accounts.ApiException
import pl.ambif.ambify.server.accounts.Sessions
import pl.ambif.ambify.server.accounts.UserSession
import pl.ambif.ambify.server.accounts.session
import pl.ambif.ambify.shared.PushPaths
import pl.ambif.ambify.shared.PushToken

/** V020: one FCM address per signed-in phone. */
object PushTokens : Table("push_tokens") {
    val sessionId = text("session_id")
    val userId = text("user_id")
    val token = text("token")
    val updatedAt = long("updated_at")
    override val primaryKey = PrimaryKey(sessionId)
}

/**
 * 0.7.11: wakes phones through Google's push channel. Only an empty "sync" goes through Google; the phone then asks
 * this server what to do. Without a [sender] (no key configured, tests) nothing is sent and the phones catch up when
 * they ask by themselves.
 */
class Push(private val database: Database, private val sender: FcmSender? = null, private val clock: () -> Long = System::currentTimeMillis) {
    private val log = LoggerFactory.getLogger(Push::class.java)

    fun saveToken(session: UserSession, token: String) {
        val clean = token.trim()
        if (clean.isEmpty() || clean.length > 4096) throw ApiException(HttpStatusCode.BadRequest, "invalid_request", "Nieprawidłowe dane.")
        transaction(database) {
            val updated = PushTokens.update({ PushTokens.sessionId eq session.sessionId }) {
                it[PushTokens.token] = clean
                it[updatedAt] = clock()
            }
            if (updated == 0) PushTokens.insert {
                it[sessionId] = session.sessionId
                it[userId] = session.userId
                it[PushTokens.token] = clean
                it[updatedAt] = clock()
            }
        }
    }

    /** The FCM addresses of [userId]'s signed-in phones (a signed-out phone's address goes with its session). */
    fun tokensOf(userId: String): List<Pair<String, String>> = transaction(database) {
        PushTokens.join(Sessions, JoinType.INNER, PushTokens.sessionId, Sessions.id)
            .selectAll().where { PushTokens.userId eq userId }
            .map { it[PushTokens.sessionId] to it[PushTokens.token] }
    }

    /** Wakes every signed-in phone of [userId], in the background (the request does not wait for Google). */
    fun wake(userId: String) {
        val sender = sender ?: return
        val tokens = tokensOf(userId)
        if (tokens.isEmpty()) return
        thread(isDaemon = true, name = "push") {
            for ((sessionId, token) in tokens) {
                when (runCatching { sender.send(token) }.getOrElse { log.warn("FCM: {}", it.message); FcmSender.Result.FAILED }) {
                    // Google no longer knows this address (app removed or data cleared): forget it.
                    FcmSender.Result.GONE -> transaction(database) { PushTokens.deleteWhere { PushTokens.sessionId eq sessionId } }
                    else -> Unit
                }
            }
        }
    }
}

fun Route.pushRoutes(push: Push) {
    authenticate("user") {
        put(PushPaths.TOKEN) {
            push.saveToken(call.session(), call.receive<PushToken>().token)
            call.respond(HttpStatusCode.NoContent)
        }
    }
}

/**
 * Sends FCM messages with the HTTP v1 API, signed in with the Firebase service account [keyFile] (a short-lived
 * Google access token from a self-signed RS256 JWT; no Google libraries needed). The key never leaves the server.
 */
class FcmSender(keyFile: File, private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
    enum class Result { OK, GONE, FAILED }

    private val log = LoggerFactory.getLogger(FcmSender::class.java)
    private val key: JsonObject = Json.parseToJsonElement(keyFile.readText()).jsonObject
    private val project = key.getValue("project_id").jsonPrimitive.content
    private val email = key.getValue("client_email").jsonPrimitive.content
    private val privateKey: RSAPrivateKey = run {
        val pem = key.getValue("private_key").jsonPrimitive.content
            .replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "").replace(Regex("\\s"), "")
        KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem))) as RSAPrivateKey
    }
    @Volatile private var accessToken: String? = null
    @Volatile private var accessUntil = 0L

    /** An empty high-priority "sync" message to one phone; delivered within seconds also to a sleeping phone. */
    fun send(deviceToken: String): Result {
        val body = buildJsonObject {
            putJsonObject("message") {
                put("token", deviceToken)
                putJsonObject("data") { put("t", "sync") }
                putJsonObject("android") {
                    put("priority", "HIGH")
                    // A phone that is off gets it when it is back on, within a day.
                    put("ttl", "86400s")
                }
            }
        }.toString()
        val request = HttpRequest.newBuilder(URI("https://fcm.googleapis.com/v1/projects/$project/messages:send"))
            .timeout(Duration.ofSeconds(15))
            .header("Authorization", "Bearer ${token()}")
            .header("Content-Type", "application/json; charset=UTF-8")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        return when {
            response.statusCode() == 200 -> Result.OK
            response.statusCode() == 404 || "UNREGISTERED" in response.body() -> Result.GONE
            else -> {
                log.warn("FCM {}: {}", response.statusCode(), response.body().take(300))
                Result.FAILED
            }
        }
    }

    @Synchronized
    private fun token(): String {
        val now = System.currentTimeMillis()
        accessToken?.takeIf { now < accessUntil }?.let { return it }
        val seconds = now / 1000
        fun b64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val header = b64("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val claims = b64(
            buildJsonObject {
                put("iss", email)
                put("scope", "https://www.googleapis.com/auth/firebase.messaging")
                put("aud", "https://oauth2.googleapis.com/token")
                put("iat", seconds)
                put("exp", seconds + 3600)
            }.toString().toByteArray(),
        )
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update("$header.$claims".toByteArray())
        }.sign()
        val assertion = "$header.$claims.${b64(signature)}"
        val form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", Charsets.UTF_8) + "&assertion=" + assertion
        val response = http.send(
            HttpRequest.newBuilder(URI("https://oauth2.googleapis.com/token"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build(),
            HttpResponse.BodyHandlers.ofString(),
        )
        check(response.statusCode() == 200) { "Google token ${response.statusCode()}: ${response.body().take(200)}" }
        val answer = Json.parseToJsonElement(response.body()).jsonObject
        val fresh = answer.getValue("access_token").jsonPrimitive.content
        val life = (answer["expires_in"] as? JsonPrimitive)?.long ?: 3600
        accessToken = fresh
        // A few minutes before Google's end, so a send never meets an expired token.
        accessUntil = now + (life - 300) * 1000
        return fresh
    }
}
