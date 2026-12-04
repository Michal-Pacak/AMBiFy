package pl.ambif.ambify.modules.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import pl.ambif.ambify.BuildConfig
import pl.ambif.ambify.core.network.ServerApi
import pl.ambif.ambify.modules.timetable.SilenceScheduler
import pl.ambif.ambify.modules.timetable.TimetableCache
import pl.ambif.ambify.modules.timetable.TimetableRefreshWorker
import pl.ambif.ambify.shared.PushToken

/**
 * 0.7.11: Google's push channel (Firebase Cloud Messaging), started by hand from the keys Gradle took out of
 * google-services.json (no Google plugin). The server sends only an empty "sync"; the phone then asks the server what
 * to do. Built without the keys (no file): no push, everything else works and the phone asks by itself.
 */
object Push {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val PREFS = "push"
    private const val KEY_SENT = "sent"

    val available: Boolean get() = BuildConfig.FCM_APP_ID.isNotEmpty()

    /** Starts Firebase once per process (the app, or the push service when Android starts it for a message). */
    fun init(context: Context): Boolean {
        if (!available) return false
        if (FirebaseApp.getApps(context).isEmpty()) {
            runCatching {
                FirebaseApp.initializeApp(
                    context.applicationContext,
                    FirebaseOptions.Builder()
                        .setApplicationId(BuildConfig.FCM_APP_ID)
                        .setApiKey(BuildConfig.FCM_API_KEY)
                        .setProjectId(BuildConfig.FCM_PROJECT)
                        .setGcmSenderId(BuildConfig.FCM_SENDER)
                        .build(),
                )
            }.onFailure { return false }
        }
        return true
    }

    /** At every start while signed in: this phone's FCM address to the server (it may change any time). */
    fun register(context: Context, api: ServerApi) {
        if (!init(context)) return
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                scope.launch { send(context, api, token) }
            }
        }
    }

    internal suspend fun send(context: Context, api: ServerApi, token: String) {
        runCatching { api.savePushToken(PushToken(token)) }
            .onSuccess { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SENT, token).apply() }
    }

    /** A server for work without the app open: the session's tokens, any community this phone knows. */
    internal fun backgroundApi(context: Context): ServerApi? {
        val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
        if (prefs.getString("refresh_token", null) == null) return null
        val community = SilenceScheduler.load(context).communityId ?: TimetableCache.communities(context).firstOrNull() ?: ""
        return TimetableRefreshWorker.backgroundApi(prefs, community)
    }
}

/** Google delivers here: a new address for this phone, or the server's "sync" (a parent's command is waiting). */
class AmbifyMessagingService : FirebaseMessagingService() {
    override fun onCreate() {
        super.onCreate()
        Push.init(this)
    }

    override fun onNewToken(token: String) {
        val api = Push.backgroundApi(this) ?: return
        runBlocking { Push.send(this@AmbifyMessagingService, api, token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["t"] != "sync") return
        // A high-priority message gives the app a few seconds: fetch the parents' setting, apply it, report it.
        runBlocking { withTimeoutOrNull(15_000) { SilenceScheduler.fetch(applicationContext) } }
    }
}
