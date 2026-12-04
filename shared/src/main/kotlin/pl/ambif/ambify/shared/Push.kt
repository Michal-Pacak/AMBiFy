package pl.ambif.ambify.shared

import kotlinx.serialization.Serializable

/**
 * 0.7.11: Google's push channel (Firebase Cloud Messaging). The server cannot reach a phone by itself; through FCM it
 * sends an empty "sync" message, and the phone then asks the server what to do — no data goes through Google.
 */
object PushPaths {
    /** PUT [PushToken]: this signed-in phone's FCM address (sent at start and whenever Google changes it). */
    const val TOKEN = "/push/token"
}

@Serializable
data class PushToken(val token: String)
