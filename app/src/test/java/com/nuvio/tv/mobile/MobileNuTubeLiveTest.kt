package com.nuvio.tv.mobile

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.screens.player.PlaybackTimelineState
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerUiState
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import com.nuvio.tv.ui.screens.player.StreamInfoData
import com.nuvio.tv.ui.screens.player.StreamInfoOverlay
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.LocalNuTubeUpright
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A live nuTube video's buttons, and Stream Info, on a phone. MENU_SHOTS=<folder> saves pictures of them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MobileNuTubeLiveTest {
    @get:Rule val compose = createComposeRule()

    private val timeline = MutableStateFlow(PlaybackTimelineState())
    private val state = MutableStateFlow(PlayerUiState(title = "A live video", isLive = true, isPlaying = true))
    private val player = mockk<PlayerViewModel>(relaxed = true) {
        every { playbackTimeline } returns timeline
        every { uiState } returns state
    }

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Before fun phone() { MobileMode.phoneDevice = true }

    @After fun clear() { MobileMode.phoneDevice = false }

    private fun controls(name: String, windowMs: Long, behindMs: Long, upright: Boolean = true) {
        val edge = windowMs - 15_000L
        timeline.value = PlaybackTimelineState(currentPosition = edge - behindMs, duration = windowMs, isLive = true, liveEdgeMs = edge)
        state.value = state.value.copy(liveCanGoBack = timeline.value.canGoBack)
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalNuTubeUpright provides upright) {
                    Box((if (upright) Modifier.fillMaxWidth().aspectRatio(16f / 9f) else Modifier.fillMaxSize()).background(NuvioTheme.colors.Secondary)) {
                        val now by state.collectAsState()
                        MobileNuTubeControls(
                            now, player, true, "A channel", false, false, false,
                            MobileNuTubeActions({}, null, null, null, {}, {}, {}, null, {}, {}, false, null, {}),
                            emptyList(), FocusRequester(), FocusRequester(), {}
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.picture(name)
        compose.assertTapsFit()
    }

    @Test fun `the less used rows of the gear's menu are behind More`() {
        compose.setContent {
            NuvioTheme {
                val menu = nuTubeMenu(
                    state.value, false, true, false, com.nuvio.tv.youtube.NuTubeRepeat.NEXT, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}
                )
                val names = menu.associate { it.label to it.rare }
                assertEquals(true, names[text(R.string.cd_stream_info)])
                assertEquals(true, names[text(R.string.cd_open_external_player)])
                assertEquals(false, names[text(R.string.nutube_quality)])
                // Upright it is in the page's own menu; the sound alone has a button.
                assertEquals(null, names[text(R.string.nutube_label_channel_hide)])
                assertEquals(null, names[text(R.string.nutube_label_background_audio)])
            }
        }
        compose.waitForIdle()
    }

    @Test fun `the small window follows its setting`() {
        val app = RuntimeEnvironment.getApplication()
        assertEquals(listOf(true, true), listOf(PhonePip.onLeaving(app), PhonePip.button(app)))
        PhonePip.setMode(app, PhonePip.Mode.BUTTON)
        assertEquals(listOf(false, true), listOf(PhonePip.onLeaving(app), PhonePip.button(app)))
        PhonePip.setMode(app, PhonePip.Mode.OFF)
        assertEquals(listOf(false, false), listOf(PhonePip.onLeaving(app), PhonePip.button(app)))
    }

    private fun bar(there: Boolean) = compose.onNodeWithContentDescription(text(R.string.cd_seek_bar)).run { if (there) assertExists() else assertDoesNotExist() }

    private fun goLive(there: Boolean) = compose.onNodeWithText(text(R.string.mpb_go_live)).run { if (there) assertExists() else assertDoesNotExist() }

    @Test fun `at the live edge there is no bar and no time`() {
        controls("live edge", windowMs = 30_000, behindMs = -3_000)
        bar(false)
        goLive(false)
        compose.onNodeWithText("0:", substring = true).assertDoesNotExist()
    }

    @Test fun `a stream that keeps hours is as plain while it is live`() {
        controls("live edge long", windowMs = 7_200_000, behindMs = 0)
        bar(false)
        goLive(false)
    }

    @Test fun `paused on a short stream there is only the way back to live`() {
        controls("live paused", windowMs = 30_000, behindMs = 14_000)
        bar(false)
        compose.onNodeWithText(text(R.string.mpb_go_live)).performClick()
        verify { player.onEvent(PlayerEvent.OnGoLive) }
    }

    @Test fun `gone back in, the bar says where you are`() {
        controls("live behind", windowMs = 14_400_000, behindMs = 4_350_000)
        bar(true)
        goLive(true)
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun `gone back in, sideways`() {
        controls("live behind sideways", windowMs = 14_400_000, behindMs = 4_350_000, upright = false)
        bar(true)
    }

    private val info = StreamInfoData(
        addonName = "nuTube", playerEngine = "ExoPlayer", videoCodec = "AV1", videoWidth = 1920, videoHeight = 1080, videoFrameRate = 60f,
        videoBitrate = 3_100_000, audioCodec = "Opus", audioChannels = "Stereo", audioSampleRate = 48_000, audioLanguage = "en",
        subtitleName = "English (Automatic Captions)", subtitleCodec = "WebVTT", subtitleLanguage = "en", subtitleSource = "Embedded",
    )

    private fun streamInfo(name: String, upright: Boolean, data: StreamInfoData = info) {
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalNuTubeUpright provides upright) {
                    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                        StreamInfoOverlay(true, {}, data, hudEnabled = true, hudButtonShown = true, onToggleHud = {}, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.picture(name)
        // One line each: a word squeezed to a letter a line is many times as tall.
        val label = compose.onNodeWithText(text(R.string.stream_info_sample_rate)).fetchSemanticsNode().size
        compose.onAllNodes(androidx.compose.ui.test.hasText(text(R.string.stream_info_language))).fetchSemanticsNodes().forEach {
            assertTrue("Language is ${it.size} beside $label", it.size.height <= label.height && it.size.width > it.size.height)
        }
    }

    @Test fun `Stream Info fits an upright phone`() = streamInfo("info upright", upright = true)

    @Test fun `Stream Info of a film with a long name fits an upright phone`() = streamInfo(
        "info upright film", upright = true,
        info.copy(filename = "A.Very.Long.Film.Name.2026.2160p.WEB-DL.DDP5.1.Atmos.DV.HDR.H.265-GROUP.mkv", fileSize = 24_000_000_000L, streamName = "4K Web", streamDescription = "A long description of the stream that goes on")
    )

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun `Stream Info fits a phone held sideways`() = streamInfo("info sideways", upright = false)
}
