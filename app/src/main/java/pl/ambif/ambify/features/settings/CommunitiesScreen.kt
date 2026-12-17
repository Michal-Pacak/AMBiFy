package pl.ambif.ambify.features.settings

import pl.ambif.ambify.core.words.G
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import pl.ambif.ambify.ui.theme.LuxuryPopup
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.ButtonRole
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import pl.ambif.ambify.core.network.ServerError
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.core.session.SessionState
import pl.ambif.ambify.features.account.AccountDialog
import pl.ambif.ambify.features.account.ButtonsRow
import pl.ambif.ambify.features.account.ConfirmDialog
import pl.ambif.ambify.features.account.HandOverDialog
import pl.ambif.ambify.features.account.InputDialog
import pl.ambif.ambify.features.account.PendingTransfer
import pl.ambif.ambify.features.account.label
import pl.ambif.ambify.shared.Action
import pl.ambif.ambify.shared.CommunitySummary
import pl.ambif.ambify.shared.Me
import pl.ambif.ambify.shared.Mode
import pl.ambif.ambify.ui.components.AvatarZoom
import pl.ambif.ambify.ui.components.PersonAvatar
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryCardShape
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxuryOpenButton
import pl.ambif.ambify.ui.theme.LuxuryOpenMark
import pl.ambif.ambify.ui.theme.LuxurySectionTitle

/** What a popup action opens for one community. */
enum class CommunitySection { MEMBERS, INVITATIONS, MODULES, PERMISSIONS, REQUESTS, PHOTOS, LOOK, GOOGLE }

/**
 * My communities. A tap opens a popup with my role there and the actions that role allows; they act on that
 * community even when it is not the current one.
 */
