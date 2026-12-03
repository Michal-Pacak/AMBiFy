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

/** One school day's silence on this phone, epoch millis. */
@Serializable
internal data class SilenceWindow(val date: String, val from: Long, val to: Long)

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
    /** The day this phone went quiet, and the day the student switched the silence off (then not again that day). */
    val quietDate: String? = null,
    val offDate: String? = null,
    /** The last 7 days' offs, sent with every report. */
    val offs: List<SilenceOff> = emptyList(),
    /** The day the request to allow "Do not disturb" was last shown as a notification. */
    val askedDate: String? = null,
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
        val next = state.copy(wanted = wanted, by = by, communityId = community ?: state.communityId, windows = windows)
        save(context, next)
        plan(context, state.windows, windows)
        sync(context)
        if (wanted || state.wanted) report(context)
    }

    /** Android's "Do not disturb" access for AMBiFy: needed, and not given yet. */
    fun needsAccess(context: Context): Boolean =
        load(context).wanted && !manager(context).isNotificationPolicyAccessGranted

    /** Who switched the silence on, for the request on the screen. */
    fun requestedBy(context: Context): String? = load(context).by

    /** Android's screen where the student allows AMBiFy "Do not disturb". */
    fun accessIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Brings the phone to what the plan says now: quiet during today's window (unless switched off today), loud
     * outside it; notices the student switching it off or on again. Returns whether something changed.
     */
    fun sync(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        var state = load(context)
        val manager = manager(context)
        val allowed = manager.isNotificationPolicyAccessGranted
        val today = LocalDate.now().toString()
        val window = state.windows.firstOrNull { now >= it.from && now < it.to }
        var changed = false
        askForAccess(context, state, allowed, today)?.let { state = it }
        accessNeeded.value = state.wanted && !allowed
        when {
            window == null || !allowed -> if (state.quietDate != null) {
                // The day's lessons are over (or the silence was switched off): sound back.
                quiet(context, state, false)
                state = state.copy(quietDate = null)
                changed = true
            }
            state.offDate == today -> {
                // Switched off by the student: note when they put "Do not disturb" back on.
                val last = state.offs.lastOrNull()
                val loud = manager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
                if (last != null && last.onAt == null && !loud) {
                    state = state.copy(offs = state.offs.dropLast(1) + last.copy(onAt = now))
                    changed = true
                } else if (last != null && last.onAt != null && loud) {
                    // Off again after putting it back on: one more entry.
                    state = state.copy(offs = state.offs + SilenceOff(now, until = window.to))
                    changed = true
                }
                check(context, window, now)
            }
            state.quietDate == today -> {
                if (manager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                    // The student switched "Do not disturb" off: the phone lets them, until the end of the day.
                    state = switchedOff(context, state, window, now)
                    changed = true
                } else {
                    // Still quiet: the notification back if it went (an update of the app clears it).
                    quiet(context, state, true, window)
                }
                check(context, window, now)
            }
            else -> {
                val ruleId = rule(context, manager, state.ruleId)
                state = state.copy(ruleId = ruleId, quietDate = today)
                quiet(context, state, true, window)
                check(context, window, now)
                changed = true
            }
        }
        save(context, state)
        return changed
    }

    /** "Wyłącz ciszę na dziś" in the notification. */
    fun offToday(context: Context, now: Long = System.currentTimeMillis()) {
        val state = load(context)
        val window = state.windows.firstOrNull { now >= it.from && now < it.to } ?: return
        if (state.offDate == LocalDate.now().toString()) return
        save(context, switchedOff(context, state, window, now))
    }

    /** Signing out: sound back, the rule and the alarms removed, everything forgotten. */
    fun stop(context: Context) {
        val state = load(context)
        runCatching { quiet(context, state, false) }
        state.ruleId?.let { id -> runCatching { manager(context).removeAutomaticZenRule(id) } }
        plan(context, state.windows, emptyList())
        manager(context).cancel(NOTE_ASK)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { clear() }
    }

    /** Whether this phone is quiet because of the school silence now. */
    internal fun isQuiet(context: Context): Boolean {
        val state = load(context)
        val today = LocalDate.now().toString()
        return state.quietDate == today && state.offDate != today &&
            manager(context).currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    }

    /** Tells the server this phone's state (in the background; quietly gives up without a network). */
    fun report(context: Context, done: (() -> Unit)? = null) {
        val app = context.applicationContext
        scope.launch {
            try {
                val state = load(app)
                val community = state.communityId ?: return@launch
                val prefs = app.getSharedPreferences("session", Context.MODE_PRIVATE)
                if (prefs.getString("refresh_token", null) == null) return@launch
                val report = SilenceReport(manager(app).isNotificationPolicyAccessGranted, isQuiet(app), state.offs)
                runCatching { TimetableRefreshWorker.backgroundApi(prefs, community).reportSilence(report) }
            } finally {
                done?.invoke()
            }
        }
    }

    // --- helpers ---

    private fun switchedOff(context: Context, state: SilenceState, window: SilenceWindow, now: Long): SilenceState {
        quiet(context, state, false)
        val weekAgo = now - 7L * 24 * 60 * 60 * 1000
        return state.copy(
            offDate = LocalDate.now().toString(),
            offs = state.offs.filter { it.offAt >= weekAgo } + SilenceOff(now, until = window.to),
        )
    }

    /** Switches the silence on or off ([on]), with the notification that says so. */
    private fun quiet(context: Context, state: SilenceState, on: Boolean, window: SilenceWindow? = null) {
        val manager = manager(context)
        val id = state.ruleId
        if (id != null && manager.isNotificationPolicyAccessGranted) {
            runCatching {
                manager.setAutomaticZenRuleState(id, Condition(CONDITION, "Szkoła", if (on) Condition.STATE_TRUE else Condition.STATE_FALSE))
            }
        }
        if (!on || window == null) {
            manager.cancel(NOTE_QUIET)
            return
        }
        channel(context)
        val until = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(window.to), ZoneId.systemDefault()).toLocalTime()
        val off = PendingIntent.getBroadcast(
            context, NOTE_QUIET, Intent(context, SilenceReceiver::class.java).setAction(ACTION_OFF),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Cisza w szkole do ${until.hour}:%02d".format(until.minute))
            .setContentText("Według planu lekcji. Wszystkie dźwięki wyłączone.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open(context))
            .addAction(0, "Wyłącz ciszę na dziś", off)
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
        if (!state.wanted || allowed) {
            manager.cancel(NOTE_ASK)
            return null
        }
        if (state.askedDate == today) return null
        channel(context)
        val allow = PendingIntent.getActivity(context, NOTE_ASK, accessIntent(), PendingIntent.FLAG_IMMUTABLE)
        val who = state.by?.substringBefore(' ')
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (who != null) "$who włączył(a) ciszę w szkole" else "Rodzic włączył ciszę w szkole")
            .setContentText("Zezwól AMBiFy na „Nie przeszkadzać”, żeby telefon sam się ściszał na lekcjach.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Zezwól AMBiFy na „Nie przeszkadzać”, żeby telefon sam się ściszał na lekcjach."))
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

    /** While a window lasts: a look in [CHECK_MILLIS] (never past the end; the end has its own alarm). */
    private fun check(context: Context, window: SilenceWindow, now: Long) {
        val at = now + CHECK_MILLIS
        if (at >= window.to) return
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
