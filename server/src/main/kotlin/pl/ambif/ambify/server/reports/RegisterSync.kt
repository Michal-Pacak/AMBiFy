package pl.ambif.ambify.server.reports

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import pl.ambif.ambify.shared.ReportStatus

/** One report as the bug register says it should be (written by server/deploy/register-sync.py). */
@Serializable
data class RegisterEntry(
    /** The report's id or its beginning (at least 8 characters), as the register quotes it. */
    val id: String,
    /** B-NNN of the register entry. */
    val number: String? = null,
    val status: ReportStatus,
    /** IN_FIX: the version with the fix. */
    val version: String? = null,
    /** REJECTED: the comment for the reporter. */
    val explanation: String? = null,
)

@Serializable
data class RegisterFile(val reports: List<RegisterEntry> = emptyList())

/**
 * 0.8.1: keeps the reports' statuses as the bug register says (Michał's rule 10.12.2026: statuses are always current
 * and nobody has to click them). Every minute it looks at [file]; when its content changed (and once at start) the
 * entries go to [ReportService.applyRegister]. A missing or broken file changes nothing.
 */
class RegisterSync(private val file: File, private val reports: ReportService) {
    private val log = LoggerFactory.getLogger("register-sync")
    private val json = Json { ignoreUnknownKeys = true }
    private var lastHash: String? = null

    /** Applies the file if it changed since the last look; answers how many reports changed (null = nothing read). */
    @Synchronized
    fun check(): Int? {
        if (!file.isFile) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (hash == lastHash) return null
        val parsed = runCatching { json.decodeFromString<RegisterFile>(bytes.decodeToString()) }
            .onFailure { log.warn("{}: {}", file, it.message) }
            .getOrNull() ?: return null
        val changed = reports.applyRegister(parsed.reports)
        lastHash = hash
        if (changed > 0) log.info("register: {} report(s) changed", changed)
        return changed
    }

    fun start() {
        val executor = Executors.newSingleThreadScheduledExecutor { Thread(it, "register-sync").apply { isDaemon = true } }
        executor.scheduleWithFixedDelay({ runCatching { check() }.onFailure { log.warn("register sync: {}", it.message) } }, 0, 60, TimeUnit.SECONDS)
    }
}
