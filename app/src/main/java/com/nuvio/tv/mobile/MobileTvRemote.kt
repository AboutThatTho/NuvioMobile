package com.nuvio.tv.mobile

import com.nuvio.tv.music.MusicLaunch
import com.music.bitchord.data.model.BrowseItem
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.player.QueuedTitle
import com.nuvio.tv.core.tvlink.KeyPhase
import com.nuvio.tv.core.tvlink.OnTvField
import com.nuvio.tv.core.tvlink.OnTvParty
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.core.tvlink.TvKey
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioOverlayButton
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.nuvioFieldLook
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.textBoxKeys
import com.nuvio.tv.ui.util.tryRequestFocus
import java.util.Locale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The phone's one page about TVs: picking one, then its remote. Opened by the TV buttons and the bar. */
internal object PhoneTvPages {
    var isOpen by mutableStateOf(false)
        private set
    /** The last text box on the TV that was typed in or put away here: it doesn't open the keyboard again. */
    private var typed by mutableLongStateOf(0L)
    /** Opened by a text box on the TV, not by hand: goes when the box does. */
    private var byBox = false
    /** The text box on the TV that this page shows [TvTypingPage] for. */
    fun typing(now: TvState): OnTvField? = now.typing?.takeIf { it.number != typed }
    fun typingDone(box: OnTvField) { typed = box.number; byBox = false }
    /** The TV opened a text box, or left the one it had. */
    fun boxChanged(box: OnTvField?) {
        if (box != null && !isOpen) { isOpen = true; byBox = true } else if (box == null && byBox) close()
    }

    /** The page shows [TvPartyPage] over what plays. */
    var party by mutableStateOf(false)

    /** The page shows the TVs to choose from while one is connected. */
    var picking by mutableStateOf(false)

    /** The page the phone was on when Connect was pressed: the TV opens it too. */
    private var page: String? = null

    /** With one TV around there is nothing to pick. [from]: the phone's page, for a TV not connected yet. */
    fun open(from: String? = null) {
        val now = PhoneTvLink.state.value
        page = from.takeIf { !now.connected }
        if (now.tv == null) now.tvs.singleOrNull()?.let(PhoneTvLink::connect)
        isOpen = true
    }

    /** The party in the TV's Music, connecting first when needed. */
    fun openParty() {
        open(Screen.Music.route)
        party = true
    }

    /** The TV said yes. */
    fun connected() {
        page?.let { PhoneTvLink.send(PhoneSays.Page(it)) }
        page = null
        picking = false
    }

    fun close() {
        page = null
        isOpen = false
        byBox = false
        PhoneTvLink.state.value.now.typing?.let { typed = it.number }
        party = false
        picking = false
        PhoneBoxLink.cancel()
        // Closed before the TV said yes: the phone stops waiting.
        PhoneTvLink.state.value.let { if (it.tv != null && !it.connected && (it.code != null || it.problem != null)) PhoneTvLink.disconnect() }
    }
}

/** Whether there is a TV to play on, or one in use. Not one in standby. */
@Composable
internal fun rememberTvNearby(): Boolean = PhoneTvLink.state.collectAsStateWithLifecycle().value.anyAwake

/** Whether [MobileOnTvBar] is there: hidden with its X, only while a TV is in use. */
@Composable
internal fun rememberTvBarShown(): Boolean {
    val state by PhoneTvLink.state.collectAsStateWithLifecycle()
    return state.anyAwake && (state.tv != null || MobileAppBar.showsTv(LocalContext.current))
}

/** In More while there is a TV but no [MobileOnTvBar] (hidden, or the TVs are in standby): the way to connect all the same. */
@Composable
internal fun MobileTvRow(close: (then: () -> Unit) -> Unit) {
    val state by PhoneTvLink.state.collectAsStateWithLifecycle()
    if (state.any && !rememberTvBarShown()) MobileSheetRow(stringResource(R.string.tv_link_play_on_tv), onClick = { close { PhoneTvPages.open() } }) { Icon(Icons.Default.Tv, null, tint = NuvioTheme.colors.TextSecondary) }
}

