package pl.ambif.ambify.features.attention

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.withStyle
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pl.ambif.ambify.core.network.ServerApi
import pl.ambif.ambify.core.network.ServerError
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.features.account.ScreenTitle
import pl.ambif.ambify.shared.Attention
import pl.ambif.ambify.shared.AttentionItem
import pl.ambif.ambify.shared.AttentionKind
import pl.ambif.ambify.shared.AttentionLink
import pl.ambif.ambify.shared.ModuleId
import pl.ambif.ambify.ui.components.AppButton
import pl.ambif.ambify.ui.components.BubbleHost
import pl.ambif.ambify.ui.components.Bubbles
import pl.ambif.ambify.ui.components.ButtonRole
import pl.ambif.ambify.ui.components.MessageKind
import pl.ambif.ambify.ui.icons.AppIcons
import pl.ambif.ambify.ui.theme.Luxury
import pl.ambif.ambify.ui.theme.LuxuryAlertDialog
import pl.ambif.ambify.ui.theme.LuxuryCard
import pl.ambif.ambify.ui.theme.LuxuryDivider
import pl.ambif.ambify.ui.theme.LuxurySectionTitle


/**
 * What waits for the person in the current circle (plansza 16), shared by the Dashboard, the bell, the module bar
 * and the screen. Asked again on the Dashboard every minute, when the app comes back, and after each decision.
 */
object AttentionStore {
    private val _state = MutableStateFlow<Attention?>(null)
    val state: StateFlow<Attention?> = _state.asStateFlow()

    /** Where the screen opens: this group expanded, the others folded. */
    val expand = MutableStateFlow<ModuleId?>(null)

    suspend fun refresh(api: ServerApi) {
        try {
            _state.value = api.attention()
        } catch (_: ServerError) {
            // Offline: the last answer stays.
        }
    }

    fun clear() { _state.value = null }

    /** One place for every decision (Dashboard screen, module cards, event details); refreshes afterwards. */
    suspend fun decide(api: ServerApi, ids: List<String>, approve: Boolean, fields: List<String>? = null): pl.ambif.ambify.shared.AttentionResult =
        try { api.decideAttention(pl.ambif.ambify.shared.AttentionDecision(ids, approve, fields)) } finally { refresh(api) }

    /** "OK" on notes (plansza 16b, 4b). */
    suspend fun dismiss(api: ServerApi, ids: List<String>) {
        try { api.dismissAttention(pl.ambif.ambify.shared.AttentionDismiss(ids)) } finally { refresh(api) }
    }

    fun count(module: ModuleId? = null): Int = _state.value?.items?.count { module == null || it.module == module } ?: 0

    // The tile: folded (kept), hidden until the next sign-in ("session" preferences go away when signing out),
    // and "Nie pokazuj więcej tej informacji" (kept).
    private fun app(context: Context) = context.getSharedPreferences("attention", Context.MODE_PRIVATE)
    private fun session(context: Context) = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    fun folded(context: Context) = app(context).getBoolean("folded", false)
    fun setFolded(context: Context, on: Boolean) = app(context).edit { putBoolean("folded", on) }
    fun hidden(context: Context) = session(context).getBoolean("attention_hidden", false)
    fun setHidden(context: Context, on: Boolean) {
        session(context).edit { putBoolean("attention_hidden", on) }
        changes.value++
    }

    /** The bell: the tile back on the Dashboard, unfolded. */
    fun show(context: Context) {
        setFolded(context, false)
        setHidden(context, false)
    }

    /** Bumped when the tile is hidden or brought back (the bell), so the Dashboard redraws it. */
    val changes = MutableStateFlow(0)
    fun quietHide(context: Context) = app(context).getBoolean("quiet_hide", false)
    fun setQuietHide(context: Context) = app(context).edit { putBoolean("quiet_hide", true) }
}

/** "Pokaż ›" into the Calendar: the day of the event, with its details. */
object CalendarNavigation {
    val open = MutableStateFlow<AttentionLink?>(null)
}

