package com.nuvio.tv.thor.ds

import android.view.KeyEvent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.automirrored.rounded.Toc
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal enum class RemoteTab(val label: String) {
    Game("Game"),
    Channels("Channels"),
    Guide("Guide"),
    Subtitles("Subtitles"),
    Audio("Audio"),
    Episodes("Episodes"),
    Info("Info"),
    Theater("Theater"),
    Lineup("Up next"),
    More("More"),
}

/** A row of the "Up next" tab: what's coming on the channel or in Up Next, and what you can do. */
internal data class LineupRow(
    val title: String,
    val detail: String? = null,
    val image: String? = null,
    val action: String? = null,
    val run: (() -> Unit)? = null,
)

internal fun lineupRows(): List<LineupRow> = emptyList()

/** Tabs for what's playing: Live TV gets its channel list and guide, and no Info tab. */
internal fun tabsFor(state: DualScreenPlayerState?): List<RemoteTab> =
    if (state?.liveChannelKey != null) {
        // A game on this channel: its own tab first.
        listOfNotNull(
            RemoteTab.Channels,
            RemoteTab.Guide,
            RemoteTab.Subtitles,
            RemoteTab.Audio,
            RemoteTab.More,
        )
    } else {
        listOfNotNull(
            RemoteTab.Subtitles,
            RemoteTab.Audio,
            RemoteTab.Episodes.takeIf { state?.hasEpisodes == true },
            RemoteTab.Info,
            RemoteTab.More,
        )
    }

internal data class MoreEntry(
    val label: String,
    val icon: ImageVector,
    val detail: String? = null,
    val run: (DualScreenPlayerActions) -> Unit,
)

private const val SUBTITLE_NUDGE_MS = 250