@Composable
internal fun rememberTvConnected(): Boolean = PhoneTvLink.state.collectAsStateWithLifecycle().value.connected

/** The party in the connected TV's Music. */
@Composable
internal fun rememberTvParty(): OnTvParty? = PhoneTvLink.state.collectAsStateWithLifecycle().value.takeIf { it.connected }?.now?.party

/** On a phone, for as long as the app shows: looks for TVs, and holds the page about them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhoneTvLinkEffect(nav: NavHostController, onOpenMusic: () -> Unit) {
    val context = LocalContext.current
    LifecycleStartEffect(Unit) {
        PhoneTvLink.appOpened(context)
        onStopOrDispose { PhoneTvLink.appClosed() }
    }
    val state by PhoneTvLink.state.collectAsStateWithLifecycle()
    VideoMovesEffect(state, nav)
    LaunchedEffect(state.connected) { if (state.connected) PhoneTvPages.connected() }
    val typesCode = PhoneBoxLink.control.collectAsStateWithLifecycle().value.let { it == BoxControl.CODE || it == BoxControl.WRONG_CODE }
    val box = if (state.connected) PhoneTvPages.typing(state.now) else null
    val busy = WindowInsets.isImeVisible && !PhoneTvPages.isOpen // Someone is typing on the phone itself
    LaunchedEffect(box?.number, busy) { if (!busy) PhoneTvPages.boxChanged(box) }
    if (PhoneTvPages.isOpen) MobileSheet(onDismiss = PhoneTvPages::close, fills = state.connected && (typesCode || box != null || (PhoneTvPages.party && state.now.party != null) || state.now.about() != null)) { close ->
        TvPages(state, onOpenMusicPage = { page -> close { MusicLaunch.page.value = page; onOpenMusic() } }, onOpenPerson = { id, name -> close { nav.navigate(Screen.CastDetail.createRoute(id, name)) } }, close)
    }
    // The TV went away while something else was open here.
    val lost = state.problem?.takeIf { !PhoneTvPages.isOpen }?.let { problemText(it, state.tv?.name.orEmpty()) }
    LaunchedEffect(lost) {
        if (lost != null) {
            Toast.makeText(context, lost, Toast.LENGTH_LONG).show()
            PhoneTvLink.disconnect()
        }
    }
}

/** The TV button in Home's top bar, on a phone or tablet held sideways: there is no bottom bar for [MobileOnTvBar]. */
@Composable
internal fun HomeTopBarTvButton() {
    if (!rememberIsPhoneDevice() || !PhoneTvLink.state.collectAsStateWithLifecycle().value.any) return
    NuvioOverlayButton({ PhoneTvPages.open() }) { TvIcon(rememberTvConnected()) }
}

@Composable
private fun TvIcon(on: Boolean) =
    Icon(Icons.Default.Tv, stringResource(R.string.tv_link_play_on_tv), Modifier.size(18.dp), tint = if (on) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextPrimary)

/** The first TV this phone ever found, until [MobileTvFoundCard] about it is answered. */
@Composable
internal fun rememberNewTv(): NearbyTv? {
    val isNew by PhoneTvLink.isNew.collectAsStateWithLifecycle()
    val state by PhoneTvLink.state.collectAsStateWithLifecycle()
    return state.tvs.firstOrNull { it.awake }?.takeIf { isNew && state.tv == null }
}

/** Shown once on Home, the first time the phone finds a TV: what it can do with it. */
@Composable
internal fun MobileTvFoundCard(tv: NearbyTv) {
    LaunchedEffect(Unit) { PhoneTvLink.told() }
    TvFoundCard(tv.name, onConnect = { PhoneTvLink.cardAnswered(); PhoneTvPages.open() }, onNotNow = PhoneTvLink::cardAnswered)
}

