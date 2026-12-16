package com.nuvio.app.features.player.dualscreen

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
    Info("Info"),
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

internal fun lineupRows(): List<LineupRow> = buildList {
    val air = com.nuvio.app.features.thor.MyChannels.onAir.value
    val queue = com.nuvio.app.features.thor.MyChannels.data.value.queue
    com.nuvio.app.features.thor.MyChannels.upNextLabel()?.let { next ->
        add(LineupRow("Skip to next", next, action = "Skip") { com.nuvio.app.features.thor.MyChannels.skip() })
    }
    queue.forEachIndexed { index, item ->
        add(
            LineupRow(
                title = item.label,
                detail = if (index == 0) "Up Next · plays next" else "Up Next · #${index + 1}",
                image = item.poster,
                action = "Remove",
            ) { com.nuvio.app.features.thor.MyChannels.removeFromQueue(item.key) },
        )
    }
    if (air != null) {
        air.upcoming.forEach { slot ->
            add(LineupRow(slot.label, "Coming up on ${air.channelName}", image = slot.image))
        }
        add(LineupRow("Stop ${air.channelName}", "Turn the channel off; this video keeps playing", action = "Stop") {
            com.nuvio.app.features.thor.MyChannels.stop()
        })
    }
}

/** Tabs for what's playing: Live TV gets its channel list and guide, and no Info tab. */
internal fun tabsFor(state: DualScreenPlayerState?): List<RemoteTab> =
    if (state?.liveChannelKey != null) {
        // A game on this channel: its own tab first.
        listOfNotNull(
            RemoteTab.Game.takeIf { DualScreenSports.gameFor(state.liveChannelKey) != null },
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
            RemoteTab.Info,
            RemoteTab.Lineup.takeIf { com.nuvio.app.features.thor.MyChannels.takesOverNext() },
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
    add(MoreEntry("Speed " + formatSpeed(state.playbackSpeed), Icons.Rounded.Speed) { it.cycleSpeed() })
    add(MoreEntry(state.resizeModeLabel.ifBlank { "Resize" }, Icons.Rounded.Fullscreen) { it.cycleResizeMode() })
    val upscale = com.nuvio.app.features.player.AiUpscale.mode.value
    add(MoreEntry("AI Upscale", Icons.Rounded.AutoAwesome, upscale.label) { com.nuvio.app.features.player.AiUpscale.cycleMode() })
    add(MoreEntry("Diagnostics", Icons.Rounded.AutoAwesome, "What the Thor features are doing") { ThorDiagnostics.show() })
    val dubOn = com.nuvio.app.features.dub.DubEngine.enabled.value
    add(MoreEntry("AI English dub", Icons.Rounded.RecordVoiceOver, if (dubOn) "On" else "Off") { com.nuvio.app.features.dub.DubEngine.toggle() })
    if (dubOn) {
        add(MoreEntry("Dub voices", Icons.Rounded.RecordVoiceOver, com.nuvio.app.features.dub.DubEngine.quality.value.label) { com.nuvio.app.features.dub.DubEngine.cycleQuality() })
    }
    if (upscale != com.nuvio.app.features.player.AiUpscale.Mode.Off && state.canSwitchToLibmpv) {
        add(MoreEntry("Switch to libmpv", Icons.Rounded.AutoAwesome, "AI Upscale runs there") { it.switchToLibmpv() })
    }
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
    val cast = ThorCast.ui.value
    run {
        add(
            MoreEntry(
                if (cast.casting) "Stop casting" else "Cast to TV",
                Icons.Rounded.Cast,
                cast.deviceName ?: if (cast.connecting) "Connecting" else null,
            ) { if (cast.casting) ThorCast.stopCasting() else ThorCast.castOrPick() },
        )
        add(
            MoreEntry(
                "One player while on the TV",
                Icons.Rounded.Cast,
                if (DualScreenSettings.isOn(DualScreenSettings.Feature.OnePlayer)) "On" else "Off",
            ) { DualScreenFeatures.toggle(DualScreenSettings.Feature.OnePlayer) },
        )
        add(
            MoreEntry(
                "Ambilight while casting",
                Icons.Rounded.LightMode,
                if (DualScreenSettings.isOn(DualScreenSettings.Feature.CastMirror)) "On" else "Off",
            ) {
                DualScreenFeatures.toggle(DualScreenSettings.Feature.CastMirror)
                CastMirror.onSettingChanged()
            },
        )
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
    add(
        MoreEntry(
            "Who's on screen (beta)",
            Icons.Rounded.Face,
            if (DualScreenSettings.isOn(DualScreenSettings.Feature.OnScreenCast)) "On" else "Off",
        ) { DualScreenFeatures.toggle(DualScreenSettings.Feature.OnScreenCast) },
    )
    add(
        MoreEntry(
            "Prefer English dub",
            Icons.Rounded.Translate,
            com.nuvio.app.features.thor.DubPreference.mode.value.label,
        ) { com.nuvio.app.features.thor.DubPreference.cycle() },
    )
    add(MoreEntry("Battery saver", Icons.Rounded.Brightness6, DualScreenSettings.dimLabel()) { DualScreenSettings.cycleDimDelay() })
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
)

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
        // With the stick pointer showing, A taps where it points, anywhere in the app.
        if (code == KeyEvent.KEYCODE_BUTTON_A && event.action == KeyEvent.ACTION_DOWN && DualScreenInput.pointerActive()) {
            if (event.repeatCount == 0) DualScreenInput.clickAtPointer()
            consumedDownKeys += code
            return true
        }
        // Casting: the Thor's volume keys set the TV's volume.
        if (ThorCast.casting() && (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (event.action == KeyEvent.ACTION_DOWN) ThorCast.nudgeVolume(if (code == KeyEvent.KEYCODE_VOLUME_UP) 0.05f else -0.05f)
            return true
        }
        if (ThorCast.casting() && code == KeyEvent.KEYCODE_VOLUME_MUTE) {
            if (event.action == KeyEvent.ACTION_DOWN) ThorCast.toggleMute()
            return true
        }

        if (code !in HANDLED_KEYS) return false
        if (event.action == KeyEvent.ACTION_UP) return consumedDownKeys.remove(code)
        if (event.action != KeyEvent.ACTION_DOWN) return false

        // The radio on the bottom screen: L1 / R1 change station; media keys work too.
        if (DualScreenBridge.state.value == null && com.nuvio.app.features.radio.Radio.now.value != null) {
            val radioScreen = !RadioBottom.dashboard.value
            val used = when (code) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { if (event.repeatCount == 0) com.nuvio.app.features.radio.Radio.togglePause(); true }
                KeyEvent.KEYCODE_MEDIA_NEXT -> { if (event.repeatCount == 0) com.nuvio.app.features.radio.Radio.next(); true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { if (event.repeatCount == 0) com.nuvio.app.features.radio.Radio.previous(); true }
                KeyEvent.KEYCODE_BUTTON_R1 -> radioScreen.also { if (it && event.repeatCount == 0) com.nuvio.app.features.radio.Radio.next() }
                KeyEvent.KEYCODE_BUTTON_L1 -> radioScreen.also { if (it && event.repeatCount == 0) com.nuvio.app.features.radio.Radio.previous() }
                else -> false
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

        // AI dub's first-time note is open: A downloads and turns it on, B doesn't.
        if (com.nuvio.app.features.dub.DubEngine.intro.value) {
            val used = when (code) {
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER -> { if (event.repeatCount == 0) com.nuvio.app.features.dub.DubEngine.acceptIntro(); true }
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> { if (event.repeatCount == 0) com.nuvio.app.features.dub.DubEngine.dismissIntro(); true }
                else -> false
            }
            if (used) consumedDownKeys += code
            return used
        }

        // AI Upscale's battery note is open: A turns it on, B doesn't.
        if (com.nuvio.app.features.player.AiUpscale.notice.value) {
            val used = when (code) {
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER -> { if (event.repeatCount == 0) com.nuvio.app.features.player.AiUpscale.acceptNotice(); true }
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> { if (event.repeatCount == 0) com.nuvio.app.features.player.AiUpscale.declineNotice(); true }
                else -> false
            }
            if (used) consumedDownKeys += code
            return used
        }

        // Search open on the main screen: the controller types on the bottom-screen keyboard.
        // The TV list is open: the D-pad picks a TV.
        if (ThorCast.ui.value.picking) {
            val used = when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> { ThorCast.movePick(-1); true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { ThorCast.movePick(1); true }
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER -> { if (event.repeatCount == 0) ThorCast.choosePick(); true }
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> { ThorCast.closePicker(); true }
                else -> false
            }
            if (used) consumedDownKeys += code
            return used
        }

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

        val state = DualScreenBridge.state.value?.let(ThorCast::overlay) ?: return false
        val actions = ThorCast.actionsFor(DualScreenBridge.actions) ?: return false
        if (state.topPanelOpen) return false

        val repeat = event.repeatCount > 0
        val menu = remoteVisible && mutableUi.value.menuOpen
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
            KeyEvent.KEYCODE_BUTTON_L1 -> {
                if (state.liveChannelKey != null) {
                    if (!repeat) DualScreenLiveTv.neighbor(state.liveChannelKey, -1)?.let { actions.switchLiveChannel(it.key) }
                } else {
                    actions.seekBy(-SEEK_LONG_MS)
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_R1 -> {
                if (state.liveChannelKey != null) {
                    if (!repeat) DualScreenLiveTv.neighbor(state.liveChannelKey, 1)?.let { actions.switchLiveChannel(it.key) }
                } else {
                    actions.seekBy(SEEK_LONG_MS)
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
        RemoteTab.Info, RemoteTab.Game -> 0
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
            RemoteTab.Info, RemoteTab.Game -> Unit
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
        KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_SELECT,
    )
}