/** The More tab's buttons, in reading order; shared by touch and the controller. */
internal fun moreEntries(state: DualScreenPlayerState): List<MoreEntry> = buildList {
    add(
        MoreEntry("Ambilight", Icons.Rounded.LightMode, if (Ambilight.enabled.value) "On" else "Off") { Ambilight.toggle() },
    )
    // Watch Together: the code to read out, who controls playback, leaving; or starting one.
    val party = com.nuvio.tv.thor.ThorHub.party()
    val partyRepo = ThorData.deps()?.partyRepository()
    if (party != null && partyRepo != null) {
        add(MoreEntry("Theater", Icons.Rounded.Groups, "${party.members.size} watching") { CinemaView.openTheater() })
        add(MoreEntry("Theater motion", Icons.Rounded.Groups, com.nuvio.tv.thor.theater.TheaterPrefs.motion.value.label) { com.nuvio.tv.thor.theater.TheaterPrefs.cycleMotion() })
        add(MoreEntry("Party code " + com.nuvio.tv.core.party.formatPartyCode(party.code), Icons.Rounded.Groups) { })
        if (party.isHost) {
            add(MoreEntry("Only I control playback", Icons.Rounded.Lock, if (party.hostOnly) "On" else "Off") { partyRepo.setHostOnly(!party.hostOnly) })
        }
        add(MoreEntry(if (party.isHost) "End watch party" else "Leave watch party", Icons.AutoMirrored.Rounded.Logout) {
            if (party.isHost) partyRepo.end() else partyRepo.leave()
        })
    } else if (state.liveChannelKey == null && partyRepo?.canUse?.value == true) {
        add(MoreEntry("Start a watch party", Icons.Rounded.Groups, "Friends join with a code") { it.openPartyPanel() })
    }
    add(MoreEntry("Speed " + formatSpeed(state.playbackSpeed), Icons.Rounded.Speed) { it.cycleSpeed() })
    add(MoreEntry(state.resizeModeLabel.ifBlank { "Resize" }, Icons.Rounded.Fullscreen) { it.cycleResizeMode() })
    if (!state.subtitlesOff) {
        val delay = formatDelay(state.subtitleDelayMs)
        add(MoreEntry("Subs earlier", Icons.Rounded.FastRewind, delay) { it.nudgeSubtitleDelay(-SUBTITLE_NUDGE_MS) })
        add(MoreEntry("Subs later", Icons.Rounded.FastForward, delay) { it.nudgeSubtitleDelay(SUBTITLE_NUDGE_MS) })
    }
    add(
        MoreEntry(
            "Ring effects",
            Icons.Rounded.Bolt,
            if (DualScreenSettings.isOn(DualScreenSettings.Feature.RingEffects)) "On" else "Off",
        ) { DualScreenFeatures.toggle(DualScreenSettings.Feature.RingEffects) },
    )
    val thunderOn = DualScreenSettings.isOn(DualScreenSettings.Feature.Thunder)
    add(MoreEntry("4D Rumble", Icons.Rounded.Vibration, if (thunderOn) "On" else "Off") {
        DualScreenFeatures.toggle(DualScreenSettings.Feature.Thunder)
    })
    if (thunderOn) {
        add(MoreEntry("Rumble strength", Icons.Rounded.Vibration, DualScreenSettings.thunderStrengthLabel()) {
            DualScreenSettings.cycleThunderStrength()
        })
    }
    add(
        MoreEntry(
            "Bottom screen style",
            Icons.Rounded.LightMode,
            if (DualScreenSettings.isOn(DualScreenSettings.Feature.AmbientMode)) "Ambient" else "Glow",
        ) { DualScreenFeatures.toggle(DualScreenSettings.Feature.AmbientMode) },
    )
    add(
        MoreEntry(
            "Ambilight colours",
            Icons.Rounded.LightMode,
            if (DualScreenSettings.isOn(DualScreenSettings.Feature.VividColors)) "Vivid" else "Natural",
        ) { DualScreenFeatures.toggle(DualScreenSettings.Feature.VividColors) },
    )
    add(
        MoreEntry(
            "Screen light",
            Icons.Rounded.LightMode,
            if (DualScreenSettings.isOn(DualScreenSettings.Feature.ScreenVivid)) "Vivid" else "Natural",
        ) { DualScreenFeatures.toggle(DualScreenSettings.Feature.ScreenVivid) },
    )
    add(MoreEntry("Light test strip", Icons.Rounded.LightMode, if (ScreenLightDebug.on) "On" else "Off") { ScreenLightDebug.on = !ScreenLightDebug.on })
    if (ScreenLightDebug.on) add(MoreEntry("Copy light log", Icons.Rounded.LightMode) { Ambilight.copyLightLog() })
    add(
        MoreEntry(
            "4D lighting",
            Icons.Rounded.Bolt,
            if (DualScreenSettings.isOn(DualScreenSettings.Feature.FourDLighting)) "On" else "Off",
        ) { DualScreenFeatures.toggle(DualScreenSettings.Feature.FourDLighting) },
    )
    add(
        MoreEntry(
            "Room-aware rings",
            Icons.Rounded.Brightness6,
            if (DualScreenSettings.isOn(DualScreenSettings.Feature.AdaptiveRings)) "On" else "Off",
        ) { DualScreenFeatures.toggle(DualScreenSettings.Feature.AdaptiveRings) },
    )
    add(
        MoreEntry(
            "Ring white balance",
            Icons.Rounded.LightMode,
            if (WhiteBalance.isSet()) "Set" else "Not set",
        ) { WhiteBalance.start() },
    )
    add(
        MoreEntry(
            "Ring light setup",
            Icons.Rounded.LightMode,
            if (RingSetup.isSetUp()) "Done" else "Not set",
        ) { RingSetup.start() },
    )
    add(MoreEntry("Battery saver", Icons.Rounded.Brightness6, DualScreenSettings.dimLabel()) { DualScreenSettings.cycleDimDelay() })
    add(MoreEntry("Text & buttons", Icons.Rounded.Fullscreen, DualScreenSettings.uiScaleLabel()) { DualScreenSettings.cycleUiScale() })
    if (state.hasEpisodes) add(MoreEntry("Episodes", Icons.AutoMirrored.Rounded.ListAlt) { it.openEpisodes() })
    if (state.hasSources) add(MoreEntry("Sources", Icons.Default.Layers) { it.openSources() })
    if (state.hasChapters) add(MoreEntry("Chapters", Icons.AutoMirrored.Rounded.Toc) { it.openChapters() })
    add(MoreEntry("Exit player", Icons.AutoMirrored.Rounded.ArrowBack) { it.exitPlayer() })
}

internal fun formatSpeed(speed: Float): String {
    val rounded = kotlin.math.round(speed * 100f) / 100f
    val text = if (rounded % 1f == 0f) rounded.toInt().toString() else rounded.toString().trimEnd('0')
    return text + "x"
}