private val MODULE_ORDER = listOf(ModuleId.CALENDAR, ModuleId.LISTS, ModuleId.TIMETABLE, ModuleId.MISSIONS, ModuleId.COMMUNICATION, ModuleId.SCHOOL, ModuleId.ASSISTANT)

private fun whatWaits(module: ModuleId, items: List<AttentionItem>): String {
    val requests = items.count { it.kind == AttentionKind.REQUEST }
    val conflicts = items.count { it.kind == AttentionKind.CONFLICT }
    val notes = items.count { it.kind == AttentionKind.INFO }
    val people = items.mapNotNull { it.personName.takeIf { n -> n.isNotBlank() }?.substringBefore(' ') }.distinct()
    val what = listOfNotNull(
        requests.takeIf { it > 0 }?.let { "$it do zatwierdzenia" },
        conflicts.takeIf { it > 0 }?.let { "$it ${if (it == 1) "konflikt" else if (it % 10 in 2..4 && it % 100 !in 12..14) "konflikty" else "konfliktów"}" },
        notes.takeIf { it > 0 }?.let { "$it ${if (it == 1) "informacja" else if (it % 10 in 2..4 && it % 100 !in 12..14) "informacje" else "informacji"}" },
    ).joinToString(", ")
    val who = if (people.size <= 3) people.joinToString(", ") else "${people.take(2).joinToString(", ")} i ${people.size - 2} innych"
    return if (who.isEmpty()) what else "$what · $who"
}

/** The bell in the Dashboard's header with the number of things (plansza 16.1); a tap opens the screen. */
@Composable
fun AttentionBell(onClick: () -> Unit) {
    val state by AttentionStore.state.collectAsState()
    val count = state?.items?.size ?: 0
    Box(modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick).semantics {
        contentDescription = if (count == 0) "Czeka na Ciebie: nic" else "Czeka na Ciebie: $count"
    }, contentAlignment = Alignment.Center) {
        Icon(AppIcons.Bell, contentDescription = null, tint = Luxury.GoldText, modifier = Modifier.size(24.dp))
        if (count > 0) CountDot(count, Modifier.align(Alignment.TopEnd).offset(x = (-2).dp, y = 4.dp))
    }
}

@Composable
internal fun CountDot(count: Int, modifier: Modifier = Modifier) = pl.ambif.ambify.ui.components.CountPill(count, modifier)

/**
 * On the module bar: a small gold dot by a module while something of it waits (Michał 04.12: the "!" was too small
 * to read there, a white dash — the gold dot reads better).
 */
@Composable
fun AttentionMark(module: ModuleId?, modifier: Modifier = Modifier) {
    val state by AttentionStore.state.collectAsState()
    if (module == null || state?.items?.none { it.module == module } != false) return
    Box(modifier.size(8.dp).clip(CircleShape).background(Luxury.GoldText))
}

/**
 * The Dashboard's tile (plansza 16.1–16.4): only while something waits and it is not hidden. ⌃/⌄ folds it to the
 * title with the number; ⋮ → Zwiń / Schowaj. "Schowaj" hides it until the next sign-in or a tap on the bell.
 */
