package pl.ambif.ambify.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch
import pl.ambif.ambify.core.network.ServerError
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.core.session.SessionState
import pl.ambif.ambify.core.words.G
import pl.ambif.ambify.features.account.AccountCard
import pl.ambif.ambify.features.account.ScreenTitle
import pl.ambif.ambify.features.lists.plural
import pl.ambif.ambify.modules.google.GoogleReturn
import pl.ambif.ambify.shared.GoogleCalendars
import pl.ambif.ambify.shared.GoogleProblem
import pl.ambif.ambify.shared.GoogleState
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.ButtonRole
import pl.ambif.ambify.ui.components.FieldError
import pl.ambif.ambify.ui.components.MessageBar
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.components.RichText
import pl.ambif.ambify.ui.icons.AppIcons
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryAlertDialog
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

/** The steps of plansza 17: 2 the Google account, 3 the calendar, 4 the state (also "not connected" for the others). */
private enum class GoogleStep { STATE, ACCOUNT, CALENDARS }

/** "+ Utwórz nowy kalendarz w Google" in the list of calendars. */
private const val NEW = "+new"

/**
 * 0.8.3, plansza 17 (ekrany 2–4): Kalendarz Google grupy. The group's calendar kept 1:1 with one Google calendar.
 * People with "Kalendarz Google grupy" connect, change and disconnect it; the others see only the state.
 * Signing in to Google goes through a browser tab and the server ([GoogleReturn]); back in AMBiFy the screen asks
 * the server for the account's calendars.
 */