@Composable
fun CommunitiesScreen(onBack: () -> Unit, onOpen: (communityId: String, CommunitySection) -> Unit) {
    val session = LocalAppSession.current
    val scope = rememberCoroutineScope()
    val state by session.state.collectAsState()
    val me = (state as? SessionState.SignedIn)?.me ?: return
    // Saved with the screen: back from a section (Role i uprawnienia…) shows this community's popup again, one step back.
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = me.communities.firstOrNull { it.id == selectedId }
    var dialog by remember { mutableStateOf<AccountDialog?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    // Board 16: the Owner hands the community over (true: and leaves it).
    var handOver by remember { mutableStateOf<Pair<CommunitySummary, Boolean>?>(null) }
    var avatarFor by remember { mutableStateOf<String?>(null) }
    // Board 13b: the panel "Typ grupy" for one community, and the word picked for a new one (screen 2).
    var wordFor by remember { mutableStateOf<String?>(null) }
    var newWord by remember { mutableStateOf(pl.ambif.ambify.shared.GroupWords.GRUPA) }
    var newWordOpen by remember { mutableStateOf(false) }

    fun act(done: String?, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                notice = done
            } catch (e: ServerError) {
                notice = e.message
            }
        }
    }

    SettingsLayout(title = G.ALL.NomPl, onBack = onBack, notice = notice, help = pl.ambif.ambify.ui.help.Help.CIRCLES) {
        // Each community is its own card: it only floats, the gold button opens its actions.
        me.communities.forEach { community ->
            LuxuryCard(contentPadding = PaddingValues(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PersonAvatar(me.name, community.avatar, size = 44.dp, zoom = AvatarZoom.HOLD)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(community.name, style = MaterialTheme.typography.titleMedium)
                        // The badge sits next to the role: next to a long name it had no room and broke into letters.
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(community.role.label(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            // Board 13b, screen 6: how I call this one.
                            Text(
                                "· ${G.of(community.groupWord).nom}", style = MaterialTheme.typography.bodyMedium,
                                color = Luxury.GoldText, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                            )
                            if (community.id == me.communityId) CurrentBadge()
                        }
                    }
                    LuxuryOpenButton("Pokaż akcje: ${community.name}", onClick = { selectedId = community.id })
                }
            }
            me.transfers.firstOrNull { it.communityId == community.id && !it.forMe }?.let { transfer ->
                PendingTransfer(transfer) { _, title, text -> notice = listOf(title, text).filter { it.isNotBlank() }.joinToString(". ") }
            }
        }
        if (me.communities.isEmpty()) {
            Text("Nie należysz do żadnej grupy.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column {
            ButtonsRow {
                AppButton("+ Załóż nową", ButtonRole.NORMAL, onClick = {
                    newWord = pl.ambif.ambify.shared.GroupWords.GRUPA
                    dialog = AccountDialog.Input(
                        title = "Nowa grupa",
                        label = "Nazwa grupy",
                        info = "Zostaniesz jej Ownerem. Pierwsza własna grupa jest za darmo, każda kolejna wymaga jednorazowej opłaty.",
                        action = "Załóż",
                        code = false,
                        below = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                GroupWordRow(newWord) { newWordOpen = true }
                                Text("Typ widzisz tylko Ty — inni w tej grupie wybierają swój, np. Ty „rodzina”, dziecko „ekipa”.", fontSize = 13.sp, lineHeight = 18.sp, color = Luxury.TextMuted)
                            }
                        },
                    ) { name ->
                        session.createCommunity(name, newWord.takeIf { it != pl.ambif.ambify.shared.GroupWords.GRUPA })
                        notice = "Założono ${G.of(newWord).acc} $name."
                        dialog = null
                    }
                })
                AppButton("+ Dołącz z kodem", ButtonRole.NORMAL, onClick = {
                    dialog = AccountDialog.Input(
                        title = "Dołącz do grupy",
                        label = "Kod zaproszenia",
                        info = "Kod dostajesz od Ownera lub Admina grupy.",
                        action = "Dołącz",
                        code = true,
                    ) { code ->
                        session.joinCommunity(code)
                        // D7: the welcome with "Typ grupy" after every joining.
                        GroupWelcome.communityId = (session.state.value as? SessionState.SignedIn)?.me?.communityId
                        dialog = null
                    }
                })
            }
        }
    }

    // What my role may do in the community whose popup is open, and how many requests wait for me there.
    var popupMe by remember { mutableStateOf<Me?>(null) }
    var popupRequests by remember { mutableStateOf(0) }
    var popupGoogle by remember { mutableStateOf<pl.ambif.ambify.shared.GoogleState?>(null) }
    LaunchedEffect(selected?.id) {
        popupMe = null
        popupRequests = 0
        popupGoogle = null
        val id = selected?.id ?: return@LaunchedEffect
        val api = session.api.forCommunity(id)
        runCatching { popupMe = api.me() }
        runCatching { popupRequests = api.requests().size }
        // Only with the Kalendarz module on there and a server that knows Google (an older one answers 404).
        runCatching { if (pl.ambif.ambify.shared.ModuleId.CALENDAR in api.modules().enabled) popupGoogle = api.googleState() }
    }

    selected?.let { community ->
        val w = G.of(community.groupWord)
        pl.ambif.ambify.core.words.GroupWordScope(community.groupWord) { CommunityPopup(
            me = me,
            community = community,
            permissions = popupMe?.permissions.orEmpty(),
            requests = popupRequests,
            onDismiss = { selectedId = null },
            onOpen = { section -> onOpen(community.id, section)
            },
            google = popupGoogle,
            onGoogle = { onOpen(community.id, CommunitySection.GOOGLE) },
            onMyGoogle = {
                selectedId = null
                notice = "Twój własny kalendarz Google dla ${w.gen} będzie dostępny wkrótce."
            },
            onWord = {
                selectedId = null
                wordFor = community.id
            },
            onMakeCurrent = {
                selectedId = null
                act("${w.adj("Bieżący", "Bieżąca", "Bieżące")} ${w.nom}: ${community.name}.") { session.switchCommunity(community.id) }
            },
            onHandOver = {
                selectedId = null
                handOver = community to false
            },
            onAvatar = {
                selectedId = null
                avatarFor = community.id
            },
            onLeave = {
                selectedId = null
                if (community.role.owner) {
                    handOver = community to true
                    return@CommunityPopup
                }
                dialog = AccountDialog.Confirm("Opuścić ${w.acc} ${community.name}?", "Opuść") {
                    act("Nie należysz już do ${w.gen} ${community.name}.") { session.leaveCommunity(community.id) }
                }
            },
        ) }
    }

    wordFor?.let { id ->
        val community = me.communities.firstOrNull { it.id == id }
        if (community != null) GroupWordSheet(community.name, community.groupWord ?: pl.ambif.ambify.shared.GroupWords.GRUPA, onDismiss = { wordFor = null }) { word ->
            session.setGroupWord(pl.ambif.ambify.shared.GroupWordChoice(word = word, done = false, communityId = community.id))
            notice = "Zapisano typ grupy ${community.name}: ${word.nom}."
        }
    }
    if (newWordOpen) GroupWordSheet(null, newWord, onDismiss = { newWordOpen = false }) { word -> newWord = word }

    avatarFor?.let { id ->
        val community = me.communities.firstOrNull { it.id == id }
        val w = G.of(community?.groupWord)
        if (community != null) pl.ambif.ambify.core.words.GroupWordScope(community.groupWord) { CircleAvatarDialog(community, session, onNotice = { notice = it }, onRename = {
            avatarFor = null
            dialog = AccountDialog.Input(
                title = "Zmień nazwę ${w.gen}",
                label = "Nowa nazwa",
                info = null,
                action = "Zapisz",
                code = false,
            ) { name ->
                session.api.forCommunity(community.id).renameCommunity(name)
                session.refreshProfile()
                notice = "Nowa nazwa: $name."
                dialog = null
            }
        }) { avatarFor = null } }
    }
    handOver?.let { (community, leave) ->
        pl.ambif.ambify.core.words.GroupWordScope(community.groupWord) {
            HandOverDialog(community, leave, onDismiss = { handOver = null }, outcome = { _, title, text -> notice = listOf(title, text).filter { it.isNotBlank() }.joinToString(". ") })
        }
    }

    when (val current = dialog) {
        is AccountDialog.Input -> InputDialog(current, onDismiss = { dialog = null })
        is AccountDialog.Confirm -> ConfirmDialog(current, onDismiss = { dialog = null })
        else -> Unit
    }
}