@Composable
fun AttentionTile(onOpen: (ModuleId) -> Unit) {
    val context = LocalContext.current
    val state by AttentionStore.state.collectAsState()
    val changes0 by AttentionStore.changes.collectAsState()
    var folded by remember(changes0) { mutableStateOf(AttentionStore.folded(context)) }
    val changes by AttentionStore.changes.collectAsState()
    val hidden = remember(changes) { AttentionStore.hidden(context) }
    var menu by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val items = state?.items.orEmpty()
    if (items.isEmpty() || hidden) {
        if (asking) HideInfo(onDismiss = { asking = false })
        return
    }
    fun fold(on: Boolean) { folded = on; AttentionStore.setFolded(context, on) }
    fun hide() {
        AttentionStore.setHidden(context, true)
        if (!AttentionStore.quietHide(context)) asking = true
    }
    LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp), spacing = 0.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            LuxurySectionTitle("CZEKA NA CIEBIE · ${items.size}", modifier = Modifier.weight(1f).clickable { fold(!folded) }, oneLine = true)
            IconButton(onClick = { fold(!folded) }) {
                Icon(if (folded) AppIcons.ExpandMore else AppIcons.Up, contentDescription = if (folded) "Rozwiń" else "Zwiń", tint = Luxury.GoldText)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(AppIcons.More, contentDescription = "Więcej", tint = Luxury.GoldText) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(if (folded) "Rozwiń" else "Zwiń") }, onClick = { menu = false; fold(!folded) })
                    DropdownMenuItem(text = { Text("Schowaj") }, onClick = { menu = false; hide() })
                }
            }
        }
        if (!folded) {
            val groups = items.groupBy { it.module }
            MODULE_ORDER.filter { it in groups }.forEach { module ->
                val list = groups.getValue(module)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp)).clickable { onOpen(module) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Bang()
                    Column(Modifier.weight(1f)) {
                        Text(module.label, fontSize = 15.sp, color = Luxury.Text)
                        Text(whatWaits(module, list), fontSize = 12.sp, color = Luxury.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    CountDot(list.size)
                    Icon(AppIcons.Forward, contentDescription = null, tint = Luxury.GoldText)
                }
            }
        }
    }
    if (asking) HideInfo(onDismiss = { asking = false })
}

@Composable
private fun Bang() = pl.ambif.ambify.ui.components.NoticeMark(22.dp)

/** Plansza 16.4 (Michał's words): where the tile comes back from, and "Nie pokazuj więcej tej informacji". */
@Composable
private fun HideInfo(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var quiet by remember { mutableStateOf(false) }
    LuxuryAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kafelek schowany") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                pl.ambif.ambify.ui.components.RichText("##Czeka na Ciebie## wróci na **Pulpit** po ponownym zalogowaniu, lub kliknięciu na dzwonek powyżej.")
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { quiet = !quiet }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.Checkbox(checked = quiet, onCheckedChange = { quiet = it },
                        colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = Luxury.GoldButton, checkmarkColor = Luxury.OnGold))
                    Text("Nie pokazuj więcej tej informacji", fontSize = 14.sp)
                }
            }
        },
        dismissButton = {
            AppButton("Cofnij", ButtonRole.NORMAL) { AttentionStore.setHidden(context, false); onDismiss() }
        },
        confirmButton = { AppButton("OK", ButtonRole.MAIN) { if (quiet) AttentionStore.setQuietHide(context); onDismiss() } },
    )
}

/** Above this many, "…wszystkie" asks once more (plansza 16.6). */
private const val CONFIRM_FROM = 10
/** A person shows this many things, then "Pokaż jeszcze N". */
private const val FIRST_SHOWN = 5

/**
 * "Czeka na Ciebie" (plansza 16.5–16.7): groups module → person; the group opened from the tile is expanded, the
 * others folded. Decide one, the checked ones, or all of a person; "Pokaż ›" leads to the place.
 */