internal fun formatDelay(delayMs: Int): String {
    if (delayMs == 0) return "In sync"
    val seconds = kotlin.math.abs(delayMs) / 1000f
    val text = if (seconds % 1f == 0f) seconds.toInt().toString() else "%.2f".format(seconds).trimEnd('0').trimEnd('.')
    return (if (delayMs > 0) "+" else "−") + text + "s"
}

/** What the controller is doing on the bottom screen. */
internal data class GamepadUi(
    val menuOpen: Boolean = false,
    val tab: RemoteTab = RemoteTab.Subtitles,
    val index: Int = 0,
    val blanked: Boolean = false,
    /** The Live TV group shown in the Channels and Guide tabs (null: the playing channel's group). */
    val liveGroupId: String? = null,
    /** The theater's emote bar (Y, like the Xbox 360's movie parties): the highlighted emote, or -1 when closed. */
    val emoteIndex: Int = -1,
)

/** What the theater does with the controller's emote bar (set while the Theater tab is showing). */
internal object TheaterControls {
    /** Emotes in the bar: the party's reactions, then popcorn. */
    const val COUNT = 7
    @Volatile var onEmote: ((Int) -> Unit)? = null
}

/**
 * Maps the AYN Thor's buttons (or any gamepad) to the player while the dual-screen remote
 * is active. Called from both the main window and the bottom-screen window, so the buttons
 * work whichever screen was touched last.
 *
 * Playback: A / Start play-pause · D-pad left/right ±10s (hold to repeat) · L1/R1 ±30s ·
 * X skip intro, or next episode · Y subtitles on/off · Select bottom screen dark/wake ·
 * D-pad up/down opens the bottom-screen menu.
 * Menu: up/down move · left/right change tab · A choose · B close.
 */
internal object DualScreenGamepad {
    private const val SEEK_SHORT_MS = 10_000L
    private const val SEEK_LONG_MS = 30_000L

    private val mutableUi = MutableStateFlow(GamepadUi())
    val ui: StateFlow<GamepadUi> = mutableUi.asStateFlow()

    /** Last time any controller button was pressed; wakes a dimmed second screen. */
    private val mutableLastButtonPress = MutableStateFlow(0L)
    val lastButtonPress: StateFlow<Long> = mutableLastButtonPress.asStateFlow()

    /** Whether the remote is on screen; the menu only exists while it is. */
    @Volatile
    var remoteVisible: Boolean = false
        set(value) {
            field = value
            if (!value) mutableUi.update { it.copy(menuOpen = false, blanked = false) }
        }

    private var lastSubtitleKey: String? = null
    private val consumedDownKeys = mutableSetOf<Int>()

    fun selectTab(tab: RemoteTab) = mutableUi.update { it.copy(tab = tab, index = 0) }

    fun selectLiveGroup(groupId: String?) = mutableUi.update { it.copy(liveGroupId = groupId, index = 0) }

    fun closeMenu() = mutableUi.update { it.copy(menuOpen = false) }

    fun setBlanked(blanked: Boolean) = mutableUi.update { it.copy(blanked = blanked) }

    /** Points the controller highlight at a row the user touched, so the two stay in step. */
    fun touched(tab: RemoteTab, index: Int) = mutableUi.update { it.copy(tab = tab, index = index) }