@Composable
internal fun TvFoundCard(name: String, onConnect: () -> Unit, onNotNow: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(NuvioTheme.spacing.md).skinPanel(RoundedCornerShape(NuvioTheme.radii.lg), kind = SkinPanelKind.IN_PAGE).padding(NuvioTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Tv, null, Modifier.size(TV_FOUND_ICON), tint = NuvioTheme.colors.TextPrimary)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tv_link_found_title, name), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.tv_link_found_text), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
            }
        }
        // In line with the text.
        FlowRow(Modifier.padding(start = TV_FOUND_ICON + NuvioTheme.spacing.md), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            NuvioActionButton(stringResource(R.string.home_problem_not_now), onNotNow)
            NuvioActionButton(stringResource(R.string.music_mx_connect), onConnect, primary = true)
        }
    }
}

private val TV_FOUND_ICON = 24.dp

/**
 * The one place for the TV on every page, above the bottom bar: Connect while one is around, then what it plays.
 * [page]: the page that is open, which the TV opens too. [introduced]: the card about a new TV has its own Connect.
 */
@Composable
internal fun MobileOnTvBar(page: String?, introduced: Boolean) {
    val state by PhoneTvLink.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val hidden = stringResource(R.string.tv_link_bar_hidden)
    AnimatedVisibility(rememberTvBarShown() && !introduced) {
        OnTvBar(state, onHide = { MobileAppBar.showTv(context, false); Toast.makeText(context, hidden, Toast.LENGTH_LONG).show() }) { PhoneTvPages.open(page) }
    }
}

/** How tall the TV's bar is with a name on one line. */
internal val TV_BAR_HEIGHT = 56.dp

