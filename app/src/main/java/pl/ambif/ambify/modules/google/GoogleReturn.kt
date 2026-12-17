package pl.ambif.ambify.modules.google

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.ambif.ambify.MainActivity

/**
 * 0.8.3 Kalendarz Google grupy: signing in to Google happens in a browser tab; the server then sends the browser to
 * `<scheme>://google?auth=<id>&result=ok|cancelled|scopes|error` (scheme "ambify", TEST "ambifytest"). This holds the
 * last answer for the open screen.
 */
object GoogleReturn {
    data class Answer(val authId: String, val result: String)

    private val answer = MutableStateFlow<Answer?>(null)
    val latest: StateFlow<Answer?> = answer

    fun take(authId: String): Answer? = answer.value?.takeIf { it.authId == authId }?.also { answer.value = null }

    internal fun put(value: Answer) {
        answer.value = value
    }

    /**
     * Opens [url] in a browser tab over AMBiFy (Custom Tab, when the browser can; otherwise the browser itself).
     * Without a library: the session extra is what turns a plain view into a Custom Tab.
     */
    fun open(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        intent.putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
        intent.putExtra("android.support.customtabs.extra.SHARE_STATE", 2)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

/**
 * Takes the return address from the browser, keeps the answer in [GoogleReturn] and brings the open AMBiFy back to
 * the front (the browser tab above it is closed), without starting a second copy of it.
 */
class GoogleReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val data = intent?.data
        val auth = data?.getQueryParameter("auth")
        if (data?.host == pl.ambif.ambify.shared.GoogleCalendar.RETURN_HOST && !auth.isNullOrBlank()) {
            GoogleReturn.put(GoogleReturn.Answer(auth, data.getQueryParameter("result") ?: "error"))
        }
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