    fun handle(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (event.action == KeyEvent.ACTION_DOWN) mutableLastButtonPress.value = android.os.SystemClock.uptimeMillis()
        // Cinema view: B leaves it.
        // The theater: B steps back (emote bar, chat, My look, cinema view, then out); A shows cinema view's buttons.
        if (CinemaView.on.value && (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK)) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                when {
                    mutableUi.value.emoteIndex >= 0 -> mutableUi.update { it.copy(emoteIndex = -1) }
                    com.nuvio.tv.thor.theater.TheaterUi.back() -> Unit
                    !CinemaView.docked.value && com.nuvio.tv.thor.ThorHub.inParty() -> CinemaView.openTheater()
                    else -> CinemaView.close()
                }
            }
            return true
        }
        if (CinemaView.on.value && !CinemaView.docked.value && code == KeyEvent.KEYCODE_BUTTON_A && mutableUi.value.emoteIndex < 0 &&
            !com.nuvio.tv.thor.theater.TheaterUi.picking.value && !com.nuvio.tv.thor.theater.TheaterUi.chat.value && !com.nuvio.tv.thor.theater.TheaterUi.editing.value
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) CinemaView.showControls()
            return true
        }
        // Touch locked: Select unlocks it (as well as holding a finger on the screen).
        if (code == KeyEvent.KEYCODE_BUTTON_SELECT && DualScreenSettings.touchLocked.value) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) DualScreenSettings.setTouchLocked(false)
            return true
        }
        // With the stick pointer showing, A taps where it points, anywhere in the app.
        if (code == KeyEvent.KEYCODE_BUTTON_A && event.action == KeyEvent.ACTION_DOWN && DualScreenInput.pointerActive()) {
            if (event.repeatCount == 0) DualScreenInput.clickAtPointer()
            consumedDownKeys += code
            return true
        }
        if (code !in HANDLED_KEYS) return false
        if (event.action == KeyEvent.ACTION_UP) return consumedDownKeys.remove(code)
        if (event.action != KeyEvent.ACTION_DOWN) return false

        // The theater filling the bottom screen (whether or not anything plays): Y opens the emote bar (◀ ▶ pick, A
        // sends; popcorn then picks a friend); otherwise the layer on top gets the key: popcorn's target, the
        // theater's buttons, chat's quick replies, My look. Anything left over still reaches the player.
        if (CinemaView.on.value) {
            val ui = com.nuvio.tv.thor.theater.TheaterUi
            val repeat = event.repeatCount > 0
            val bar = mutableUi.value.emoteIndex >= 0
            val dpad = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
            val used = when {
                code == KeyEvent.KEYCODE_BUTTON_Y && !ui.chat.value && !ui.editing.value && TheaterControls.onEmote != null -> {
                    if (!repeat) { ui.picking.value = false; mutableUi.update { it.copy(emoteIndex = if (bar) -1 else 0) } }
                    true
                }
                bar && code == KeyEvent.KEYCODE_DPAD_LEFT -> { mutableUi.update { it.copy(emoteIndex = (it.emoteIndex - 1).mod(TheaterControls.COUNT)) }; true }
                bar && code == KeyEvent.KEYCODE_DPAD_RIGHT -> { mutableUi.update { it.copy(emoteIndex = (it.emoteIndex + 1).mod(TheaterControls.COUNT)) }; true }
                bar && (code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_DPAD_CENTER) -> {
                    if (!repeat) {
                        val index = mutableUi.value.emoteIndex
                        if (index == TheaterControls.COUNT - 1) mutableUi.update { it.copy(emoteIndex = -1) } // popcorn: now pick a friend
                        TheaterControls.onEmote?.invoke(index)
                    }
                    true
                }
                repeat && !dpad -> code in consumedDownKeys
                else -> ui.keys?.invoke(code) == true
            }
            if (used) {
                consumedDownKeys += code
                return true
            }
        }

        // A title's trailer playing full screen: A plays the title, X pauses the trailer.
        val detailActions = DualScreenDetailBridge.actions
        if (DualScreenDetailBridge.state.value != null && detailActions != null) {
            val used = when (code) {
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_DPAD_CENTER -> {
                    if (event.repeatCount == 0) detailActions.play()
                    true
                }
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (event.repeatCount == 0) detailActions.toggleTrailer()
                    true
                }
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                    if (event.repeatCount == 0) detailActions.closeTrailer()
                    true
                }
                else -> false
            }
            if (used) consumedDownKeys += code
            return used
        }

        // Search open on the main screen: the controller types on the bottom-screen keyboard.
        if (DualScreenKeyboard.visible()) {
            val typing = DualScreenKeyboard.ui.value.controllerTyping
            val repeating = event.repeatCount > 0
            val used = when (code) {
                KeyEvent.KEYCODE_BUTTON_START -> {
                    if (!repeating) DualScreenKeyboard.setControllerTyping(!typing)
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP -> typing.also { if (it) DualScreenKeyboard.move(-1, 0) }
                KeyEvent.KEYCODE_DPAD_DOWN -> typing.also { if (it) DualScreenKeyboard.move(1, 0) }
                KeyEvent.KEYCODE_DPAD_LEFT -> typing.also { if (it) DualScreenKeyboard.move(0, -1) }
                KeyEvent.KEYCODE_DPAD_RIGHT -> typing.also { if (it) DualScreenKeyboard.move(0, 1) }
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER ->
                    typing.also { if (it && !repeating) DualScreenKeyboard.pressHighlighted() }
                KeyEvent.KEYCODE_BUTTON_X -> typing.also { if (it) DualScreenKeyboard.backspace() }
                KeyEvent.KEYCODE_BUTTON_Y -> typing.also { if (it && !repeating) DualScreenKeyboard.space() }
                KeyEvent.KEYCODE_BUTTON_B -> if (DualScreenKeyboard.editing.value != null) {
                    if (!repeating) DualScreenKeyboard.cancelEditing()
                    true
                } else {
                    typing.also { if (it && !repeating) DualScreenKeyboard.setControllerTyping(false) }
                }
                else -> false
            }
            if (used) consumedDownKeys += code
            return used
        }

        val state = DualScreenBridge.state.value ?: return false
        val actions = DualScreenBridge.actions ?: return false
        if (state.topPanelOpen) return false

        val repeat = event.repeatCount > 0
        val menu = remoteVisible && mutableUi.value.menuOpen
        // The theater's emote bar: Y opens it, left / right pick, A sends, B closes.
        if (remoteVisible && (mutableUi.value.tab == RemoteTab.Theater || CinemaView.on.value) && TheaterControls.onEmote != null) {
            val open = mutableUi.value.emoteIndex >= 0
            val used = when {
                code == KeyEvent.KEYCODE_BUTTON_Y -> {
                    if (!repeat) mutableUi.update { it.copy(emoteIndex = if (open) -1 else 0) }
                    true
                }
                !open -> false
                code == KeyEvent.KEYCODE_DPAD_LEFT -> { mutableUi.update { it.copy(emoteIndex = (it.emoteIndex - 1).mod(TheaterControls.COUNT)) }; true }
                code == KeyEvent.KEYCODE_DPAD_RIGHT -> { mutableUi.update { it.copy(emoteIndex = (it.emoteIndex + 1).mod(TheaterControls.COUNT)) }; true }
                code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_DPAD_CENTER -> {
                    if (!repeat) TheaterControls.onEmote?.invoke(mutableUi.value.emoteIndex)
                    true
                }
                code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK -> {
                    mutableUi.update { it.copy(emoteIndex = -1) }
                    true
                }
                else -> false
            }
            if (used) {
                consumedDownKeys += code
                return true
            }
        }
        // Live TV keeps its own D-pad (channel up / down, the guide) unless the bottom-screen menu is open.
        if (state.liveChannelKey != null && !menu && code in LIVE_OWN_KEYS) return false
        val consumed = when (code) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER -> {
                if (!repeat) {
                    if (menu) activateFocused(state, actions) else actions.togglePlayback()
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_START,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (!repeat) actions.togglePlayback()
                true
            }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                if (menu) {
                    closeMenu()
                    true
                } else {
                    false
                }
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (menu) {
                    if (!repeat) moveTab(-1, state)
                } else {
                    actions.seekBy(-SEEK_SHORT_MS)
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (menu) {
                    if (!repeat) moveTab(1, state)
                } else {
                    actions.seekBy(SEEK_SHORT_MS)
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (!remoteVisible) {
                    false
                } else {
                    val step = if (code == KeyEvent.KEYCODE_DPAD_UP) -1 else 1
                    if (menu) moveFocus(step, state) else openMenu()
                    true
                }
            }
            // L1 / R1: 10 seconds (live TV: the channel); L2 / R2: the episode (a film: 30 seconds), as the remote shows.
            KeyEvent.KEYCODE_BUTTON_L1 -> {
                if (state.liveChannelKey != null) {
                    if (!repeat) DualScreenLiveTv.neighbor(state.liveChannelKey, -1)?.let { actions.switchLiveChannel(it.key) }
                } else {
                    actions.seekBy(-SEEK_SHORT_MS)
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_R1 -> {
                if (state.liveChannelKey != null) {
                    if (!repeat) DualScreenLiveTv.neighbor(state.liveChannelKey, 1)?.let { actions.switchLiveChannel(it.key) }
                } else {
                    actions.seekBy(SEEK_SHORT_MS)
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2 -> {
                val dir = if (code == KeyEvent.KEYCODE_BUTTON_R2) 1 else -1
                if (state.liveChannelKey == null) {
                    if (state.hasEpisodes) { if (!repeat) episodeStep(dir, state, actions) } else actions.seekBy(dir * SEEK_LONG_MS)
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_X -> {
                if (!repeat) {
                    when {
                        state.skipLabel != null -> actions.skip()
                        state.nextEpisodeLabel != null -> actions.playNextEpisode()
                        state.liveChannelKey != null ->
                            DualScreenLiveTv.previousChannelKey(state.liveChannelKey)?.let(actions::switchLiveChannel)
                    }
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                if (!repeat) toggleSubtitles(state, actions)
                true
            }
            KeyEvent.KEYCODE_BUTTON_SELECT -> {
                if (!repeat && remoteVisible) mutableUi.update { it.copy(blanked = !it.blanked, menuOpen = false) }
                remoteVisible
            }
            else -> false
        }
        if (consumed) consumedDownKeys += code
        return consumed
    }

    private fun openMenu() = mutableUi.update { it.copy(menuOpen = true, blanked = false) }

    private fun moveTab(step: Int, state: DualScreenPlayerState) = mutableUi.update { current ->
        val tabs = tabsFor(state)
        val position = tabs.indexOf(current.tab).coerceAtLeast(0)
        val next = tabs[(position + step).mod(tabs.size)]
        current.copy(tab = next, index = 0)
    }

    private fun moveFocus(step: Int, state: DualScreenPlayerState) = mutableUi.update { current ->
        val count = rowCount(current.tab, state)
        if (count == 0) current else current.copy(index = (current.index + step).coerceIn(0, count - 1))
    }

    private fun rowCount(tab: RemoteTab, state: DualScreenPlayerState): Int = when (tab) {
        RemoteTab.Channels, RemoteTab.Guide ->
            DualScreenLiveTv.channelsFor(mutableUi.value.liveGroupId, state.liveChannelKey).size
        RemoteTab.Subtitles -> 1 + state.subtitleTracks.size
        RemoteTab.Audio -> state.audioTracks.size
        RemoteTab.Info, RemoteTab.Game, RemoteTab.Theater -> 0
        RemoteTab.Episodes -> EpisodesPick.shown(state).size
        RemoteTab.Lineup -> lineupRows().size
        RemoteTab.More -> moreEntries(state).size
    }

    private fun activateFocused(state: DualScreenPlayerState, actions: DualScreenPlayerActions) {
        val current = mutableUi.value
        val index = current.index.coerceIn(0, (rowCount(current.tab, state) - 1).coerceAtLeast(0))
        when (current.tab) {
            RemoteTab.Channels, RemoteTab.Guide -> {
                DualScreenLiveTv.channelsFor(current.liveGroupId, state.liveChannelKey)
                    .getOrNull(index)?.let { actions.switchLiveChannel(it.key) }
            }
            RemoteTab.Subtitles -> {
                if (index == 0) actions.selectSubtitle(null)
                else state.subtitleTracks.getOrNull(index - 1)?.let { actions.selectSubtitle(it.key) }
            }
            RemoteTab.Audio -> state.audioTracks.getOrNull(index)?.let { actions.selectAudio(it.key) }
            RemoteTab.Info, RemoteTab.Game, RemoteTab.Theater -> Unit
            RemoteTab.Episodes -> EpisodesPick.shown(state).getOrNull(index)?.let { actions.playEpisode(it.videoId) }
            RemoteTab.Lineup -> lineupRows().getOrNull(index)?.run?.invoke()
            RemoteTab.More -> moreEntries(state).getOrNull(index)?.run?.invoke(actions)
        }
    }

    private fun toggleSubtitles(state: DualScreenPlayerState, actions: DualScreenPlayerActions) {
        val selected = state.subtitleTracks.firstOrNull { it.selected }
        if (selected != null) {
            lastSubtitleKey = selected.key
            actions.selectSubtitle(null)
        } else {
            val target = lastSubtitleKey?.takeIf { key -> state.subtitleTracks.any { it.key == key } }
                ?: state.subtitleTracks.firstOrNull()?.key
                ?: return
            actions.selectSubtitle(target)
        }
    }

    private val LIVE_OWN_KEYS = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK,
    )

    private val HANDLED_KEYS = setOf(
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_BUTTON_L1,
        KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_L2,
        KeyEvent.KEYCODE_BUTTON_R2,
        KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_SELECT,
    )
}

/** The episode before or after the one playing (the previous one from its start; past the last, Up Next). */
internal fun episodeStep(dir: Int, state: DualScreenPlayerState, actions: DualScreenPlayerActions) {
    val list = state.episodes.sortedWith(compareBy({ it.season }, { it.episode }))
    val at = list.indexOfFirst { it.season == state.seasonNumber && it.episode == state.episodeNumber }
    val target = if (at >= 0) list.getOrNull(at + dir) else null
    when {
        target != null -> actions.playEpisode(target.videoId)
        dir > 0 -> actions.playNextEpisode()
        else -> actions.seekTo(0L)
    }
}