@Composable
fun GoogleCalendarScreen(communityId: String, onBack: () -> Unit) {
    val session = LocalAppSession.current
    val context = LocalContext.current
    val api = remember(communityId) { session.api.forCommunity(communityId) }
    val scope = rememberCoroutineScope()
    val bubbles = pl.ambif.ambify.features.reports.LocalAppBubbles.current
    val signedIn by session.state.collectAsState()
    val me = (signedIn as? SessionState.SignedIn)?.me ?: return
    val community = me.communities.firstOrNull { it.id == communityId }
    val groupName = community?.name.orEmpty()

    var state by remember { mutableStateOf<GoogleState?>(null) }
    var step by rememberSaveable { mutableStateOf(GoogleStep.STATE) }
    // The sign-in in progress (kept when Android recreates the screen while the browser is open).
    var authId by rememberSaveable { mutableStateOf<String?>(null) }
    var useMine by rememberSaveable { mutableStateOf(true) }
    var calendars by remember { mutableStateOf<GoogleCalendars?>(null) }
    // The finished sign-in the calendars came with; [Połącz] uses it.
    var calendarsAuth by rememberSaveable { mutableStateOf<String?>(null) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf(false) }
    // Michał 17.12: the new calendar's name is suggested (the group's), not imposed.
    var newName by rememberSaveable(groupName) { mutableStateOf(groupName) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<Pair<MessageKind, String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }

    fun fail(e: ServerError) {
        problem = (if (e.code == "network") MessageKind.STATUS else MessageKind.ERROR) to e.message
    }

    fun act(block: suspend () -> Unit) {
        if (busy) return
        scope.launch {
            busy = true
            try {
                problem = null
                block()
            } catch (e: ServerError) {
                fail(e)
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(communityId) {
        try {
            val answer = api.googleState()
            state = answer
            if (step == GoogleStep.STATE && !answer.connected && answer.canManage) step = GoogleStep.ACCOUNT
        } catch (e: ServerError) {
            fail(e)
        }
    }

    // Back from the browser: the calendars of the account, or why not (the server's words).
    fun checkSignIn() {
        val id = authId ?: return
        scope.launch {
            try {
                val answer = api.googleCalendars(id)
                calendars = answer
                calendarsAuth = id
                chosen = null
                missing = false
                problem = null
                step = GoogleStep.CALENDARS
                authId = null
            } catch (e: ServerError) {
                when (e.code) {
                    // Still signing in (the browser tab was closed by hand): nothing to say yet.
                    "waiting" -> Unit
                    else -> {
                        authId = null
                        problem = (if (e.code == "cancelled") MessageKind.INFO else MessageKind.WARNING) to e.message
                    }
                }
            }
        }
    }
    val returned by GoogleReturn.latest.collectAsState()
    LaunchedEffect(returned) {
        val id = authId ?: return@LaunchedEffect
        if (GoogleReturn.take(id) != null) checkSignIn()
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) checkSignIn()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun signIn() = act {
        val start = api.googleStart(if (useMine) me.email else null)
        authId = start.authId
        GoogleReturn.open(context, start.url)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenTitle("Kalendarz Google ${G.gen}", groupName, onBack, help = pl.ambif.ambify.ui.help.Help.GOOGLE_CALENDAR)
        problem?.let { (kind, text) -> MessageBar(kind, text, onClose = { problem = null }) }
        val current = state ?: return@Column

        when (step) {
            // Android dropped the list (the app was closed meanwhile): sign in again.
            GoogleStep.ACCOUNT, GoogleStep.CALENDARS -> if (step == GoogleStep.ACCOUNT || calendars == null) AccountStep(
                email = me.email,
                useMine = useMine,
                connected = current.connected,
                busy = busy,
                onPick = { useMine = it },
                onCancel = { step = GoogleStep.STATE },
                onNext = { signIn() },
            ) else calendars?.let { list ->
                CalendarsStep(
                    list = list,
                    groupName = groupName,
                    chosen = chosen,
                    missing = missing,
                    busy = busy,
                    newName = newName,
                    nameError = nameError,
                    onName = { newName = it; nameError = null },
                    onPick = { chosen = it; missing = false },
                    onAccount = { step = GoogleStep.ACCOUNT },
                    onCancel = { step = if (current.connected) GoogleStep.STATE else GoogleStep.ACCOUNT },
                    onConnect = {
                        val pick = chosen
                        if (pick == null) {
                            missing = true
                            return@CalendarsStep
                        }
                        val auth = list.account
                        val name = newName.trim()
                        if (pick == NEW && name.isEmpty()) {
                            nameError = "Wpisz nazwę kalendarza."
                            return@CalendarsStep
                        }
                        if (pick == NEW && name.length > pl.ambif.ambify.shared.GoogleConnectRequest.NAME_MAX) {
                            nameError = "Nazwa może mieć najwyżej ${pl.ambif.ambify.shared.GoogleConnectRequest.NAME_MAX} znaków."
                            return@CalendarsStep
                        }
                        act {
                            val id = calendarsAuth ?: return@act
                            state = api.googleConnect(id, pick.takeIf { it != NEW }, create = pick == NEW, name = name.takeIf { pick == NEW })
                            step = GoogleStep.STATE
                            bubbles?.show(MessageKind.SUCCESS, "Połączono", "Kalendarz ${G.gen} trafi do Google konta $auth.")
                        }
                    },
                )
            }
            GoogleStep.STATE -> StateStep(
                state = current,
                busy = busy,
                onChange = { step = GoogleStep.ACCOUNT },
                onSync = {
                    act {
                        state = api.googleSyncNow()
                        bubbles?.show(MessageKind.SUCCESS, "Zsynchronizowano", "Kalendarz ${G.gen} i Google są takie same.")
                    }
                },
                onDisconnect = { confirmDisconnect = true },
            )
        }
    }

    if (confirmDisconnect) LuxuryAlertDialog(
        onDismissRequest = { confirmDisconnect = false },
        title = { Text("Odłączyć kalendarz Google?") },
        text = { Text("Kopia w Google zostanie, ale przestanie się zmieniać. W AMBiFy nic nie zniknie.") },
        confirmButton = {
            AppButton("Odłącz", ButtonRole.DANGER, Modifier.fillMaxWidth()) {
                confirmDisconnect = false
                act {
                    state = api.googleDisconnect()
                    bubbles?.show(MessageKind.SUCCESS, "Odłączono", "Kalendarz ${G.gen} jest teraz tylko w AMBiFy.")
                    step = GoogleStep.ACCOUNT
                }
            }
        },
        dismissButton = { AppButton("Anuluj", ButtonRole.NORMAL, Modifier.fillMaxWidth()) { confirmDisconnect = false } },
    )
}

/** Ekran 2: which Google account — mine from AMBiFy (suggested to Google) or another one, chosen there. */
@Composable
private fun AccountStep(
    email: String,
    useMine: Boolean,
    connected: Boolean,
    busy: Boolean,
    onPick: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onNext: () -> Unit,
) {
    var howTo by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!connected) LuxurySectionTitle("NIE POŁĄCZONY")
        RichText("Kalendarz ${G.gen} w Google: każde wydarzenie 1:1, w obie strony.", color = Luxury.Text, fontSize = 15.sp)
        RichText("Żeby dodać kalendarz, zaloguj się do konta Google, na którym on jest. Potem wybierzesz kalendarz z tego konta.", color = Luxury.TextMuted, fontSize = 14.sp)
    }
    AccountCard("Konto Google") {
        ChoiceRow(email, "Twój e-mail w AMBiFy", selected = useMine) { onPick(true) }
        LuxuryDivider()
        ChoiceRow("Inne konto", "wybierzesz je przy logowaniu w Google", selected = !useMine) { onPick(false) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (connected) AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onCancel)
        AppButton("Dalej", ButtonRole.MAIN, Modifier.weight(1f), busy = busy, onClick = onNext)
    }
    // Plansza 17, ekran 2: under the buttons, folded.
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { howTo = !howTo }.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Jak założyć kalendarz dla ${G.gen} w Google?", color = Luxury.GoldLink, fontSize = 14.sp)
        if (howTo) {
            RichText(
                "Nie musisz niczego zakładać wcześniej. Po zalogowaniu stuknij [[+ Utwórz nowy kalendarz w Google]] — AMBiFy założy na tym koncie osobny kalendarz. Podpowiemy nazwę ${G.gen}, możesz wpisać inną. Możesz też wybrać kalendarz, który już tam jest.",
                color = Luxury.TextMuted, fontSize = 13.sp,
            )
            RichText(
                "Innym osobom udostępnisz go w Kalendarzu Google na komputerze: przy kalendarzu „Ustawienia i udostępnianie”.",
                color = Luxury.TextMuted, fontSize = 13.sp,
            )
        }
    }
}