@Composable
fun AttentionScreen(onBack: () -> Unit, onShow: (AttentionLink) -> Unit) {
    val session = LocalAppSession.current
    val api = session.api
    val scope = rememberCoroutineScope()
    val bubbles = remember { Bubbles() }
    val state by AttentionStore.state.collectAsState()
    val start by AttentionStore.expand.collectAsState()
    var openModules by remember { mutableStateOf(setOfNotNull(start)) }
    var openPeople by remember { mutableStateOf(setOf<String>()) }
    var more by remember { mutableStateOf(setOf<String>()) }
    var checked by remember { mutableStateOf(setOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<List<AttentionItem>, Boolean>?>(null) }
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { AttentionStore.refresh(api) }
    val items = state?.items.orEmpty()
    // The first time with one module only, or opened from a group: that one expanded.
    LaunchedEffect(items.isNotEmpty()) {
        if (openModules.isEmpty()) items.map { it.module }.distinct().singleOrNull()?.let { openModules = setOf(it) }
    }

    fun decide(list: List<AttentionItem>, approve: Boolean) {
        if (busy || list.isEmpty()) return
        busy = true
        scope.launch {
            try {
                val result = AttentionStore.decide(api, list.map { it.id }, approve)
                checked = checked - list.map { it.id }.toSet()
                val what = if (approve) "Zatwierdzono" else "Odrzucono"
                if (result.failed.isEmpty()) bubbles.show(MessageKind.SUCCESS, "$what: ${result.done}")
                else bubbles.show(MessageKind.WARNING, "$what: ${result.done} z ${list.size}", result.failed.distinct().joinToString(" "))
            } catch (e: ServerError) {
                bubbles.show(MessageKind.ERROR, "Nie udało się", if (e.code == "network") "Decyzja wymaga połączenia z serwerem. Spróbuj, gdy wróci sieć." else e.message)
            } finally {
                AttentionStore.refresh(api)
                busy = false
            }
        }
    }
    fun ask(list: List<AttentionItem>, approve: Boolean) = if (list.size > CONFIRM_FROM) confirm = list to approve else decide(list, approve)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenTitle("Czeka na Ciebie", "", onBack)
            if (state != null && items.isEmpty()) Text("Nic na Ciebie nie czeka.", color = Luxury.Quiet, fontSize = 15.sp)
            val groups = items.groupBy { it.module }
            MODULE_ORDER.filter { it in groups }.forEach { module ->
                val list = groups.getValue(module)
                val open = module in openModules
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                        .clickable { openModules = if (open) openModules - module else openModules + module },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LuxurySectionTitle("${module.label.uppercase()} · ${list.size}", modifier = Modifier.weight(1f), oneLine = true)
                    Icon(if (open) AppIcons.ExpandMore else AppIcons.Forward, contentDescription = if (open) "Zwiń" else "Rozwiń", tint = Luxury.GoldText)
                }
                if (!open) return@forEach
                val people = list.groupBy { it.personId ?: it.personName }
                LuxuryCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp), spacing = 0.dp) {
                    if (list.size > CONFIRM_FROM && people.size > 3) {
                        val top = people.entries.sortedByDescending { it.value.size }.take(3).joinToString(", ") { "${it.value.first().personName.substringBefore(' ')} ${it.value.size}" }
                        Column(Modifier.padding(vertical = 10.dp)) {
                            Text("${list.size} od ${people.size} osób", fontSize = 15.sp, color = Luxury.Text)
                            Text("najwięcej: $top", fontSize = 12.sp, color = Luxury.Quiet)
                        }
                        LuxuryDivider()
                    }
                    people.entries.sortedByDescending { it.value.size }.forEach { (key, own) ->
                        val personKey = "$module/$key"
                        val personOpen = personKey in openPeople || people.size == 1
                        val requests = own.filter { it.kind == AttentionKind.REQUEST }
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp))
                                .clickable { openPeople = if (personKey in openPeople) openPeople - personKey else openPeople + personKey },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Initial(own.first().personName)
                            Column(Modifier.weight(1f)) {
                                Text("${own.first().personName.ifBlank { "?" }} · ${own.size}", fontSize = 15.sp, color = Luxury.Text)
                                if (!personOpen) Text(own.first().title + if (own.size > 1) " i ${own.size - 1} więcej" else "", fontSize = 12.sp, color = Luxury.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(if (personOpen) AppIcons.ExpandMore else AppIcons.Forward, contentDescription = null, tint = Luxury.GoldText)
                        }
                        if (personOpen) {
                            val shown = if (personKey in more || own.size <= FIRST_SHOWN + 1) own else own.take(FIRST_SHOWN)
                            shown.forEach { item -> ItemRow(item, item.id in checked, busy, onCheck = { checked = if (item.id in checked) checked - item.id else checked + item.id },
                                onDecide = { decide(listOf(item), it) }, onShow = { item.link?.let(onShow) },
                                onDismiss = { scope.launch { AttentionStore.dismiss(api, listOf(item.id)) } }) }
                            if (shown.size < own.size) {
                                Text("Pokaż jeszcze ${own.size - shown.size}", color = Luxury.GoldText, fontSize = 14.sp,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { more = more + personKey }.padding(vertical = 12.dp))
                            }
                            if (requests.size > 1) {
                                val chosen = requests.filter { it.id in checked }
                                val target = chosen.ifEmpty { requests }
                                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AppButton("Odrzuć (${target.size})", ButtonRole.DANGER, Modifier.weight(1f), enabled = !busy) { ask(target, false) }
                                    AppButton("Zatwierdź (${target.size})", ButtonRole.MAIN, Modifier.weight(1f), enabled = !busy) { ask(target, true) }
                                }
                            }
                        }
                        LuxuryDivider()
                    }
                    val requests = list.filter { it.kind == AttentionKind.REQUEST }
                    if (people.size > 1 && requests.size > 1) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppButton("Odrzuć (${requests.size})", ButtonRole.DANGER, Modifier.weight(1f), enabled = !busy) { ask(requests, false) }
                            AppButton("Zatwierdź (${requests.size})", ButtonRole.MAIN, Modifier.weight(1f), enabled = !busy) { ask(requests, true) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        BubbleHost(bubbles)
    }
    confirm?.let { (list, approve) ->
        val people = list.map { it.personName }.distinct().size
        LuxuryAlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("${if (approve) "Zatwierdzić" else "Odrzucić"} ${list.size} ${if (people > 1) "rzeczy od $people osób" else "rzeczy"}?") },
            text = { Text(if (approve) "Każda zapisze się tak, jak ktoś ją dodał." else "Osoby, które je dodały, dostaną informację o odrzuceniu.") },
            dismissButton = { AppButton("Anuluj", ButtonRole.NORMAL) { confirm = null } },
            confirmButton = { AppButton(if (approve) "Zatwierdź" else "Odrzuć", if (approve) ButtonRole.MAIN else ButtonRole.DANGER_CONFIRM) { confirm = null; decide(list, approve) } },
        )
    }
}

