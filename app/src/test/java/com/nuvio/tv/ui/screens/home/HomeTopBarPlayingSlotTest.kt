package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.nuvio.tv.core.media.NowPlaying
import com.nuvio.tv.core.media.NowPlayingInfo
import com.nuvio.tv.livetv.home.LiveTvHomeActions
import com.nuvio.tv.livetv.home.LocalLiveTvHomeActions
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.Side
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.TeamInfo
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Holding OK on the top bar's Now Playing stops the music without opening the game that takes its place. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class HomeTopBarPlayingSlotTest {
    @get:Rule val compose = createComposeRule()
    private val opened = mutableListOf<String>()

    /** What the card shows, without a real player behind it. */
    @Suppress("UNCHECKED_CAST")
    private val card = NowPlaying::class.java.getDeclaredField("_card").apply { isAccessible = true }.get(NowPlaying) as MutableStateFlow<NowPlayingInfo?>

    @After fun clear() { card.value = null }

    private val station = hasClickAction() and hasAnyDescendant(hasText("Radio One"))
    private val score = hasClickAction() and hasAnyDescendant(hasText("BUC"))

    private fun show() {
        fun side(name: String, home: Boolean) = Side(TeamInfo("football/nfl", name, name, name, name.take(3).uppercase(), null, 0xFFD50A0A, null, null), "21", null, false, home)
        val game = SportsEvent("game", "football/nfl", 0L, true, GameState.POST, "game", null, "Final", side("Buccaneers", false), side("Commanders", true))
        card.value = NowPlayingInfo("radio.app", "Radio", "Radio One", "Live", null, isPlaying = false, canSkipPrevious = false, canSkipNext = false)
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalLiveTvHomeActions provides LiveTvHomeActions(openGame = { opened += it })) {
                    HomeTopBarPlayingSlot(HomeSportsState(game, 0, null))
                }
            }
        }
        compose.onNode(station, useUnmergedTree = true).requestFocus()
        compose.waitForIdle()
    }

    @Test
    fun `a hold stops the music and opens no game until the next press`() {
        show()
        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(1_500) }
        compose.waitForIdle()
        assertEquals(null, card.value)
        compose.onNode(score, useUnmergedTree = true).assertDoesNotExist()
        compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), opened)
        compose.onNode(score, useUnmergedTree = true).assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(listOf("game"), opened) }
    }

    @Test
    fun `a finger's hold brings the score in at once`() {
        show()
        compose.onNode(station, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        compose.onNode(score, useUnmergedTree = true).assertExists()
        assertEquals(emptyList<String>(), opened)
    }
}