/** Role-dependent actions for one community, in a gold popup; a tap outside closes it. */
@Composable
private fun CommunityPopup(
    me: Me,
    community: CommunitySummary,
    permissions: Map<Action, Mode>,
    requests: Int,
    google: pl.ambif.ambify.shared.GoogleState?,
    onDismiss: () -> Unit,
    onOpen: (CommunitySection) -> Unit,
    onGoogle: () -> Unit,
    onMyGoogle: () -> Unit,
    onWord: () -> Unit,
    onMakeCurrent: () -> Unit,
    onAvatar: () -> Unit,
    onHandOver: () -> Unit,
    onLeave: () -> Unit,
) {
    val owner = community.role.owner
    val can = { action: Action -> permissions[action] == Mode.ALLOWED }
    // B-020 (Kalendarz, board 10): the header stays, the middle scrolls (the "more below" arrow as in other
    // windows); the actions in 3 groups, the "for good" ones at the very end, set apart.
    LuxuryPopup(
        onDismiss = onDismiss,
        header = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pl.ambif.ambify.ui.components.CircleBadge(community.name, community.circle, size = 46.dp)
                Column {
                    Text(community.name, style = MaterialTheme.typography.titleLarge)
                    Text("Twoja rola: ${community.role.label()}", style = MaterialTheme.typography.bodyMedium, color = Luxury.GoldText)
                }
            }
        },
        footer = null,
    ) {
        Column {
            LuxurySectionTitle("Ludzie", modifier = Modifier.padding(bottom = 2.dp))
            val manages = can(Action.ASSIGN_ROLES) || can(Action.REMOVE_MEMBERS)
            PopupAction("Członkowie", detail = if (manages) null else "podgląd") { onOpen(CommunitySection.MEMBERS) }
            if (can(Action.INVITE)) {
                LuxuryDivider()
                PopupAction("Zaproszenia") { onOpen(CommunitySection.INVITATIONS) }
            }
            if (requests > 0) {
                LuxuryDivider()
                PopupAction("Prośby do zatwierdzenia", count = requests) { onOpen(CommunitySection.REQUESTS) }
            }

            LuxurySectionTitle(G.Nom, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
            PopupAction("Moduły", detail = if (can(Action.SWITCH_MODULES)) null else "podgląd") { onOpen(CommunitySection.MODULES) }
            LuxuryDivider()
            PopupAction(if (owner) "Role i uprawnienia" else "Uprawnienia ról", detail = if (owner) null else "podgląd") { onOpen(CommunitySection.PERMISSIONS) }
            LuxuryDivider()
            PopupAction("Wygląd", detail = "motyw ${G.gen} i Twój wybór") { onOpen(CommunitySection.LOOK) }
            // 0.8.3, plansza 17 ekran 1: everyone sees the state; changing it needs "Kalendarz Google grupy". Only with
            // the Kalendarz module on (see popupGoogle).
            if (google != null) {
                LuxuryDivider()
                PopupAction(
                    "Kalendarz Google ${G.gen}",
                    detail = when {
                        google.connected && google.problem != null -> "wymaga uwagi · ${google.calendarName.orEmpty()}"
                        google.connected -> "połączony · ${google.calendarName.orEmpty()}"
                        else -> "nie połączony · wspólna kopia kalendarza ${G.gen}"
                    },
                    color = if (google.connected && google.problem != null) Luxury.Warning else Luxury.Text,
                    onClick = onGoogle,
                )
            }
            if (can(Action.PHOTOS_MODERATE)) {
                LuxuryDivider()
                PopupAction("Zdjęcia profilowe", detail = if (community.photosBlocked) "wyłączone — wszyscy na inicjałach" else "włączone") { onOpen(CommunitySection.PHOTOS) }
            }
            if (can(Action.RENAME_COMMUNITY)) {
                LuxuryDivider()
                PopupAction("Nazwa i awatar ${G.gen}", onClick = onAvatar)
            }

            LuxurySectionTitle("Tylko u mnie", modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
            // Board 13b, screen 5: not "Nazwa i awatar" (the real name, for everyone) — my own word for it.
            PopupAction("Typ grupy", detail = "„${G.nom}” — widzisz go tylko Ty", onClick = onWord)
            LuxuryDivider()
            PopupAction("Mój kalendarz Google", detail = "wydarzenia ${G.gen} w Twoim Google", trailing = "wkrótce", onClick = onMyGoogle)
            if (community.id != me.communityId) {
                LuxuryDivider()
                PopupAction("Ustaw jako bieżącą", color = Luxury.GoldText, arrow = false, onClick = onMakeCurrent)
            }

            // For good: at the end, set apart. The Owner first picks who takes the community over (board 16).
            Box(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp).height(2.dp).background(Luxury.GoldBase.copy(alpha = 0.35f)))
            if (owner) {
                PopupAction("Przekaż rolę Ownera", detail = "ktoś inny przejmie ${G.acc}, Ty zostaniesz", onClick = onHandOver)
                LuxuryDivider()
            }
            PopupAction("Opuść ${G.acc}", color = Luxury.Error, arrow = false, onClick = onLeave)
        }
    }
}

@Composable
private fun PopupAction(
    label: String,
    detail: String? = null,
    trailing: String? = null,
    color: Color = Luxury.Text,
    arrow: Boolean = true,
    count: Int? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = color)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        trailing?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Luxury.Disabled) }
        // Something waiting: a number in a pill (blue, like the "!" mark of B-011), then the usual arrow.
        count?.let {
            pl.ambif.ambify.ui.components.CountPill(it, Modifier.padding(end = 8.dp))
        }
        if (arrow && trailing == null) LuxuryOpenMark(size = 36.dp)
    }
}

@Composable
private fun CurrentBadge() {
    Text(
        "bieżąca",
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Luxury.GoldBase.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        color = Luxury.GoldLight,
        fontSize = 11.sp,
        maxLines = 1,
        softWrap = false,
    )
}