@Composable
private fun Initial(name: String) {
    Box(Modifier.size(26.dp).clip(CircleShape).background(Luxury.GoldBase.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
        Text(name.take(1).ifBlank { "?" }, color = Luxury.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** Plansza 16b: NOWE / ZMIANA / USUNIĘCIE by the title (PROŚBA for other modules, KONFLIKT, INFORMACJA). */
@Composable
internal fun AttentionBadge(item: AttentionItem) {
    val label = when (item.kind) {
        AttentionKind.CONFLICT -> "KONFLIKT"
        AttentionKind.INFO -> "INFORMACJA"
        AttentionKind.REQUEST -> when (item.change) {
            pl.ambif.ambify.shared.AttentionChange.NEW -> "NOWE"
            pl.ambif.ambify.shared.AttentionChange.EDIT -> "ZMIANA"
            pl.ambif.ambify.shared.AttentionChange.DELETE -> "USUNIĘCIE"
            null -> "PROŚBA"
        }
    }
    Text(
        label, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Luxury.Info,
        modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(Luxury.Info.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** Plansza 16b.3: only the changed fields — was (crossed out, grey) → will be (gold). */
@Composable
internal fun ChangedFields(fields: List<pl.ambif.ambify.shared.AttentionField>) {
    if (fields.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        fields.forEach { f ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(f.label, fontSize = 13.sp, color = Luxury.Quiet, modifier = Modifier.widthIn(min = 70.dp, max = 90.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.before, fontSize = 13.sp, color = Luxury.Quiet, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                    Text(f.after, fontSize = 13.sp, color = Luxury.GoldText, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ItemRow(item: AttentionItem, checked: Boolean, busy: Boolean, onCheck: () -> Unit, onDecide: (Boolean) -> Unit, onShow: () -> Unit, onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (item.kind == AttentionKind.REQUEST) {
                val shape = RoundedCornerShape(7.dp)
                Box(
                    Modifier.size(44.dp).clip(shape).clickable(onClick = onCheck).semantics { contentDescription = if (checked) "Zaznaczone" else "Zaznacz" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(24.dp).clip(shape).then(if (checked) Modifier.background(Luxury.GoldFill) else Modifier.border(2.dp, Luxury.GoldDeep, shape)), contentAlignment = Alignment.Center) {
                        if (checked) Icon(AppIcons.Check, contentDescription = null, tint = Luxury.OnGold, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ItemTitle(item)
                if (item.detail.isNotEmpty()) Text(item.detail, fontSize = 12.sp, color = Luxury.Quiet)
            }
        }
        ChangedFields(item.fields)
        ItemActions(item, busy, onDecide, onShow, onDismiss)
    }
}

@Composable
private fun ItemTitle(item: AttentionItem) {
    if (item.kind == AttentionKind.INFO) {
        AttentionBadge(item)
        Text(item.title, fontSize = 14.sp, color = Luxury.Text, lineHeight = 19.sp)
    } else {
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.title, fontSize = 15.sp, color = Luxury.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.CenterVertically))
            Box(Modifier.align(Alignment.CenterVertically)) { AttentionBadge(item) }
        }
    }
}

@Composable
private fun ItemActions(item: AttentionItem, busy: Boolean, onDecide: (Boolean) -> Unit, onShow: () -> Unit, onDismiss: () -> Unit, showLabel: String = "Pokaż ›") {
    // Plansza 16b: small one-line buttons; with very large text they move to the next line instead of wrapping words.
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (item.kind) {
            AttentionKind.REQUEST -> {
                AppButton("Odrzuć", ButtonRole.DANGER, enabled = !busy, compact = true) { onDecide(false) }
                AppButton("Zatwierdź", ButtonRole.MAIN, enabled = !busy, compact = true) { onDecide(true) }
            }
            AttentionKind.INFO -> AppButton("OK", ButtonRole.MAIN, enabled = !busy, compact = true, onClick = onDismiss)
            AttentionKind.CONFLICT -> Unit
        }
        if (item.link != null && item.kind != AttentionKind.INFO) Text(showLabel, color = Luxury.GoldText, fontSize = 14.sp, maxLines = 1,
            modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onShow).padding(horizontal = 8.dp, vertical = 10.dp))
    }
}

/** Plansza 16b.1: in the module card a change is one line — "Dla kogo: ~~Ula User~~ → wszyscy". */
@Composable
private fun ChangedInline(fields: List<pl.ambif.ambify.shared.AttentionField>, prefix: String = "") {
    fields.forEachIndexed { i, f ->
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                withStyle(androidx.compose.ui.text.SpanStyle(color = Luxury.Quiet)) { append((if (i == 0) prefix else "") + "${f.label}: ") }
                withStyle(androidx.compose.ui.text.SpanStyle(color = Luxury.Quiet, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)) { append(f.before) }
                withStyle(androidx.compose.ui.text.SpanStyle(color = Luxury.Quiet)) { append(" → ") }
                withStyle(androidx.compose.ui.text.SpanStyle(color = Luxury.GoldText, fontWeight = FontWeight.Medium)) { append(f.after) }
            },
            fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How many things the module card shows before "Pokaż wszystkie (N) ›" (plansza 16b.1). */
private const val CARD_SHOWN = 3

/**
 * Plansza 16b.1–2: on top of a module's main screen, what of this module waits for the person — the gold dot on the
 * module bar now has its place. Up to 3 things decided right here, the rest on "Czeka na Ciebie". Gone when nothing
 * waits; ⌃ folds it to one line (kept per module).
 */
@Composable
fun ModuleAttentionCard(module: ModuleId, onShow: (AttentionLink) -> Unit, onShowAll: () -> Unit) {
    val context = LocalContext.current
    val api = LocalAppSession.current.api
    val scope = rememberCoroutineScope()
    val state by AttentionStore.state.collectAsState()
    LaunchedEffect(module) { AttentionStore.refresh(api) }
    val items = state?.items.orEmpty().filter { it.module == module }
    if (items.isEmpty()) return
    // Michał 05.12: folded every time the module opens (on the S24 the open card filled the screen), and while
    // folded it pulses gently so it is not missed. A tap opens it.
    var folded by remember(module) { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun fold() { folded = !folded }
    // Michał 05.12: while folded, the frame blinks fast for 3 s after the screen opens, then pulses slowly.
    val glow = remember(module) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(module, folded) {
        if (!folded) { glow.snapTo(0f); return@LaunchedEffect }
        repeat(12) {  // 12 × 250 ms = 3 s
            glow.animateTo(1f, androidx.compose.animation.core.tween(125))
            glow.animateTo(0f, androidx.compose.animation.core.tween(125))
        }
        while (true) {
            glow.animateTo(1f, androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            glow.animateTo(0f, androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
    }
    val pulse = glow.value
    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block(); problem = null } catch (e: ServerError) {
                problem = if (e.code == "network") "Decyzja wymaga połączenia z serwerem. Spróbuj, gdy wróci sieć." else e.message
            } finally { busy = false }
        }
    }
    // Michał 05.12 (2nd round): only the frame pulses — a gold line over the card's own border, in its shape.
    val frame = if (folded) Modifier.border(
        (1 + 1.5f * pulse).dp, Luxury.GoldText.copy(alpha = 0.25f + 0.75f * pulse), pl.ambif.ambify.ui.theme.LuxuryCardShape,
    ) else Modifier
    LuxuryCard(modifier = frame, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp), spacing = 0.dp) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = if (folded) "Rozwiń" else "Zwiń", onClick = ::fold)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LuxurySectionTitle(
                "DO ZATWIERDZENIA · ${items.size}",
                // Michał 05.12: the title pulses opposite to the frame (frame bright = title dim).
                modifier = Modifier.weight(1f).graphicsLayer { alpha = if (folded) 1f - 0.55f * pulse else 1f },
            )
            Icon(if (folded) AppIcons.ExpandMore else AppIcons.Up, contentDescription = if (folded) "Rozwiń" else "Zwiń", tint = Luxury.GoldText)
        }
        if (folded) return@LuxuryCard
        items.take(CARD_SHOWN).forEachIndexed { i, item ->
            if (i > 0) LuxuryDivider()
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ItemTitle(item)
                val who = item.personName.substringBefore(' ').takeIf { it.isNotBlank() && item.kind != AttentionKind.INFO }
                // One line: "od: Ula · sob. 12.12 · 15:00–18:00 …", for a change "od: Ula · Dla kogo: ~~Ula User~~ → wszyscy".
                if (item.fields.isNotEmpty()) ChangedInline(item.fields, who?.let { "od: $it · " }.orEmpty())
                else {
                    val line = listOfNotNull(who?.let { "od: $it" }, item.detail.takeIf { it.isNotBlank() }).joinToString(" · ")
                    if (line.isNotEmpty()) Text(line, fontSize = 12.sp, color = Luxury.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ItemActions(
                    item, busy,
                    onDecide = { approve -> run { AttentionStore.decide(api, listOf(item.id), approve) } },
                    onShow = { item.link?.let(onShow) },
                    onDismiss = { run { AttentionStore.dismiss(api, listOf(item.id)) } },
                    showLabel = if (item.kind == AttentionKind.CONFLICT) "Rozstrzygnij na liście ›" else "Pokaż ›",
                )
            }
        }
        problem?.let { Text(it, fontSize = 12.sp, color = Luxury.Danger, modifier = Modifier.padding(bottom = 6.dp)) }
        if (items.size > CARD_SHOWN) {
            Text(
                "Pokaż wszystkie (${items.size}) ›", color = Luxury.GoldText, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable {
                    AttentionStore.expand.value = module
                    onShowAll()
                }.padding(vertical = 12.dp),
            )
        }
    }
}
