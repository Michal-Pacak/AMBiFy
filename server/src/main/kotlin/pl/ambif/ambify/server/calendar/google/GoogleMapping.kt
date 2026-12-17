package pl.ambif.ambify.server.calendar.google

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import pl.ambif.ambify.shared.EventKind
import pl.ambif.ambify.shared.EventTarget
import pl.ambif.ambify.shared.EventValues
import pl.ambif.ambify.shared.ExtraActivity
import pl.ambif.ambify.shared.Frequency
import pl.ambif.ambify.shared.MonthMode
import pl.ambif.ambify.shared.Recurrence
import pl.ambif.ambify.shared.Reminder

/**
 * AMBiFy event ↔ Google event (Calendar API v3). Time is Europe/Warsaw; an all-day event ends the day after in Google
 * (exclusive end). What Google has no field for (Dla kogo, Kto widzi, category, kind, reminders, "bez dni wolnych")
 * travels in extendedProperties.private, so it comes back from Google unchanged.
 */
internal object GoogleMapping {
    val ZONE: ZoneId = ZoneId.of("Europe/Warsaw")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    /** extendedProperties.private keys. */
    const val KEY_ID = "ambifyId"
    const val KEY_META = "ambify"
    const val KEY_ACTIVITY = "ambifyActivity"

    /** Google allows 1024 characters per value. */
    private const val MAX_VALUE = 1024

    /** The AMBiFy-only part of an event. */
    @Serializable
    data class Meta(
        val kind: EventKind = EventKind.EVENT,
        val forAll: Boolean = true,
        val forWho: List<EventTarget> = emptyList(),
        val viewers: List<EventTarget> = emptyList(),
        val categoryId: String? = null,
        val reminders: List<Reminder> = emptyList(),
        val skipSchoolFree: Boolean = false,
    )

    fun meta(values: EventValues) = Meta(
        values.kind, values.forAll, values.forWho, values.viewers, values.categoryId, values.reminders, values.recurrence.skipSchoolFree,
    )

    private fun encodeMeta(meta: Meta): String {
        var text = json.encodeToString(meta)
        if (text.length > MAX_VALUE) text = json.encodeToString(meta.copy(reminders = emptyList()))
        if (text.length > MAX_VALUE) text = json.encodeToString(meta.copy(reminders = emptyList(), viewers = emptyList()))
        return text
    }

    fun decodeMeta(item: JsonObject): Meta? =
        item.obj("extendedProperties")?.obj("private")?.text(KEY_META)?.let { runCatching { json.decodeFromString<Meta>(it) }.getOrNull() }

    fun ambifyId(item: JsonObject): String? = item.obj("extendedProperties")?.obj("private")?.text(KEY_ID)

    fun activityId(item: JsonObject): String? = item.obj("extendedProperties")?.obj("private")?.text(KEY_ACTIVITY)

    // --- AMBiFy → Google ---

    /** The whole Google event of [values] (a PUT replaces the event, so everything AMBiFy manages is here). */
    fun toGoogle(eventId: String, values: EventValues): JsonObject = buildJsonObject {
        put("summary", values.title)
        put("location", values.place.orEmpty())
        put("description", values.description.orEmpty())
        times(values.allDay, values.startDate, values.startTime, values.endDate, values.endTime)
        rrule(values)?.let { put("recurrence", JsonArray(listOf(JsonPrimitive(it)))) }
        putJsonObject("extendedProperties") {
            putJsonObject("private") {
                put(KEY_ID, eventId)
                put(KEY_META, encodeMeta(meta(values)))
            }
        }
    }

    /** One changed occurrence ("Tylko to"): its own values, the rule stays on the series. */
    fun occurrence(values: EventValues): JsonObject = buildJsonObject {
        put("summary", values.title)
        put("location", values.place.orEmpty())
        put("description", values.description.orEmpty())
        times(values.allDay, values.startDate, values.startTime, values.endDate, values.endTime)
    }

