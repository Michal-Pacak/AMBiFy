package pl.ambif.ambify.modules.timetable

import android.app.AlarmManager
import android.app.AutomaticZenRule
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.service.notification.Condition
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import pl.ambif.ambify.MainActivity
import pl.ambif.ambify.R
import pl.ambif.ambify.shared.Recurrences
import pl.ambif.ambify.shared.SchoolSilence
import pl.ambif.ambify.shared.SilenceOff
import pl.ambif.ambify.shared.SilenceReport
import pl.ambif.ambify.shared.OverrideKind
import pl.ambif.ambify.shared.SilenceOverride
import pl.ambif.ambify.shared.SilenceSchedule
import pl.ambif.ambify.shared.SilenceSchedules

/** One school day's silence on this phone, epoch millis. */
@Serializable
internal data class SilenceWindow(val date: String, val from: Long, val to: Long)

/**
 * 0.7.12: one period of silence, from the school ([school]) or a schedule: [key] tells it apart (the student switches
 * off one period, not the schedule), [name] for the notification ("Szkoła", "Noc"), [by] who set it.
 */
internal data class SilencePeriod(val key: String, val name: String, val from: Long, val to: Long, val school: Boolean, val by: String?)

/** What this phone remembers about the school silence (one small JSON in its preferences). */
@Serializable
internal data class SilenceState(
    /** The signed-in person; their students with the silence switched on silence this phone. */
    val me: String? = null,
    /** The silence is switched on for one of my students (from the newest saved week). */
    val wanted: Boolean = false,
    /** Who switched it on (a name), for the request to allow "Do not disturb". */
    val by: String? = null,
    /** A community the silence comes from: the phone reports its state there. */
    val communityId: String? = null,
    val windows: List<SilenceWindow> = emptyList(),
    val ruleId: String? = null,
    /** Before 0.7.11: the day this phone went quiet (read once into [active]). */
    val quietDate: String? = null,
    /** The day the student switched the school silence off (then not again that day). */
    val offDate: String? = null,
    /** The last 7 days' offs, sent with every report. */
    val offs: List<SilenceOff> = emptyList(),
    /** The day the request to allow "Do not disturb" was last shown as a notification. */
    val askedDate: String? = null,
    /** 0.7.11: whether this phone is in its silence now (school or a parent's). */
    val active: Boolean = false,
    /** 0.7.11: what the parents set from the app (the latest), as last fetched from the server. */
    val override: SilenceOverride? = null,
    /** The parent's silence the student switched off (its [SilenceOverride.at]): not again. */
    val overrideOffAt: Long? = null,
    /** The parent's "sound back" already announced in a notification (its at). */
    val loudShownAt: Long? = null,
    /** 0.7.12: the parents' silence schedules for this account (from the server, kept for offline). */
    val schedules: List<SilenceSchedule> = emptyList(),
    /** 0.7.12: the periods the student switched off ([SilencePeriod.key]), the latest few. */
    val offKeys: List<String> = emptyList(),
    /** 0.7.12: the schedules' alarms set (to cancel them when the schedules change) and the day they were set. */
    val scheduleAlarms: List<Long> = emptyList(),
    val alarmsDate: String? = null,
    /** 0.7.12: why it is quiet now and until when (for the parents). */
    val why: String? = null,
    val whyUntil: Long? = null,
)

/**
 * School silence (0.7.10): when a parent switches it on for a student linked to my account, this phone goes fully
 * quiet (Android's "Do not disturb", total silence: calls, alarms, media) from the start of the first lesson to the
 * end of the last one, from the offline copy of the plan — it works without a network. The student may switch it
 * off (the tile or "Wyłącz ciszę na dziś"); the phone does not fight it, stays loud until the end of that day and
 * reports when it happened. Android asks once for "Do not disturb" access; until then the phone asks the student.
 */
