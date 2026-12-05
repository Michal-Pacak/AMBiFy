package pl.ambif.ambify.features.calendar.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import pl.ambif.ambify.MainActivity
import pl.ambif.ambify.R
import pl.ambif.ambify.core.network.ServerApi
import pl.ambif.ambify.core.network.TokenStore
import pl.ambif.ambify.features.lists.data.SyncStatus

/**
 * The Calendar in the background (like Lists): changes made offline go out as soon as the phone has a network, also
 * with the app closed, and every ~15 minutes the copies are refreshed (widgets read them). A change the server refused
 * is told with a notification, since the phone already showed it.
 */
class CalendarSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val api = backgroundApi(applicationContext) ?: return Result.success()
        var offline = false
        for (communityId in CalendarRepository.communities(applicationContext)) {
            val repo = CalendarRepository.of(applicationContext, api, communityId)
            val notices = repo.sync()
            if (repo.status.value is SyncStatus.Offline) offline = true
            notices.filter { it.kind == CalendarNotice.Kind.REFUSED }.forEach { notify(applicationContext, it) }
        }
        return if (offline) Result.retry() else Result.success()
    }

    companion object {
        private const val PERIODIC = "calendar-sync-periodic"
        private const val NOW = "calendar-sync-now"
        private const val CHANNEL = "calendar"

        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Every 15 minutes with a network. KEEP: calling it again does not move the planned time. */
        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<CalendarSyncWorker>(15, TimeUnit.MINUTES).setConstraints(network).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** Once, as soon as there is a network: changes are waiting. */
        fun syncWhenOnline(context: Context) {
            val request = OneTimeWorkRequestBuilder<CalendarSyncWorker>().setConstraints(network).build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
            WorkManager.getInstance(context).cancelUniqueWork(NOW)
        }

        private fun notify(context: Context, notice: CalendarNotice) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) return
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Kalendarz", NotificationManager.IMPORTANCE_DEFAULT))
            val id = (notice.eventId ?: notice.title + notice.text).hashCode()
            val open = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(notice.title)
                .setContentText(notice.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(notice.text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            manager.notify(id, notification)
        }

        /** Signed in with the app's saved tokens (the keys of AppSession); null when signed out. */
        private fun backgroundApi(context: Context): ServerApi? {
            val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
            if (prefs.getString("refresh_token", null) == null) return null
            val store = object : TokenStore {
                override var accessToken: String?
                    get() = prefs.getString("access_token", null)
                    set(value) { prefs.edit(commit = true) { putString("access_token", value) } }
                override var refreshToken: String?
                    get() = prefs.getString("refresh_token", null)
                    set(value) { prefs.edit(commit = true) { putString("refresh_token", value) } }

                override fun onSessionExpired() {}
            }
            return ServerApi(tokens = store, community = { prefs.getString("community", null) })
        }
    }
}
