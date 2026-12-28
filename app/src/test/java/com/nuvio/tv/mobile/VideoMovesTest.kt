package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.MovedVideo
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.core.tvlink.WatchedOnTv
import com.nuvio.tv.launcher.ArrivingPicture
import com.nuvio.tv.ui.screens.player.ControlButton
import com.nuvio.tv.ui.screens.player.MoveVideoButton
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.NuTubeUprightFrame
import com.nuvio.tv.youtube.nuTubeFullScreenDrag
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

private const val TV = "w960dp-h540dp-land-television-xhdpi"

/** A video going from the phone to the TV and back. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi", application = android.app.Application::class)
class VideoMovesTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)

    private val film = PlayOnTvRequest(PlayOnTvRequest.Kind.TITLE, "tt1", "The Lord of the Rings: The Fellowship of the Ring", "movie", movedAtMs = 61_000)
    private val episode = PlayOnTvRequest(PlayOnTvRequest.Kind.TITLE, "tt2", "Breaking Bad", "series", season = 1, episode = 2, movedAtMs = 5_000)

    private class Player(var what: PlayOnTvRequest?) : WatchedOnTv {
        var still = false
        var left = false
        override fun state() = TvState("Heat", kind = TvState.Kind.VIDEO, playing = !still)
        override fun setPaused(paused: Boolean) { still = paused }
        override fun skip(forward: Boolean) = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun choose(audio: Boolean, id: String) = Unit
        override fun request() = what
        override fun leave() { left = true }
    }

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)
    private fun host(field: String) = TvLinkHost::class.java.getDeclaredField(field).apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST") private val phones get() = host("phones").get(TvLinkHost) as MutableList<String>
    @Suppress("UNCHECKED_CAST") private val canGive get() = host("_canGive").get(TvLinkHost) as MutableStateFlow<Boolean>

    @After fun clear() {
        TvLinkHost.player = null
        phones.clear()
        canGive.value = false
        MovedVideo.arrived()
        VideoToTv.notWaiting()
        PhoneTvPages.close()
        PhoneTvLink.pretend(PhoneTvState())
    }

    @Test fun `a video goes on where it was on the other screen, and only that one`() {
        assertNull(MovedVideo.startOf("tt1", null, null))
        MovedVideo.comes(film)
        assertEquals(61_000L, MovedVideo.startOf("tt1", null, null))
        assertNull(MovedVideo.startOf("tt9", null, null))
        MovedVideo.comes(episode)
        assertEquals(5_000L, MovedVideo.startOf("tt2", 1, 2))
        assertNull(MovedVideo.startOf("tt2", 1, 3))
        assertTrue(MovedVideo.isComing(episode.copy(movedAtMs = -1)))
        assertFalse(MovedVideo.isComing(film))
        MovedVideo.comes(PlayOnTvRequest(PlayOnTvRequest.Kind.NUTUBE, "abc", movedAtMs = 7_000))
        assertEquals(7_000L, MovedVideo.startOf(com.nuvio.tv.youtube.YouTubeProgress.ID_PREFIX + "abc", null, null))
        MovedVideo.arrived()
        assertNull(MovedVideo.startOf("tt2", 1, 2))
    }

    @Test @Config(qualifiers = TV) fun `the TV closes the video once the phone has it, and plays on when no phone takes it`() {
        host("context").set(TvLinkHost, RuntimeEnvironment.getApplication())
        val player = Player(film)
        TvLinkHost.player = player
        phones += "phone"
        TvLinkHost.giveToPhone()
        ShadowLooper.idleMainLooper()
        val given = TvLinkHost.state.value.given!!
        assertEquals("phone", given.to)
        assertEquals(film, given.what)
        assertTrue(player.still)
        TvLinkHost.act("phone", PhoneSays.Took(given.number))
        ShadowLooper.idleMainLooper()
        assertTrue(player.left)
        assertNull(TvLinkHost.state.value.given)

        val second = Player(film)
        TvLinkHost.player = second
        TvLinkHost.giveToPhone()
        ShadowLooper.idleMainLooper(10, TimeUnit.SECONDS)
        assertFalse(second.still)
        assertFalse(second.left)
        assertNull(TvLinkHost.state.value.given)
    }

    private fun button(name: String) {
        TvLinkHost.player = Player(film)
        canGive.value = true
        val keys = object : InputModeManager {
            override val inputMode = InputMode.Keyboard
            override fun requestInputMode(inputMode: InputMode) = true
        }
        compose.setContent {
            NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides keys) { Box(Modifier.fillMaxSize().background(Color.Black)) {
                Row(Modifier.align(Alignment.BottomStart).padding(48.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                    ControlButton(Icons.Default.SwapHoriz, contentDescription = "Sources", onClick = {})
                    MoveVideoButton(null, null) {}
                    ControlButton(Icons.AutoMirrored.Filled.List, contentDescription = "Episodes", onClick = {})
                }
            } } }
        }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        touch.picture(compose, "move-tv-$name")
        compose.onNodeWithContentDescription(text(R.string.tv_link_watch_on_phone)).assertIsDisplayed()
        compose.assertNothingCutOff { compose.waitForIdle() }
        canGive.value = false
        compose.waitForIdle()
        compose.onNodeWithContentDescription(text(R.string.tv_link_watch_on_phone)).assertDoesNotExist()
    }

    @Test @Config(qualifiers = TV) fun `the TV's button is there while a phone is`() = button("en")
    @Test @Config(qualifiers = "hu-$TV") fun `the TV's button in Hungarian`() = button("hu")
    @Test @Config(qualifiers = "ta-$TV") fun `the TV's button in Tamil`() = button("ta")

    private fun fullScreen(toTv: Boolean) {
        touch.touch()
        TvLinkHost.player = Player(film)
        PhoneTvLink.pretend(PhoneTvState(listOf(NearbyTv("a", "Living Room TV", "", 1), NearbyTv("b", "Bedroom", "", 1))))
        compose.setContent {
            NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                NuTubeUprightFrame(enabled = true, upright = false, details = {}) {
                    Box(Modifier.fillMaxSize().testTag("video").nuTubeFullScreenDrag(enabled = true, upright = false, canShrink = { false }, onDrag = {}, toTv = toTv) {}
                        .background(Brush.verticalGradient(listOf(Color(0xFF35607A), Color(0xFF7A4B35)))))
                }
            } }
        }
        compose.onRoot().performTouchInput { down(center); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(0f, -height * 0.05f)) } }
        compose.waitForIdle()
        touch.picture(compose, "move-phone-$toTv")
        if (toTv) compose.onNodeWithText(text(R.string.tv_link_play_on_tv)).assertIsDisplayed()
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
    }

    @Test fun `a full-screen video pulled up goes to the TV, which is picked first when there are more`() {
        fullScreen(toTv = true)
        assertTrue(VideoToTv.waiting)
        assertTrue(PhoneTvPages.isOpen)
        assertEquals("It is back until the TV has it", 0f, VideoToTv.lift)
    }

    @Test fun `with no TV around pulling up does nothing`() {
        fullScreen(toTv = false)
        assertFalse(VideoToTv.waiting)
        compose.onNodeWithText(text(R.string.tv_link_play_on_tv)).assertDoesNotExist()
    }

    @Test @Config(qualifiers = TV) fun `the video that slides up on the TV`() {
        compose.setContent { NuvioTheme { ArrivingPicture(film) } }
        compose.onNodeWithText(film.name).assertIsDisplayed()
        touch.picture(compose, "move-arriving")
    }
}
