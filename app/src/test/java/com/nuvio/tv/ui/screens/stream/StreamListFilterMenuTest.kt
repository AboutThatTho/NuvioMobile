package com.nuvio.tv.ui.screens.stream

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.core.player.StreamListChoice
import com.nuvio.tv.core.player.StreamListFilter
import com.nuvio.tv.core.player.StreamTag
import com.nuvio.tv.data.local.StreamListSort
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The Filter & Sort menu of the source list, on a TV and a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StreamListFilterMenuTest {
    @get:Rule val compose = createComposeRule()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
    private var choice by mutableStateOf(StreamListChoice())
    private var words by mutableStateOf(listOf("Extended", "Director's Cut"))
    private val filter = StreamListFilter()
    private val sources = listOf(
        "Movie.2160p.BluRay.REMUX.HEVC.DV.HDR.TrueHD.Atmos", "Movie.Extended.2160p.WEB-DL.HDR.HEVC", "Movie.1080p.WEB-DL.x264.DTS",
        "Movie.1080p.BluRay.x265", "Movie.720p.WEB-DL.AV1"
    ).mapIndexed { i, name ->
        Stream(
            name = name, title = null, description = null, url = "http://x/$i", ytId = null, infoHash = null, fileIdx = null, externalUrl = null,
            behaviorHints = StreamBehaviorHints(null, null, null, null, videoSize = (i + 1) * 1_000_000_000L), addonName = "All", addonLogo = null
        )
    }

    @After fun after() {
        MobileMode.touchscreen = null
        MobileMode.phoneDevice = false
    }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(12) {
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(100)
            Thread.sleep(15) // The counts come from another thread
            ShadowLooper.idleMainLooper()
        }
    }

    private fun show() {
        compose.setContent { NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides remote) {
            Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                StreamListFilterDialog(
                    StreamListControls(choice, sources, { choice = it }) { c, w -> filter.tally(sources, c, w) }, words, { words = it }, {}
                )
            }
        } } }
        settle()
    }

    private fun press(text: String) { compose.onAllNodesWithText(text).onLast().performSemanticsAction(SemanticsActions.OnClick); settle() }
    private fun hold(text: String) { compose.onAllNodesWithText(text).onLast().performSemanticsAction(SemanticsActions.OnLongClick); settle() }

    @Test fun `on a TV`() {
        asTelevision()
        show()
        compose.onNodeWithText("Source Order").assertIsFocused()
        compose.picture("filter tv")
        compose.assertNothingCutOff { settle() }
        press("4K  2")
        assertEquals(setOf(StreamTag.UHD), choice.tags)
        compose.onNodeWithText("2 / 5").assertExists()
        press("Extended  1")
        compose.onNodeWithText("1 / 5").assertExists()
        press("Largest First")
        assertEquals(StreamListSort.LARGEST_FIRST, choice.sort)
        compose.picture("filter tv on")
        press("Clear Filters")
        assertEquals(StreamListChoice(StreamListSort.LARGEST_FIRST), choice)
        compose.onNodeWithText("Largest First").assertIsFocused()
    }

    @Test fun `holding a keyword removes it and its filter`() {
        asTelevision()
        show()
        press("Extended  1")
        hold("Extended  1")
        assertEquals(listOf("Director's Cut"), words)
        assertEquals(emptySet<String>(), choice.words)
    }

    /** Holds OK on [word] until it is gone, puts the highlight on [next] and lets go. */
    @OptIn(ExperimentalTestApi::class)
    private fun holdAndLetGo(word: String, next: String) {
        compose.onNodeWithText(word).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        compose.onNode(isFocused()).performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(1_200) }
        settle()
        compose.onNodeWithText(next).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        compose.onNode(isFocused()).performKeyInput { keyUp(Key.DirectionCenter) }
        settle()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun `letting go after removing a keyword presses nothing`() {
        asTelevision()
        show()
        holdAndLetGo("Extended  1", "Director's Cut  0")
        assertEquals(listOf("Director's Cut"), words)
        assertEquals(StreamListChoice(), choice)
        holdAndLetGo("Director's Cut  0", "Add Keyword")
        assertEquals(emptyList<String>(), words)
        compose.onNodeWithText("Add Keyword").assertIsFocused() // Its pop-up would have the same words as its title
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        assertEquals(2, compose.onAllNodesWithText("Add Keyword").fetchSemanticsNodes().size)
    }

    @Test @Config(qualifiers = "de-w360dp-h740dp-port-xhdpi") fun `on a phone in German`() {
        MobileMode.touchscreen = true
        MobileMode.phoneDevice = true
        choice = StreamListChoice(tags = setOf(StreamTag.UHD))
        show()
        compose.picture("filter phone")
        compose.assertTapsFit()
    }
}