object SilenceScheduler {
    private const val PREFS = "school_silence"
    private const val KEY = "state"
    /** Both notifications go among the ordinary ones (not the folded "silent" ones), still without a sound. */
    private const val CHANNEL = "school_silence_main"
    private const val NOTE_QUIET = 7301
    private const val NOTE_ASK = 7302
    private const val NOTE_LOUD = 7303
    internal const val ACTION_TICK = "pl.ambif.ambify.silence.TICK"
    internal const val ACTION_OFF = "pl.ambif.ambify.silence.OFF"
    /** While quiet the phone looks every 10 minutes whether the student switched it off. */
    private const val CHECK_MILLIS = 10 * 60 * 1000L
    private val CONDITION: Uri = Uri.parse("ambify://school-silence")
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Whether the window asking for "Do not disturb" access should show (updated at every [sync]). */
    internal val accessNeeded = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** The signed-in person (after signing in and at every start of the app). */
    fun setMe(context: Context, myId: String) {
        val state = load(context)
        if (state.me != myId) save(context, SilenceState(me = myId, ruleId = state.ruleId))
        replan(context)
    }

    /** After the copy of the plan changed: the next two weeks' silences again, then [sync]. */
    fun replan(context: Context) {
        val state = load(context)
        val me = state.me ?: return
        val today = LocalDate.now()
        var newest = -1L
        var wanted = false
        var by: String? = null
        var community: String? = null
        val days = sortedMapOf<String, Pair<LocalTime, LocalTime>>()
        for (communityId in TimetableCache.communities(context)) {
            for (monday in listOf(Recurrences.mondayOf(today), Recurrences.mondayOf(today).plusWeeks(1))) {
                val saved = TimetableCache.load(context, communityId, monday.toString()) ?: continue
                val mine = saved.week.students.filter { it.memberId == me }
                // Whether it is switched on: from the newest copy (an older one may still say otherwise).
                if (mine.isNotEmpty() && saved.savedAt > newest) {
                    newest = saved.savedAt
                    wanted = mine.any { it.silent }
                    by = mine.firstOrNull { it.silent }?.silencedBy
                    community = communityId
                }
                for (student in mine.filter { it.silent }) {
                    for (date in saved.week.lessons[student.id].orEmpty().map { it.date }.toSet()) {
                        if (date < today.toString()) continue
                        val window = SchoolSilence.window(saved.week.lessons[student.id].orEmpty(), date) ?: continue
                        days[date] = days[date]?.let { minOf(it.first, window.first) to maxOf(it.second, window.second) } ?: window
                    }
                }
            }
        }
        val zone = ZoneId.systemDefault()
        val windows = if (!wanted) emptyList() else days.map { (date, span) ->
            val day = LocalDate.parse(date)
            SilenceWindow(date, day.atTime(span.first).atZone(zone).toInstant().toEpochMilli(), day.atTime(span.second).atZone(zone).toInstant().toEpochMilli())
        }
        // The schedules' alarms too (after a restart of the phone Android has forgotten them all).
        val next = planSchedules(context, state.copy(wanted = wanted, by = by, communityId = community ?: state.communityId, windows = windows), System.currentTimeMillis())
        save(context, next)
        plan(context, state.windows, windows)
        sync(context)
        if (wanted || state.wanted || next.schedules.isNotEmpty()) report(context)
    }

    /** Android's "Do not disturb" access for AMBiFy: needed, and not given yet. */
    fun needsAccess(context: Context): Boolean =
        load(context).needsSilence(System.currentTimeMillis()) && !manager(context).isNotificationPolicyAccessGranted

    /** Who switched the silence on, for the request on the screen. */
    fun requestedBy(context: Context): String? = load(context).let {
        it.by ?: it.liveSchedules().firstOrNull()?.by ?: it.override?.by?.takeIf { _ -> it.override?.kind == OverrideKind.QUIET }
    }

    /** What the request is for: the school silence, a schedule (its name), or a parent's silence from the app. */
    fun requestedFor(context: Context): String = load(context).let {
        when {
            it.wanted -> "w czasie lekcji, według Twojego planu"
            it.liveSchedules().isNotEmpty() -> "według harmonogramu „${it.liveSchedules().first().name}”"
            else -> ""
        }
    }

    /** Whether the request is for the school silence (its own title on the screen). */
    fun requestedForSchool(context: Context): Boolean = load(context).wanted

    /** Schedules that can still silence the phone (switched on, not paused for good). */
    private fun SilenceState.liveSchedules() = schedules.filter { it.enabled && it.pausedUntil != SilenceSchedules.FOREVER }

    /** Something may silence this phone: the school, a schedule, a parent's silence. */
    private fun SilenceState.needsSilence(now: Long) = wanted || liveSchedules().isNotEmpty() || parentQuiet(now)