@Composable
internal fun OnTvBar(state: PhoneTvState, onHide: () -> Unit, onOpen: () -> Unit) {
    val now = state.now
    val floats = LocalBarLook.current.style.floats
    Row(
        (if (floats) Modifier.padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.sm).fillMaxWidth()
            .skinPanel(androidx.compose.foundation.shape.RoundedCornerShape(NuvioTheme.radii.xl), kind = SkinPanelKind.RESTING)
        else Modifier.fillMaxWidth().skinPanel(RectangleShape, border = null, kind = SkinPanelKind.IN_PAGE)).clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = TV_BAR_HEIGHT).padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
    ) {
        Icon(Icons.Default.Tv, null, tint = if (state.connected) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextPrimary)
        if (!state.connected) {
            // With more than one around, the next page has their names.
            val only = state.tvs.singleOrNull()
            Text(
                when {
                    state.tv != null -> stringResource(R.string.music_mx_connecting)
                    only != null -> stringResource(R.string.tv_link_connect_to, only.name)
                    else -> stringResource(R.string.tv_link_play_on_tv)
                },
                Modifier.weight(1f).padding(vertical = NuvioTheme.spacing.xs), style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        } else Column(Modifier.weight(1f).padding(vertical = NuvioTheme.spacing.xs)) {
            val on = stringResource(if (now.title.isEmpty()) R.string.tv_link_connected_to else R.string.tv_link_playing_on, state.tv?.name.orEmpty())
            if (now.title.isNotEmpty()) Text(now.title, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(on, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (now.kind != TvState.Kind.NOTHING) PlayPause(now, 48.dp)
        else if (state.tv == null) TapButton(Icons.Default.Close, stringResource(R.string.nutube_tab_hide), 48.dp, onClick = onHide)
    }
}

/** Picking a TV, waiting for its yes, then the remote. */
@Composable
internal fun ColumnScope.TvPages(state: PhoneTvState, onOpenMusicPage: (BrowseItem) -> Unit = {}, onOpenPerson: (Int, String) -> Unit = { _, _ -> }, close: (then: () -> Unit) -> Unit) {
    val tv = state.tv
    when {
        state.connected && tv != null -> {
            val remote = @Composable { named: Boolean -> TvRemote(tv.name.takeIf { named }, state, PhoneTvLink::send) }
            val control by PhoneBoxLink.control.collectAsStateWithLifecycle()
            // After typing the remote is what is needed, to choose a result.
            var typed by remember { mutableStateOf(false) }
            val box = PhoneTvPages.typing(state.now)
            val party = state.now.party
            if (PhoneTvPages.picking) {
                BackHandler { PhoneTvPages.picking = false }
                TvList((state.tvs + tv).distinctBy { it.id }, current = tv) { if (it.id == tv.id) PhoneTvPages.picking = false else PhoneTvLink.connect(it) }
                DisconnectRow()
            } else if (control == BoxControl.CODE || control == BoxControl.WRONG_CODE) TvCodePage(tv.name, wrong = control == BoxControl.WRONG_CODE)
            else if (box != null) TvTypingPage(tv.name, box, PhoneTvLink::send) { PhoneTvPages.typingDone(box); typed = true }
            else if (PhoneTvPages.party && party != null) TvPartyPage(party, PhoneTvLink::send) { PhoneTvPages.party = false }
            else if (state.now.about() == null) remote(true) else TvCompanion(tv.name, state, PhoneTvLink::send, onOpenMusicPage, openOnRemote = typed, onOpenPerson = onOpenPerson) { remote(false) }
        }
        tv != null && state.problem == null -> {
            Heading(tv.name)
            val code = state.code
            if (code == null) Line(stringResource(R.string.music_mx_connecting)) else {
                Line(stringResource(R.string.tv_link_choose_allow))
                Text(code, Modifier.fillMaxWidth().padding(vertical = NuvioTheme.spacing.md), style = MaterialTheme.typography.displaySmall, color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center)
            }
            state.tvs.filter { it.id != tv.id }.forEach { TvRow(it) }
        }
        else -> {
            // The one that didn't work stays to be tried again, also when it is no longer seen.
            TvList((state.tvs + listOfNotNull(tv)).distinctBy { it.id }, problem = if (state.problem != null && tv != null) problemText(state.problem, tv.name) else null)
        }
    }
}

@Composable
private fun TvList(tvs: List<NearbyTv>, current: NearbyTv? = null, problem: String? = null, onPick: (NearbyTv) -> Unit = { PhoneTvLink.connect(it) }) {
    Heading(stringResource(R.string.tv_link_play_on_tv))
    problem?.let { Line(it) }
    tvs.forEach { TvRow(it, selected = it.id == current?.id, onPick) }
    Line(stringResource(R.string.tv_link_not_listed))
}

/** The page stays, with the TVs to connect to. */
@Composable
private fun DisconnectRow() =
    MobileSheetRow(stringResource(R.string.music_mx_disconnect), onClick = { PhoneTvPages.picking = false; PhoneTvLink.disconnect() }) { Icon(Icons.Default.Close, null, tint = NuvioTheme.colors.TextSecondary) }

@Composable
private fun TvRow(tv: NearbyTv, selected: Boolean = false, onPick: (NearbyTv) -> Unit = { PhoneTvLink.connect(it) }) =
    MobileSheetRow(tv.name, selected, onClick = { onPick(tv) }) { Icon(Icons.Default.Tv, null, tint = if (selected) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary) }

/** Once per TV: typing the code it shows lets the phone press buttons in every app there ([PhoneBoxLink]). */
@Composable
private fun TvCodePage(name: String, wrong: Boolean) {
    var typed by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.tryRequestFocus() }
    BackHandler(onBack = PhoneBoxLink::cancel)
    Heading(name)
    Line(stringResource(if (wrong) R.string.tv_link_box_wrong else R.string.tv_link_box_code))
    BasicTextField(
        typed,
        { text ->
            typed = text.uppercase(Locale.ROOT).filter { it in "0123456789ABCDEF" }.take(CODE_LENGTH)
            if (typed.length == CODE_LENGTH) {
                PhoneBoxLink.code(typed)
                typed = "" // For another try; the right one closes this page
            }
        },
        singleLine = true, textStyle = MaterialTheme.typography.headlineMedium.copy(color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center), cursorBrush = SolidColor(NuvioTheme.colors.Secondary),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, KeyboardType.Password, ImeAction.Done),
        modifier = Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.md).focusRequester(field).textBoxKeys(),
        decorationBox = { text ->
            Box(Modifier.nuvioFieldLook(false).fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm), Alignment.Center) { text() }
        }
    )
}

private const val CODE_LENGTH = 6

