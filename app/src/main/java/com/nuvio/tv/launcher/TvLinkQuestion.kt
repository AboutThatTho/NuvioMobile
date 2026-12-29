package com.nuvio.tv.launcher

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.core.tvlink.TvLinkHost.Answer
import com.nuvio.tv.livetv.ui.LiveTvFullscreen
import com.nuvio.tv.livetv.ui.spokenTap
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.components.NuvioButtonLook
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionRow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/** Asks about a new phone on top of whatever is on the TV's screen. */
@Composable
internal fun BoxScope.TvLinkQuestionHost(nav: NavHostController) {
    val asking = TvLinkHost.asking.collectAsStateWithLifecycle().value ?: return
    val page = nav.currentBackStackEntryAsState().value?.destination?.route
    val liveTv by LiveTvFullscreen.active.collectAsState()
    val view = LocalView.current
    // With a menu open, or Shorts, the page isn't the top window: only another window gets over it.
    val pageOnTop = remember(asking) { view.hasWindowFocus() }
    if (pageOnTop && (liveTv || page?.startsWith("player/") == true || page in LIVE_PLAYERS)) TvLinkQuestionOverVideo(asking.name, asking.code, TvLinkHost::answer)
    else TvLinkQuestion(asking.name, asking.code, TvLinkHost::answer)
}

private val LIVE_PLAYERS = setOf(Screen.LiveTvPlayer.route, Screen.LiveTvMultiview.route, Screen.SportsMultiview.route)

/** Asks the person at the TV whether a phone may play here. [code] is on that phone too. */
@Composable
internal fun TvLinkQuestion(phone: String, code: String, onAnswer: (Answer) -> Unit) {
    val no = remember { FocusRequester() }
    LaunchedEffect(Unit) { no.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = { onAnswer(Answer.NOT_NOW) }, title = "") {
        QuestionText(phone, code)
        SettingsDialogActionRow {
            SettingsDialogActionButton(stringResource(R.string.tv_link_dont_allow), { onAnswer(Answer.DONT_ALLOW) }, modifier = Modifier.focusRequester(no))
            SettingsDialogActionButton(stringResource(R.string.tv_link_allow), { onAnswer(Answer.ALLOW) }, primary = true)
        }
    }
}

/**
 * The same over a video that fills the screen. Not a dialog, which is a window of its own that dims the video: on a
 * Shield the video turned choppy as it opened, and it was behind the video (2026-12-29). Drawn in the player's own window, as its buttons are, and without taking
 * the player's highlight: the remote's keys come from [TvLinkQuestionKeys].
 */
@Composable
internal fun BoxScope.TvLinkQuestionOverVideo(phone: String, code: String, onAnswer: (Answer) -> Unit) {
    val allowKey = if (LocalLayoutDirection.current == LayoutDirection.Rtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
    DisposableEffect(phone, code) {
        TvLinkQuestionKeys.open(allowKey, onAnswer)
        onDispose { TvLinkQuestionKeys.close() }
    }
    val shape = RoundedCornerShape(NuvioTheme.skin.parts.dialogCorner)
    Column(
        Modifier.align(Alignment.Center).width(520.dp)
            .background(NuvioTheme.colors.Background, shape) // A theme's panel may be see-through, and a video is too busy for that
            .skinPanel(shape, kind = SkinPanelKind.RESTING)
            .padding(NuvioTheme.skin.parts.panelRoom),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        QuestionText(phone, code)
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            Choice(R.string.tv_link_dont_allow, lit = !TvLinkQuestionKeys.onAllow) { onAnswer(Answer.DONT_ALLOW) }
            Choice(R.string.tv_link_allow, lit = TvLinkQuestionKeys.onAllow) { onAnswer(Answer.ALLOW) }
        }
    }
}

@Composable
private fun Choice(label: Int, lit: Boolean, onPick: () -> Unit) = NuvioButtonLook(
    stringResource(label), focused = lit,
    modifier = Modifier.mobileTap(onClick = onPick).spokenTap(Role.Button, onTap = onPick).semantics {
        selected = lit
        if (lit) liveRegion = LiveRegionMode.Polite // The highlight isn't Compose's focus, so the screen reader is told
    }
)

@Composable
private fun QuestionText(phone: String, code: String) {
    // Not the dialog's own title, which is one line: a phone's name can be long.
    Text(stringResource(R.string.tv_link_ask_title, phone), Modifier.spokenHeading(), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
    Text(stringResource(R.string.tv_link_ask_text), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
    Text(code, style = MaterialTheme.typography.displaySmall, color = NuvioTheme.colors.TextPrimary)
}

/** The remote's arrows, OK and Back while [TvLinkQuestionOverVideo] shows; the video gets the rest, such as Pause and the volume. */
internal object TvLinkQuestionKeys {
    /** A press meant for the video as the question came up doesn't answer it. */
    private const val SETTLE_MS = 700L

    var onAllow by mutableStateOf(false)
        private set
    private var answer: ((Answer) -> Unit)? = null
    private var openedAt = 0L
    private var allowKey = 0
    /** The key held down here. Its release is kept from the video also when the question has gone. */
    private var pressed = 0

    /** [allowKey]: the arrow towards Allow. */
    fun open(allowKey: Int, onAnswer: (Answer) -> Unit) {
        this.allowKey = allowKey
        answer = onAnswer
        onAllow = false
        openedAt = SystemClock.uptimeMillis()
    }

    fun close() { answer = null }

    fun onKey(event: KeyEvent): Boolean {
        val key = event.keyCode
        val up = event.action == KeyEvent.ACTION_UP
        if (up && pressed != 0 && pressed == key) {
            pressed = 0
            if (!event.isCanceled && event.downTime - openedAt >= SETTLE_MS) when (key) {
                KeyEvent.KEYCODE_BACK -> answer?.invoke(Answer.NOT_NOW)
                in OK -> answer?.invoke(if (onAllow) Answer.ALLOW else Answer.DONT_ALLOW)
            }
            return true
        }
        if (!up && event.repeatCount == 0) pressed = 0
        if (answer == null) return pressed != 0 && pressed == key // The rest of a press that began here
        if (key !in OK && key !in ARROWS && key != KeyEvent.KEYCODE_BACK) return false
        if (up || event.repeatCount > 0) return pressed == key // One that began before the question is still the video's
        pressed = key
        if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) onAllow = key == allowKey
        return true
    }

    private val OK = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A)
    private val ARROWS = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)
}