    /** The school windows and the schedules' periods around [now] (from yesterday, for a night that started then). */
    private fun SilenceState.periods(now: Long, days: Long = 1): List<SilencePeriod> {
        val zone = ZoneId.systemDefault()
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val school = windows.map { SilencePeriod("school@${it.date}", "Szkoła", it.from, it.to, true, by) }
        val scheduled = SilenceSchedules.periods(schedules, today.minusDays(1), today.plusDays(days)).map {
            val from = it.start.atZone(zone).toInstant().toEpochMilli()
            SilencePeriod("s:${it.schedule.id}@$from", it.schedule.name, from, it.end.atZone(zone).toInstant().toEpochMilli(), false, it.schedule.by)
        }
        return school + scheduled
    }

    /** The student switched this period off (before 0.7.12 only the school day, by its date). */
    private fun SilenceState.isOff(period: SilencePeriod) =
        period.key in offKeys || (period.school && offDate != null && period.key == "school@$offDate")

    /** The parent's silence is set and still running (whether or not the student switched it off). */
    private fun SilenceState.parentQuiet(now: Long): Boolean =
        override?.kind == OverrideKind.QUIET && override.until.let { it == null || now < it }

    /** Android's screen where the student allows AMBiFy "Do not disturb". */
    fun accessIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Brings the phone to what it should be now: quiet during today's school window (unless switched off today) and
     * during a parent's silence (unless the student switched it off); a parent's "sound back" ends the school silence
     * going on at that moment, for the rest of that day. Notices the student switching it off or on again (the phone
     * lets them and keeps a trace). Returns whether something changed.
     */
    fun sync(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val today = LocalDate.now().toString()
        var state = load(context).let { if (!it.active && it.quietDate == today) it.copy(active = true, quietDate = null) else it }
        val manager = manager(context)
        val allowed = manager.isNotificationPolicyAccessGranted
        val override = state.override
        val parentRunning = state.parentQuiet(now)
        val parentQuiet = parentRunning && state.overrideOffAt != override?.at
        // Now: the periods going on; the parent's "sound back" ends those that were going on when it was given.
        val running = state.periods(now).filter { now >= it.from && now < it.to }
            .filterNot { override?.kind == OverrideKind.LOUD && override.at >= it.from && override.at < it.to }
        val periods = running.filterNot { state.isOff(it) }
        val window = periods.maxByOrNull { it.to }
        val school = periods.isNotEmpty()
        val want = allowed && (parentQuiet || school)
        val loud = manager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
        var changed = false
        askForAccess(context, state, allowed, today)?.let { state = it }
        accessNeeded.value = state.needsSilence(now) && !allowed
        if (state.alarmsDate != today) state = planSchedules(context, state, now)
        when {
            state.active && want && loud -> {
                // The student switched "Do not disturb" off: allowed, noted, not again for this silence.
                state = switchedOff(context, state, if (parentQuiet) override?.until else window?.to, now, parentQuiet, periods)
                changed = true
            }
            want && !state.active -> {
                val ruleId = rule(context, manager, state.ruleId)
                state = state.copy(ruleId = ruleId, active = true)
                quiet(context, state, true, now, window)
                changed = true
            }
            !want && state.active -> {
                quiet(context, state, false, now)
                state = state.copy(active = false)
                changed = true
            }
            // Still quiet: the notification back if it went (an update of the app clears it).
            want -> quiet(context, state, true, now, window)
        }
        // Switched off by the student: note when they put "Do not disturb" back on, or off again.
        val offPeriods = running.filter { state.isOff(it) }
        val studentOff = offPeriods.isNotEmpty() || (parentRunning && state.overrideOffAt == override?.at)
        if (!state.active && studentOff) {
            val last = state.offs.lastOrNull()
            val loudNow = manager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
            val until = if (parentRunning) override?.until else offPeriods.maxOfOrNull { it.to }
            if (last != null && last.onAt == null && !loudNow) {
                state = state.copy(offs = state.offs.dropLast(1) + last.copy(onAt = now))
                changed = true
            } else if (last != null && last.onAt != null && loudNow) {
                state = state.copy(offs = state.offs + SilenceOff(now, until = until))
                changed = true
            }
        }
        // The parent's "sound back": once, a notification saying who.
        if (override?.kind == OverrideKind.LOUD && state.loudShownAt != override.at && now - override.at < 6 * 60 * 60 * 1000L) {
            val ended = state.periods(now).any { override.at >= it.from && override.at < it.to }
            soundBackNote(context, override, ended)
            state = state.copy(loudShownAt = override.at)
        }
        if (state.active || studentOff) {
            check(context, listOfNotNull(running.minOfOrNull { it.to }, override?.until.takeIf { parentRunning }).minOrNull(), now)
        }
        // Why it is quiet, for the parents: their own silence first, else the period ending last (a new reason is reported).
        val reason = if (state.active) {
            if (parentQuiet) state.copy(why = override?.by, whyUntil = override?.until) else state.copy(why = window?.name, whyUntil = window?.to)
        } else state.copy(why = null, whyUntil = null)
        if (reason.why != state.why || reason.whyUntil != state.whyUntil) changed = true
        state = reason
        save(context, state)
        return changed
    }