@Composable
private fun problemText(problem: PhoneTvState.Problem, tv: String) = stringResource(
    when (problem) {
        PhoneTvState.Problem.DENIED -> R.string.tv_link_denied
        PhoneTvState.Problem.NOT_NOW -> R.string.tv_link_not_now
        PhoneTvState.Problem.NOT_OPEN -> R.string.tv_link_not_open
        PhoneTvState.Problem.NO_ANSWER -> R.string.tv_link_no_answer
    }, tv
)

@Composable
private fun Heading(text: String) = Text(
    text, Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.xl), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary,
    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
)

@Composable
private fun Line(text: String) = Text(
    text, Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm), style = MaterialTheme.typography.bodyMedium,
    color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis
)

/** The remote: the TV's own buttons, held as long as they are held here, and pause and skip for what plays. [name]: none where the page has it already. */
@Composable
private fun TvRemote(name: String?, state: PhoneTvState, send: (PhoneSays) -> Unit) {
    val now = state.now
    val control by PhoneBoxLink.control.collectAsStateWithLifecycle()
    val otherApp = now.awake && !now.inFront && control != BoxControl.READY
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        name?.let { TvName(it, onSwitch = { PhoneTvPages.picking = true }) }
        val about = now.awake && !otherApp
        if (about && now.title.isNotEmpty()) TvTitle(now.title, now.detail, Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm), centered = true)
        else if (!about) Line(
            when {
                !now.awake -> stringResource(R.string.tv_link_asleep, state.tv?.name.orEmpty())
                else -> stringResource(R.string.tv_link_other_app)
            }
        )
        if (otherApp && control != BoxControl.NONE) NuvioActionButton(stringResource(if (control == BoxControl.ASKING) R.string.music_mx_connecting else R.string.tv_link_box_start), PhoneBoxLink::start)
        TvSeekBar(state, send, Modifier.padding(horizontal = NuvioTheme.spacing.xl))
        fun press(key: TvKey) = { phase: KeyPhase -> if (!PhoneBoxLink.press(key, phase)) send(PhoneSays.Key(key, phase)) }
        Box(Modifier.padding(vertical = NuvioTheme.spacing.md).size(248.dp).background(NuvioTheme.colors.TextPrimary.copy(alpha = 0.08f), CircleShape)) {
            HeldButton(Icons.Default.KeyboardArrowUp, stringResource(R.string.tv_link_up), Modifier.align(Alignment.TopCenter), press(TvKey.UP))
            HeldButton(Icons.Default.KeyboardArrowDown, stringResource(R.string.tv_link_down), Modifier.align(Alignment.BottomCenter), press(TvKey.DOWN))
            // Left and right stay where they are on a remote, in every language.
            @Suppress("DEPRECATION")
            HeldButton(Icons.Default.KeyboardArrowLeft, stringResource(R.string.tv_link_left), Modifier.align(androidx.compose.ui.AbsoluteAlignment.CenterLeft), press(TvKey.LEFT))
            @Suppress("DEPRECATION")
            HeldButton(Icons.Default.KeyboardArrowRight, stringResource(R.string.tv_link_right), Modifier.align(androidx.compose.ui.AbsoluteAlignment.CenterRight), press(TvKey.RIGHT))
            HeldButton(null, stringResource(R.string.tv_setup_badge_ok), Modifier.align(Alignment.Center).background(NuvioTheme.colors.TextPrimary.copy(alpha = 0.12f), CircleShape), press(TvKey.SELECT))
        }
        Row(Modifier.widthIn(max = 400.dp).fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            HeldButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), onPress = press(TvKey.BACK))
            if (now.kind != TvState.Kind.NOTHING) {
                SkipButton(now, forward = false, send)
                PlayPause(now, send = send)
                SkipButton(now, forward = true, send)
            }
            HeldButton(Icons.Default.Home, stringResource(R.string.nav_home), onPress = press(TvKey.HOME))
        }
        if (now.queue.isNotEmpty()) TvQueue(now.queue, send)
        DisconnectRow()
    }
}