/** Ekran 3: the calendars of the account, "+ Utwórz nowy", the warning and what will go where. */
@Composable
private fun CalendarsStep(
    list: GoogleCalendars,
    groupName: String,
    chosen: String?,
    missing: Boolean,
    newName: String,
    nameError: String?,
    onName: (String) -> Unit,
    busy: Boolean,
    onPick: (String) -> Unit,
    onAccount: () -> Unit,
    onCancel: () -> Unit,
    onConnect: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Konto: ${list.account} · ", color = Luxury.TextMuted, fontSize = 14.sp, modifier = Modifier.weight(1f, fill = false))
        Text("zmień", color = Luxury.GoldLink, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onAccount).padding(4.dp))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            if (missing) Modifier.border(1.5.dp, MessageKind.ERROR.color, RoundedCornerShape(18.dp)) else Modifier,
        ) {
            AccountCard("Który kalendarz") {
                list.calendars.forEach { c ->
                    val detail = c.takenBy?.let { "kalendarz ${G.ALL.gen} „$it”" }
                        ?: ((if (c.primary) "główny kalendarz konta" else "dodatkowy") + " · ${c.events} ${plural(c.events, "wydarzenie", "wydarzenia", "wydarzeń")}")
                    ChoiceRow(c.name, detail, selected = chosen == c.id, enabled = c.takenBy == null) { onPick(c.id) }
                    LuxuryDivider()
                }
                ChoiceRow("+ Utwórz nowy kalendarz w Google", if (chosen == NEW) null else "nazwę wpiszesz za chwilę", selected = chosen == NEW, gold = true) { onPick(NEW) }
                if (chosen == NEW) Column(Modifier.padding(start = 34.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Nazwa kalendarza", color = Luxury.GoldText, fontSize = 13.sp)
                    androidx.compose.material3.OutlinedTextField(
                        value = newName,
                        onValueChange = onName,
                        singleLine = true,
                        isError = nameError != null,
                        placeholder = { Text(groupName, color = Luxury.Quiet) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Luxury.GoldButton,
                            unfocusedBorderColor = if (nameError != null) Luxury.Error else Luxury.GoldLink,
                        ),
                    )
                    nameError?.let { FieldError(it) } ?: Text("Podpowiadamy nazwę ${G.gen} — możesz wpisać inną.", color = Luxury.TextMuted, fontSize = 12.sp)
                }
            }
        }
        if (missing) FieldError("Wybierz kalendarz.")
    }
    MessageBar(
        MessageKind.WARNING, "Kalendarz ${G.gen} nie powinien być Twoim osobistym",
        "Zobaczą go wszyscy, którzy mają do niego dostęp w Google.",
    )
    val pick = list.calendars.firstOrNull { it.id == chosen }
    val ours = "${list.groupEvents} ${plural(list.groupEvents, "wydarzenie", "wydarzenia", "wydarzeń")} ${G.gen}"
    when {
        pick != null && pick.events > 0 -> MessageBar(
            MessageKind.INFO,
            "${pick.events} ${plural(pick.events, "wydarzenie", "wydarzenia", "wydarzeń")} z „${pick.name}” trafi do ${G.gen} jako „dla wszystkich”, a $ours — do tego kalendarza.",
            "To samo wydarzenie w obu miejscach (ten sam tytuł i czas) połączymy w jedno.",
        )
        chosen != null -> MessageBar(MessageKind.INFO, "${ours.replaceFirstChar { it.uppercase() }} trafi do tego kalendarza.")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppButton("Anuluj", ButtonRole.NORMAL, Modifier.weight(1f), onClick = onCancel)
        AppButton("Połącz", ButtonRole.MAIN, Modifier.weight(1f), busy = busy, onClick = onConnect)
    }
}