    /**
     * 0.7.11: asks the server what the parents set (after Google's "sync", at the start of the app) and follows it.
     * The end of a parent's silence gets its own alarm, so the sound comes back on time without a network.
     */
    suspend fun fetch(context: Context) {
        val api = pl.ambif.ambify.modules.push.Push.backgroundApi(context) ?: return
        val mine = runCatching { api.mySilence() }.getOrNull() ?: return
        var state = load(context)
        if (state.schedules != mine.schedules) {
            // New schedules: their alarms again (also when the community was not known yet: reports go anywhere).
            state = planSchedules(context, state.copy(schedules = mine.schedules), System.currentTimeMillis())
            save(context, state)
        }
        if (state.override != mine.override) {
            save(context, state.copy(override = mine.override))
            mine.override?.until?.takeIf { it > System.currentTimeMillis() }?.let { at ->
                val alarms = context.getSystemService(AlarmManager::class.java)
                if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, tick(context, at))
                else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, tick(context, at))
            }
        }
        sync(context)
        reportNow(context)
    }

    /** "Wyłącz ciszę" in the notification: the silence going on now ends (the school one for the rest of the day). */
    fun offToday(context: Context, now: Long = System.currentTimeMillis()) {
        val state = load(context)
        if (!state.active) return
        val override = state.override
        val periods = state.periods(now).filter { now >= it.from && now < it.to && !state.isOff(it) }
            .filterNot { override?.kind == OverrideKind.LOUD && override.at >= it.from && override.at < it.to }
        val parentQuiet = state.parentQuiet(now) && state.overrideOffAt != override?.at
        if (!parentQuiet && periods.isEmpty()) return
        save(context, switchedOff(context, state, if (parentQuiet) override?.until else periods.maxOf { it.to }, now, parentQuiet, periods))
    }

    /** Signing out: sound back, the rule and the alarms removed, everything forgotten. */
    fun stop(context: Context) {
        val state = load(context)
        runCatching { quiet(context, state, false, System.currentTimeMillis()) }
        state.ruleId?.let { id -> runCatching { manager(context).removeAutomaticZenRule(id) } }
        plan(context, state.windows, emptyList())
        val alarms = context.getSystemService(AlarmManager::class.java)
        state.scheduleAlarms.forEach { alarms.cancel(tick(context, it)) }
        manager(context).cancel(NOTE_ASK)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { clear() }
    }

    /** Whether this phone is quiet because of the school silence now. */
    internal fun isQuiet(context: Context): Boolean =
        load(context).active && manager(context).currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL

    /** Tells the server this phone's state (in the background; quietly gives up without a network). */
    fun report(context: Context, done: (() -> Unit)? = null) {
        val app = context.applicationContext
        scope.launch {
            try {
                reportNow(app)
            } finally {
                done?.invoke()
            }
        }
    }

    /** The report itself: consent, quiet now, the offs, and which parent's command this phone has applied. */
    suspend fun reportNow(context: Context) {
        val state = load(context)
        // The report is the account's, not a community's: with only schedules any community this phone knows will do.
        val community = state.communityId ?: TimetableCache.communities(context).firstOrNull()
            ?: if (state.schedules.isNotEmpty() || state.override != null) "" else return
        val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
        if (prefs.getString("refresh_token", null) == null) return
        val quiet = isQuiet(context)
        val report = SilenceReport(
            manager(context).isNotificationPolicyAccessGranted, quiet, state.offs, state.override?.at,
            why = state.why.takeIf { quiet }, until = state.whyUntil.takeIf { quiet },
        )
        runCatching { TimetableRefreshWorker.backgroundApi(prefs, community).reportSilence(report) }
    }

    // --- helpers ---

    private fun switchedOff(context: Context, state: SilenceState, until: Long?, now: Long, parent: Boolean, periods: List<SilencePeriod>): SilenceState {
        quiet(context, state, false, now)
        val weekAgo = now - 7L * 24 * 60 * 60 * 1000
        return state.copy(
            active = false,
            // Only the periods going on now: the school for the rest of the day, a schedule until its end.
            offKeys = (state.offKeys + periods.map { it.key }).takeLast(40),
            overrideOffAt = if (parent) state.override?.at else state.overrideOffAt,
            offs = state.offs.filter { it.offAt >= weekAgo } + SilenceOff(now, until = until),
        )
    }

    /** The parent gave the sound back: who, and whether it ended today's school silence. */
    private fun soundBackNote(context: Context, override: SilenceOverride, school: Boolean) {
        channel(context)
        val who = override.by.substringBefore(' ').ifBlank { "Rodzic" }
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$who włączył(a) dźwięk")
            .setContentText(if (school) "Cisza wyłączona do końca tego okresu." else "Telefon ma znowu dźwięk.")
            .setContentIntent(open(context))
            .setAutoCancel(true)
            .build()
        runCatching { manager(context).notify(NOTE_LOUD, note) }
    }

    /** Switches the silence on or off ([on]), with the notification that says so. */
    private fun quiet(context: Context, state: SilenceState, on: Boolean, now: Long, window: SilencePeriod? = null) {
        val manager = manager(context)
        val id = state.ruleId
        if (id != null && manager.isNotificationPolicyAccessGranted) {
            runCatching {
                manager.setAutomaticZenRuleState(id, Condition(CONDITION, "Szkoła", if (on) Condition.STATE_TRUE else Condition.STATE_FALSE))
            }
        }
        if (!on) {
            manager.cancel(NOTE_QUIET)
            return
        }
        manager.cancel(NOTE_LOUD)
        channel(context)
        fun clock(at: Long) = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(at), ZoneId.systemDefault()).toLocalTime()
            .let { "${it.hour}:%02d".format(it.minute) }
        val override = state.override
        val parent = state.parentQuiet(now) && state.overrideOffAt != override?.at
        val title: String
        val text: String
        when {
            parent && override != null -> {
                val who = override.by.substringBefore(' ').ifBlank { "Rodzic" }
                title = "$who wyciszył(a) telefon" + (override.until?.let { " do ${clock(it)}" } ?: "")
                text = "Wszystkie dźwięki wyłączone. " + (override.until?.let { "Dźwięk wróci sam o ${clock(it)}." } ?: "Do odwołania.")
            }
            window != null && window.school -> {
                title = "Cisza w szkole do ${clock(window.to)}"
                text = "Według planu lekcji. Wszystkie dźwięki wyłączone."
            }
            window != null -> {
                title = "${window.name} — cisza do ${clock(window.to)}"
                text = "Harmonogram ciszy (ustawia ${window.by?.substringBefore(' ')?.ifBlank { null } ?: "rodzic"}). Wszystkie dźwięki wyłączone."
            }
            else -> return
        }
        val off = PendingIntent.getBroadcast(
            context, NOTE_QUIET, Intent(context, SilenceReceiver::class.java).setAction(ACTION_OFF),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open(context))
            .addAction(0, if (parent || window?.school != true) "Wyłącz ciszę" else "Wyłącz ciszę na dziś", off)
            .build()
        runCatching { manager.notify(NOTE_QUIET, note) }
    }

    /** The phone's "Szkoła (AMBiFy)" mode: total silence; made once, kept between days. */
    private fun rule(context: Context, manager: NotificationManager, known: String?): String? {
        if (known != null && runCatching { manager.getAutomaticZenRule(known) }.getOrNull() != null) return known
        val rule = AutomaticZenRule(
            "Szkoła (AMBiFy)", null, ComponentName(context, MainActivity::class.java), CONDITION, null,
            NotificationManager.INTERRUPTION_FILTER_NONE, true,
        )
        return runCatching { manager.addAutomaticZenRule(rule) }.getOrNull()
    }

    /** Once a day, while the silence is on and Android does not let AMBiFy use it: a notification for the student. */
    private fun askForAccess(context: Context, state: SilenceState, allowed: Boolean, today: String): SilenceState? {
        val manager = manager(context)
        if (!state.needsSilence(System.currentTimeMillis()) || allowed) {
            manager.cancel(NOTE_ASK)
            return null
        }
        if (state.askedDate == today) return null
        channel(context)
        val allow = PendingIntent.getActivity(context, NOTE_ASK, accessIntent(), PendingIntent.FLAG_IMMUTABLE)
        val who = state.by?.substringBefore(' ')
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                when {
                    !state.wanted -> "${who ?: state.liveSchedules().firstOrNull()?.by?.substringBefore(' ') ?: state.override?.by?.substringBefore(' ') ?: "Rodzic"} chce wyciszać Twój telefon"
                    who != null -> "$who włączył(a) ciszę w szkole"
                    else -> "Rodzic włączył ciszę w szkole"
                },
            )
            .setContentText("Zezwól AMBiFy na „Nie przeszkadzać”, żeby telefon sam się ściszał.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Zezwól AMBiFy na „Nie przeszkadzać”, żeby telefon sam się ściszał w ustalonych godzinach."))
            .setContentIntent(open(context))
            .addAction(0, "Zezwól", allow)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTE_ASK, note) }
        return state.copy(askedDate = today)
    }

    /** The start and the end of each window, as alarms; the old ones cancelled. */
    private fun plan(context: Context, old: List<SilenceWindow>, windows: List<SilenceWindow>) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        old.forEach { window -> listOf(window.from, window.to).forEach { alarms.cancel(tick(context, it)) } }
        val now = System.currentTimeMillis()
        for (window in windows) for (at in listOf(window.from, window.to)) {
            if (at <= now) continue
            if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, tick(context, at))
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, tick(context, at))
        }
    }

    /**
     * 0.7.12: the start and the end of each schedule period in the next 8 days, as alarms (the old ones cancelled).
     * Every day's first [sync] sets them again, and the schedules' own alarms run [sync], so the chain never ends.
     */
    private fun planSchedules(context: Context, state: SilenceState, now: Long): SilenceState {
        val alarms = context.getSystemService(AlarmManager::class.java)
        state.scheduleAlarms.forEach { alarms.cancel(tick(context, it)) }
        val times = state.periods(now, days = 8).filter { !it.school }.flatMap { listOf(it.from, it.to) }.filter { it > now }.distinct().sorted().take(60)
        for (at in times) {
            if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, tick(context, at))
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, tick(context, at))
        }
        return state.copy(scheduleAlarms = times, alarmsDate = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString())
    }

    /** While a window lasts: a look in [CHECK_MILLIS] (never past the end; the end has its own alarm). */
    private fun check(context: Context, end: Long?, now: Long) {
        val at = now + CHECK_MILLIS
        if (end != null && at >= end) return
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, tick(context, CHECK_SLOT))
    }

    private const val CHECK_SLOT = 0L

    private fun tick(context: Context, at: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context, (at / 1000).toInt() xor 0x51E7,
            Intent(context, SilenceReceiver::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun open(context: Context): PendingIntent =
        PendingIntent.getActivity(context, NOTE_ASK + 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun channel(context: Context) {
        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL, "Cisza w szkole", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            },
        )
    }

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    internal fun load(context: Context): SilenceState =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.let { runCatching { json.decodeFromString<SilenceState>(it) }.getOrNull() } ?: SilenceState()

    private fun save(context: Context, state: SilenceState) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, json.encodeToString(state)) }
    }
}

/** The start or end of a school day, a check while quiet, "Wyłącz ciszę na dziś". */
class SilenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        when (intent.action) {
            SilenceScheduler.ACTION_OFF -> {
                SilenceScheduler.offToday(context)
                SilenceScheduler.report(context) { pending.finish() }
            }
            else -> if (SilenceScheduler.sync(context)) SilenceScheduler.report(context) { pending.finish() } else pending.finish()
        }
    }
}

/** Android tells AMBiFy that "Do not disturb" access was given or taken: the silence as the plan says, and a report. */
class SilenceAccessReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != NotificationManager.ACTION_NOTIFICATION_POLICY_ACCESS_GRANTED_CHANGED) return
        val pending = goAsync()
        SilenceScheduler.sync(context)
        SilenceScheduler.report(context) { pending.finish() }
    }
}