/** The TV's queue of films and shows: its next title, and opened, all of them, to play now or take off. */
@Composable
private fun TvQueue(queue: List<QueuedTitle>, send: (PhoneSays) -> Unit) {
    var open by remember { mutableStateOf(false) }
    MobileSheetRow(queue.first().label(), above = stringResource(R.string.iptv_od_queue), onClick = { open = !open }) {
        Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, tint = NuvioTheme.colors.TextSecondary)
    }
    if (open) queue.forEach { title ->
        Row(Modifier.fillMaxWidth().padding(end = NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                MobileSheetRow(title.label(), onClick = { send(PhoneSays.Play(PlayOnTvRequest(PlayOnTvRequest.Kind.QUEUED, title.key))) }) {
                    Icon(Icons.Default.PlayArrow, null, tint = NuvioTheme.colors.TextSecondary)
                }
            }
            TapButton(Icons.Default.Close, stringResource(R.string.nutube_queue_remove)) { send(PhoneSays.Queue(title, add = false)) }
        }
    }
}

@Composable
private fun QueuedTitle.label(): String {
    val (season, episode) = shownEpisode
    return if (episode == null) name else "$name  •  ${stringResource(R.string.season_episode_format, season ?: 0, episode)}"
}

/** Back or on: to the song beside this one, or some seconds in a video. */
@Composable
internal fun SkipButton(now: TvState, forward: Boolean, send: (PhoneSays) -> Unit) {
    if (!now.canSkip) return
    val (icon, label) = when {
        now.kind == TvState.Kind.MUSIC -> if (forward) Icons.Default.SkipNext to R.string.now_playing_next else Icons.Default.SkipPrevious to R.string.now_playing_previous
        else -> if (forward) Icons.Default.FastForward to R.string.tv_link_forward else Icons.Default.FastRewind to R.string.tv_link_rewind
    }
    TapButton(icon, stringResource(label)) { send(PhoneSays.Skip(forward)) }
}

@Composable
internal fun PlayPause(now: TvState, size: Dp = BUTTON, filled: Boolean = false, send: (PhoneSays) -> Unit = { PhoneTvLink.send(it) }) =
    TapButton(if (now.playing) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(if (now.playing) R.string.now_playing_pause else R.string.now_playing_play), size, filled) { send(PhoneSays.Pause(now.playing)) }

@Composable
internal fun TapButton(icon: ImageVector, label: String, size: Dp = BUTTON, filled: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.size(size).clip(CircleShape).then(if (filled) Modifier.background(NuvioTheme.colors.TextPrimary) else Modifier).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center
) { Icon(icon, label, Modifier.size(if (filled) 34.dp else 28.dp), tint = if (filled) NuvioTheme.colors.Background else NuvioTheme.colors.TextPrimary) }

/** A button of the TV's remote: down as the finger lands and up as it lifts, repeating while it stays. No [icon]: its name shows. */
@Composable
private fun HeldButton(icon: ImageVector?, label: String, modifier: Modifier = Modifier, onPress: (KeyPhase) -> Unit) {
    val press by rememberUpdatedState(onPress)
    val haptics = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    Box(
        modifier.size(if (icon == null) 84.dp else BUTTON + 8.dp).clip(CircleShape).background(if (down) NuvioTheme.colors.TextPrimary.copy(alpha = 0.2f) else Color.Transparent)
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick { press(KeyPhase.DOWN); press(KeyPhase.UP); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    down = true
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    press(KeyPhase.DOWN)
                    var lifted = false
                    try {
                        coroutineScope {
                            val repeats = launch {
                                delay(viewConfiguration.longPressTimeoutMillis)
                                while (isActive) { press(KeyPhase.REPEAT); delay(REPEAT_MS) }
                            }
                            try { lifted = tryAwaitRelease() } finally { repeats.cancel() }
                        }
                    } finally {
                        down = false
                        press(if (lifted) KeyPhase.UP else KeyPhase.CANCEL)
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, null, tint = NuvioTheme.colors.TextPrimary, modifier = Modifier.size(28.dp))
        else Text(label, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
    }
}

private val BUTTON = 52.dp
/** Between repeats of a held button, as Android's own. */
private const val REPEAT_MS = 125L