    /** 3a: an extra activity of the Timetable ("Dodaj do kalendarza"), one way; [student] its pupil's name. */
    fun activity(activity: ExtraActivity, student: String?): JsonObject = buildJsonObject {
        put("summary", listOfNotNull(activity.name, student?.takeIf { it.isNotBlank() }).joinToString(" · "))
        put("location", activity.place.orEmpty())
        put("description", "Zajęcia dodatkowe z Planu lekcji w AMBiFy — zmieniasz je w AMBiFy.")
        times(false, activity.startDate, activity.startTime, activity.startDate, activity.endTime)
        val values = EventValues(title = activity.name, startDate = activity.startDate, startTime = activity.startTime, endDate = activity.startDate, endTime = activity.endTime, recurrence = activity.recurrence)
        rrule(values)?.let { put("recurrence", JsonArray(listOf(JsonPrimitive(it)))) }
        putJsonObject("extendedProperties") { putJsonObject("private") { put(KEY_ACTIVITY, activity.id) } }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.times(allDay: Boolean, startDate: String, startTime: String?, endDate: String, endTime: String?) {
        if (allDay) {
            putJsonObject("start") { put("date", startDate) }
            putJsonObject("end") { put("date", LocalDate.parse(endDate).plusDays(1).toString()) }
        } else {
            putJsonObject("start") { put("dateTime", "${startDate}T${startTime}:00"); put("timeZone", ZONE.id) }
            putJsonObject("end") { put("dateTime", "${endDate}T${endTime}:00"); put("timeZone", ZONE.id) }
        }
    }

    /** RFC 5545 rule of [values], or null when the event does not repeat. */
    fun rrule(values: EventValues): String? {
        val r = values.recurrence
        if (r.frequency == Frequency.NONE) return null
        val start = LocalDate.parse(values.startDate)
        val parts = mutableListOf("FREQ=${r.frequency.name}")
        if (r.interval > 1) parts += "INTERVAL=${r.interval}"
        when (r.frequency) {
            Frequency.WEEKLY -> {
                val days = r.weekdays.filter { it in 1..7 }.ifEmpty { listOf(start.dayOfWeek.value) }.sorted()
                parts += "BYDAY=" + days.joinToString(",") { DAYS[it - 1] }
            }
            Frequency.MONTHLY -> parts += if (r.monthMode == MonthMode.NTH_WEEKDAY) {
                "BYDAY=${(start.dayOfMonth - 1) / 7 + 1}${DAYS[start.dayOfWeek.value - 1]}"
            } else {
                "BYMONTHDAY=${start.dayOfMonth}"
            }
            else -> Unit
        }
        r.count?.let { parts += "COUNT=$it" }
        r.endDate?.let { end ->
            val day = LocalDate.parse(end)
            parts += if (values.allDay) {
                "UNTIL=" + day.format(BASIC_DATE)
            } else {
                // UNTIL of a timed event is UTC: the end of that day in Warsaw.
                "UNTIL=" + LocalDateTime.of(day, LocalTime.of(23, 59, 59)).atZone(ZONE).withZoneSameInstant(ZoneOffset.UTC).format(UTC_STAMP)
            }
        }
        return "RRULE:" + parts.joinToString(";")
    }

    // --- Google → AMBiFy ---

    /** Start and end of a Google event in Warsaw: (allDay, startDate, startTime, endDate, endTime). */
    data class Times(val allDay: Boolean, val startDate: String, val startTime: String?, val endDate: String, val endTime: String?)

    fun times(item: JsonObject): Times? {
        val start = item.obj("start") ?: return null
        val end = item.obj("end") ?: start
        start.text("date")?.let { date ->
            val last = end.text("date")?.let { LocalDate.parse(it).minusDays(1) } ?: LocalDate.parse(date)
            return Times(true, date, null, maxOf(last, LocalDate.parse(date)).toString(), null)
        }
        val from = local(start) ?: return null
        val to = (local(end) ?: return null).let { if (it.isBefore(from)) from else it }
        return Times(false, from.toLocalDate().toString(), from.toLocalTime().format(HM), to.toLocalDate().toString(), to.toLocalTime().format(HM))
    }

    /** The original start day of a changed / cancelled instance (Warsaw). */
    fun originalDate(item: JsonObject): String? {
        val original = item.obj("originalStartTime") ?: return null
        original.text("date")?.let { return it }
        return local(original)?.toLocalDate()?.toString()
    }

    /**
     * A Google time in Warsaw. Google gives "2026-12-16T18:00:00+01:00", or (as sent) a time without an offset and
     * the zone in "timeZone".
     */
    private fun local(time: JsonObject): LocalDateTime? {
        val text = time.text("dateTime") ?: return null
        return runCatching { OffsetDateTime.parse(text).atZoneSameInstant(ZONE).toLocalDateTime() }.getOrNull()
            ?: runCatching {
                val zone = time.text("timeZone")?.let { ZoneId.of(it) } ?: ZONE
                LocalDateTime.parse(text).atZone(zone).withZoneSameInstant(ZONE).toLocalDateTime()
            }.getOrNull()
    }

    /**
     * The values of a Google event. [base]: the AMBiFy values it replaces (their hidden fields are kept when Google
     * has none, e.g. an event made in Google and changed in AMBiFy since). New events from the group's Google calendar
     * are "dla wszystkich", "Bez kategorii" (decision 16.12). Null when the times cannot be read.
     * [recurrence] false: an occurrence (its rule stays on the series).
     */
    fun fromGoogle(item: JsonObject, base: EventValues?, recurrence: Boolean = true): Converted? {
        val t = times(item) ?: return null
        val meta = decodeMeta(item) ?: base?.let { meta(it) } ?: Meta()
        val (rule, supported) = if (recurrence) parseRecurrence(item.array("recurrence"), LocalDate.parse(t.startDate), t.allDay) else (Recurrence() to true)
        val values = EventValues(
            title = item.text("summary")?.trim().orEmpty().ifEmpty { "(bez tytułu)" }.take(pl.ambif.ambify.shared.Calendars.MAX_TITLE),
            kind = meta.kind,
            allDay = t.allDay,
            startDate = t.startDate,
            startTime = t.startTime,
            endDate = t.endDate,
            endTime = t.endTime,
            place = item.text("location")?.trim()?.ifEmpty { null }?.take(pl.ambif.ambify.shared.Calendars.MAX_PLACE),
            description = item.text("description")?.trim()?.ifEmpty { null }?.take(pl.ambif.ambify.shared.Calendars.MAX_DESCRIPTION),
            categoryId = meta.categoryId,
            forAll = meta.forAll,
            forWho = meta.forWho,
            viewers = meta.viewers,
            recurrence = rule.copy(skipSchoolFree = rule.frequency != Frequency.NONE && meta.skipSchoolFree),
            reminders = meta.reminders,
        )
        return Converted(values, supported)
    }

    /** [supported] false: Google's rule says more than AMBiFy can (it was simplified). */
    data class Converted(val values: EventValues, val supported: Boolean)

    /**
     * Google's recurrence lines → an AMBiFy rule. Unknown parts (BYSETPOS, "last Friday", several month days, RDATE…)
     * give a simplified rule and supported = false. EXDATE lines are left to the caller ([exdates]).
     */
    fun parseRecurrence(lines: JsonArray, start: LocalDate, allDay: Boolean): Pair<Recurrence, Boolean> {
        val texts = lines.mapNotNull { (it as? JsonPrimitive)?.content }
        val rule = texts.firstOrNull { it.startsWith("RRULE:") } ?: return Recurrence() to texts.none { it.startsWith("RDATE") }
        var supported = texts.none { it.startsWith("RDATE") || it.startsWith("EXRULE") } && texts.count { it.startsWith("RRULE:") } == 1
        val parts = rule.removePrefix("RRULE:").split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        val frequency = when (parts["FREQ"]) {
            "DAILY" -> Frequency.DAILY
            "WEEKLY" -> Frequency.WEEKLY
            "MONTHLY" -> Frequency.MONTHLY
            "YEARLY" -> Frequency.YEARLY
            else -> return Recurrence() to false
        }
        val known = setOf("FREQ", "INTERVAL", "BYDAY", "BYMONTHDAY", "COUNT", "UNTIL", "WKST", "BYMONTH")
        if (parts.keys.any { it !in known }) supported = false
        var recurrence = Recurrence(frequency = frequency, interval = parts["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1)
        val byDay = parts["BYDAY"]?.split(',').orEmpty()
        when (frequency) {
            Frequency.WEEKLY -> {
                val days = byDay.mapNotNull { d -> DAYS.indexOf(d.takeLast(2)).takeIf { it >= 0 && d.length == 2 }?.plus(1) }
                if (days.size != byDay.size) supported = false
                recurrence = recurrence.copy(weekdays = days.sorted())
            }
            Frequency.MONTHLY -> {
                val day = byDay.singleOrNull()
                if (day != null) {
                    val nth = day.dropLast(2).toIntOrNull()
                    val weekday = DAYS.indexOf(day.takeLast(2)) + 1
                    if (nth != (start.dayOfMonth - 1) / 7 + 1 || weekday != start.dayOfWeek.value) supported = false
                    recurrence = recurrence.copy(monthMode = MonthMode.NTH_WEEKDAY)
                } else {
                    if (byDay.isNotEmpty()) supported = false
                    parts["BYMONTHDAY"]?.let { if (it.toIntOrNull() != start.dayOfMonth) supported = false }
                }
            }
            else -> {
                if (byDay.isNotEmpty() || parts["BYMONTHDAY"]?.let { it.toIntOrNull() != start.dayOfMonth } == true) supported = false
            }
        }
        if (parts["BYMONTH"]?.let { frequency != Frequency.YEARLY || it.toIntOrNull() != start.monthValue } == true) supported = false
        parts["COUNT"]?.toIntOrNull()?.let { recurrence = recurrence.copy(count = it) }
        parts["UNTIL"]?.let { until -> untilDate(until)?.let { recurrence = recurrence.copy(endDate = it.toString()) } }
        return recurrence to supported
    }

    /** Dates cancelled with EXDATE lines (Google keeps them for some calendars made elsewhere). */
    fun exdates(lines: JsonArray): List<String> = lines.mapNotNull { (it as? JsonPrimitive)?.content }.filter { it.startsWith("EXDATE") }
        .flatMap { line -> line.substringAfter(':').split(',') }
        .mapNotNull { untilDate(it.trim())?.toString() }

    /** "20270101" or "20270101T225959Z" (UTC) or "20270101T120000" (local) → the Warsaw day. */
    private fun untilDate(text: String): LocalDate? = runCatching {
        when {
            text.length == 8 -> LocalDate.parse(text, BASIC_DATE)
            text.endsWith("Z") -> LocalDateTime.parse(text, UTC_STAMP).atOffset(ZoneOffset.UTC).atZoneSameInstant(ZONE).toLocalDate()
            else -> LocalDateTime.parse(text, LOCAL_STAMP).toLocalDate()
        }
    }.getOrNull()

    /** When Google last changed the item (ms), for "the later change wins". */
    fun updatedAt(item: JsonObject): Long = item.text("updated")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0

    /** Two values the same for the person (empty place = no place)? Avoids sending a change back and forth. */
    fun same(a: EventValues, b: EventValues): Boolean = normal(a) == normal(b)

    private fun normal(v: EventValues) = v.copy(
        place = v.place?.trim()?.ifEmpty { null },
        description = v.description?.trim()?.ifEmpty { null },
        forWho = if (v.forAll) emptyList() else v.forWho.sortedBy { "${it.roleId}${it.userId}" },
        viewers = v.viewers.sortedBy { "${it.roleId}${it.userId}" },
        recurrence = if (v.recurrence.frequency == Frequency.NONE) Recurrence() else v.recurrence.copy(weekdays = v.recurrence.weekdays.sorted()),
    )

    /** An instant around [date] in Warsaw, RFC 3339 (for asking Google for the instances of one day). */
    // Live on TEST 17.12: OffsetDateTime.toString() drops ":00" seconds ("…T00:00+01:00") and Google answers 400 —
    // RFC 3339 needs the seconds.
    fun instant(date: LocalDate, days: Long): String = date.plusDays(days).atStartOfDay(ZONE).format(RFC3339)

    private val RFC3339 = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")

    private val DAYS = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
    private val BASIC_DATE = DateTimeFormatter.BASIC_ISO_DATE
    private val UTC_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    private val LOCAL_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val HM = DateTimeFormatter.ofPattern("HH:mm")
}
