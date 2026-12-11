package pl.ambif.ambify.features.timetable

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.launch
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.core.session.SessionState
import pl.ambif.ambify.features.reports.LocalAppBubbles
import pl.ambif.ambify.modules.timetable.TimetableCache
import pl.ambif.ambify.shared.Member
import pl.ambif.ambify.shared.Recurrences
import pl.ambif.ambify.shared.TimetableWeek
import pl.ambif.ambify.ui.components.FullScreenMessage
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.theme.Luxury

/**
 * B-053: the form of an extra activity as a screen of its own, opened from the Calendar. It does not switch the module
 * to the Plan lekcji: "<", [Anuluj] and [Zapisz] come back to the Calendar, the module bar stays on it. Independent of
 * where the Plan lekcji lives (later in the module Szkoła).
 */
@Composable
fun ExtraActivityRoute(activityId: String, onClose: () -> Unit) {
    val session = LocalAppSession.current
    val api = session.api
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bubbles = LocalAppBubbles.current
    val me = (session.state.collectAsState().value as? SessionState.SignedIn)?.me ?: return
    var week by remember { mutableStateOf<TimetableWeek?>(null) }
    var members by remember { mutableStateOf<List<Member>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(activityId) {
        val monday = Recurrences.mondayOf(LocalDate.now()).toString()
        val communityId = me.communityId.orEmpty()
        week = runCatching { api.timetable(monday) }.getOrNull() ?: TimetableCache.load(context, communityId, monday)?.week
        failed = week == null
        members = runCatching { api.family().members }.getOrDefault(emptyList())
    }

    val current = week
    val activity = current?.activities?.firstOrNull { it.id == activityId }
    when {
        current != null && activity != null -> ExtraFormScreen(
            me = me,
            students = current.students,
            members = members,
            activity = activity,
            preselected = activity.studentId,
            onBack = onClose,
            onSaved = { message ->
                bubbles?.show(MessageKind.SUCCESS, message)
                scope.launch { session.refreshReminders() }
                onClose()
            },
        )
        failed || current != null -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            FullScreenMessage(
                MessageKind.ERROR,
                if (failed) "Bez połączenia z serwerem" else "Nie ma już tych zajęć",
                if (failed) "Tych zajęć nie ma w kopii na telefonie. Spróbuj, gdy wróci sieć." else "Ktoś je usunął albo zmienił. Wróć do Kalendarza.",
                action = "Wróć",
                onAction = onClose,
            )
        }
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Luxury.GoldText) }
    }
}
