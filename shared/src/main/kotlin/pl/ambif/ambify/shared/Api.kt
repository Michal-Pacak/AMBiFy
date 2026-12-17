package pl.ambif.ambify.shared

import kotlinx.serialization.Serializable

object ApiPaths {
    const val HEALTH = "/health"
    const val DIAGNOSTICS = "/diagnostics"
}

object ApiHeaders {
    /** The app's versionCode, used by the server to check compatibility. */
    const val APP_VERSION_CODE = "X-AMBiFy-App-Version-Code"
    const val APP_VERSION_NAME = "X-AMBiFy-App-Version-Name"
    /** Id of the community the request is about; without it the server uses the person's first community. */
    const val COMMUNITY = "X-AMBiFy-Community"
    /** Set to "1" by nginx on requests from outside home (ambify.pacak.waw.pl); the app never sends it. */
    const val PUBLIC = "X-AMBiFy-Public"
    /** What the app's code knows ([ApiLevels]); missing = 1. TEST and PROD version codes differ, so not by them. */
    const val API_LEVEL = "X-AMBiFy-Api"
}

/**
 * Levels of the API an app knows. Enum values newer than an app's level are left out of what the server sends it
 * (an unknown enum value makes kotlinx.serialization fail the whole answer — the lesson of LISTS_ATTACHMENTS).
 */
object ApiLevels {
    /** 0.8.0: Kalendarz — Action.CALENDAR_CATEGORIES/REMIND_OTHERS/SCHOOL_DAYS, Feature.CALENDAR_REMINDERS. */
    const val CALENDAR = 2
    /** 0.8.0 (B-033): one-time silence schedules (SilenceSchedule.date) — older apps would run them every week. */
    const val ONE_TIME_SILENCE = 3
    /** 0.8.1: ReportStatus.TRIAGE ("W analizie"). */
    const val REPORT_TRIAGE = 4
    /** 0.8.3: Kalendarz Google grupy — Action.CALENDAR_GOOGLE_GROUP. */
    const val GOOGLE = 5
    const val CURRENT = GOOGLE

    private val SINCE_CALENDAR_ACTIONS = setOf(Action.CALENDAR_CATEGORIES, Action.CALENDAR_REMIND_OTHERS, Action.CALENDAR_SCHOOL_DAYS)

    fun knows(level: Int, action: Action): Boolean = when (action) {
        in SINCE_CALENDAR_ACTIONS -> level >= CALENDAR
        Action.CALENDAR_GOOGLE_GROUP -> level >= GOOGLE
        else -> true
    }
    fun knows(level: Int, feature: Feature): Boolean = level >= CALENDAR || feature != Feature.CALENDAR_REMINDERS

    /** The schedules an app of [level] may get: without one-time ones below [ONE_TIME_SILENCE]. */
    fun schedules(level: Int, schedules: List<SilenceSchedule>): List<SilenceSchedule> =
        if (level >= ONE_TIME_SILENCE) schedules else schedules.filter { it.date == null }
    fun silence(level: Int, list: List<StudentSilence>): List<StudentSilence> =
        if (level >= ONE_TIME_SILENCE) list else list.map { it.copy(schedules = schedules(level, it.schedules)) }
    fun silence(level: Int, mine: MySilence): MySilence = mine.copy(schedules = schedules(level, mine.schedules))

    /** Below [REPORT_TRIAGE] a report "W analizie" shows as "Wysłane", without that step in its history. */
    fun report(level: Int, report: MyReport): MyReport =
        if (level >= REPORT_TRIAGE) report else report.copy(
            status = if (report.status == ReportStatus.TRIAGE) ReportStatus.SENT else report.status,
            history = report.history.filter { it.status != ReportStatus.TRIAGE },
        )
    fun reports(level: Int, list: List<MyReport>): List<MyReport> = list.map { report(level, it) }
    fun platformReports(level: Int, list: List<PlatformReport>): List<PlatformReport> =
        if (level >= REPORT_TRIAGE) list else list.map { it.copy(report = report(level, it.report)) }
}

object HealthStatus {
    const val OK = "ok"
    /** The server answers, but at least one diagnostic check reports a problem. */
    const val DEGRADED = "degraded"
}

@Serializable
data class HealthResponse(
    val status: String,
    val version: String,
    val database: String,
)

@Serializable
enum class CheckStatus { OK, WARNING, ERROR, NOT_AVAILABLE }

@Serializable
data class DiagnosticResult(
    val id: String,
    val name: String,
    val status: CheckStatus,
    val detail: String,
)

@Serializable
data class DiagnosticsResponse(
    val serverVersion: String,
    val checks: List<DiagnosticResult>,
)