/** Ekran 4: the connection, for everyone; the buttons only with "Kalendarz Google grupy". */
@Composable
private fun StateStep(state: GoogleState, busy: Boolean, onChange: () -> Unit, onSync: () -> Unit, onDisconnect: () -> Unit) {
    if (!state.connected) {
        AccountCard("Nie połączony") {
            RichText(
                "Kalendarz ${G.gen} jest tylko w AMBiFy. Połączyć go z Kalendarzem Google może osoba z uprawnieniem „Kalendarz Google ${G.gen}”.",
                color = Luxury.TextMuted, fontSize = 14.sp,
            )
        }
        return
    }
    when (state.problem) {
        GoogleProblem.EXPIRED -> MessageBar(
            MessageKind.WARNING, "Połączenie z Google wygasło",
            "Google nie przyjmuje już logowania, więc kalendarze się nie zmieniają. Połącz jeszcze raz.",
            action = if (state.canManage) "Połącz" else null, onAction = onChange,
        )
        GoogleProblem.CALENDAR_GONE -> MessageBar(
            MessageKind.WARNING, "Nie ma już tego kalendarza w Google",
            "Usunięto go albo konto nie może go już zmieniać. Wybierz inny kalendarz.",
            action = if (state.canManage) "Wybierz" else null, onAction = onChange,
        )
        null -> Unit
    }
    AccountCard(if (state.problem == null) "Połączony" else "Wstrzymany") {
        InfoRow("Konto", state.account.orEmpty(), oneLine = true)
        LuxuryDivider()
        InfoRow("Kalendarz", state.calendarName.orEmpty())
        LuxuryDivider()
        InfoRow("Połączył(a)", listOfNotNull(state.connectedByName, state.connectedAt?.let { day(it) }).joinToString(" · "))
        LuxuryDivider()
        InfoRow(
            "Synchronizacja",
            (state.lastSyncAt?.let { ago(it) } ?: "w toku") + " · ${state.events} ${plural(state.events, "wydarzenie", "wydarzenia", "wydarzeń")}",
        )
    }
    if (state.canManage) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // One line each also with large text; a paused connection has nothing to synchronise (the bar says why).
            AppButton("Zmień kalendarz", ButtonRole.NORMAL, Modifier.weight(1f), compact = true, onClick = onChange)
            if (state.problem == null) AppButton("Synchronizuj teraz", ButtonRole.NORMAL, Modifier.weight(1f), busy = busy, compact = true, onClick = onSync)
        }
    }
    RichText(
        "Zmiany wysyłamy od razu, a z Google pobieramy co kilka minut. Gdy ktoś zmieni to samo w obu miejscach, zostaje późniejsza zmiana.",
        color = Luxury.TextMuted, fontSize = 13.sp,
    )
    if (state.canManage) AppButton("Odłącz kalendarz", ButtonRole.DANGER, Modifier.fillMaxWidth().padding(top = 8.dp), onClick = onDisconnect)
}

/** One choice with a round mark (radio); a greyed one cannot be chosen. */
@Composable
private fun ChoiceRow(label: String, detail: String?, selected: Boolean, enabled: Boolean = true, gold: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (selected) Luxury.GoldText else Luxury.Outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (selected) Box(Modifier.size(11.dp).clip(CircleShape).background(Luxury.GoldFill)) }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(label, fontSize = 15.sp, color = if (gold) Luxury.GoldText else Luxury.Text, fontWeight = if (gold) FontWeight.Medium else FontWeight.Normal)
            detail?.let { Text(it, fontSize = 12.sp, color = Luxury.TextMuted) }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, oneLine: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, fontSize = 13.sp, color = Luxury.TextMuted, maxLines = 1, softWrap = false)
        // An e-mail address is never broken in the middle: one line, a bit smaller when it does not fit.
        if (oneLine) Text(
            value, color = Luxury.Text, maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f),
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 15.sp, stepSize = 0.5.sp),
        )
        else Text(value, fontSize = 15.sp, color = Luxury.Text, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f))
    }
}

private fun day(millis: Long): String {
    val d = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    return "%d.%02d".format(d.dayOfMonth, d.monthValue)
}

/** "przed chwilą", "5 min temu", "2 godz. temu", else the day. */
private fun ago(millis: Long): String {
    val minutes = (System.currentTimeMillis() - millis) / 60_000
    return when {
        minutes < 1 -> "przed chwilą"
        minutes < 60 -> "$minutes min temu"
        minutes < 24 * 60 -> "${minutes / 60} godz. temu"
        else -> day(millis)
    }
}
