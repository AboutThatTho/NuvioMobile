package com.nuvio.tv.livetv.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.mui.SportsArtworkPositions
import com.nuvio.tv.livetv.mui.rememberCardDates
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.Side
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsWatchGame
import com.nuvio.tv.livetv.sports.TeamInfo
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.livetv.ui.HomeCardSizeEntryPoint
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The app where a card asks for Home's poster size. */
class HomeCardApp : android.app.Application(), GeneratedComponentManager<Any> {
    private val component = mockk<GeneratedComponent>(moreInterfaces = arrayOf(HomeCardSizeEntryPoint::class)) {
        every { (this@mockk as HomeCardSizeEntryPoint).layoutPreferences() } returns mockk(relaxed = true) { every { posterCardWidthDp } returns flowOf(126) }
    }
    override fun generatedComponent(): Any = component
}

/** A Sports row's tiles on Home: the Sports page's card, in the size of Home's own, tall and wide. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = HomeCardApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeSportsCardTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val now = 1_800_000_000_000L

    private fun game(id: String, state: GameState): SportsWatchGame {
        fun side(name: String, color: Long, home: Boolean) = Side(
            TeamInfo("football/nfl", name, name, name, name.take(3).uppercase(), null, color, null, null), "21", null, false, home
        )
        return SportsWatchGame(
            SportsEvent(id, "football/nfl", now + 3_600_000L, true, state, id, null, null, side("Buccaneers", 0xFFD50A0A, false), side("Commanders", 0xFF5A1414, true)),
            emptyList()
        )
    }

    private fun show(width: Dp, height: Dp) {
        compose.setContent {
            NuvioTheme {
                val dates = rememberCardDates(now)
                val artwork = remember { SportsArtworkPositions() }
                Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(game("live", GameState.LIVE), game("soon", GameState.PRE)).forEach {
                        HomeSportsCard(it, width, height, 12.dp, dates, artwork, use24h = false, hideScores = false, playing = false, reminded = false, onLongClick = {}, onClick = {})
                    }
                }
            }
        }
        compose.waitForIdle()
        val cards = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
        assertEquals(2, cards.size)
        val density = compose.density.density
        cards.forEach {
            assertEquals("width", width.value, it.size.width / density, 1f)
            assertEquals("height", height.value, it.size.height / density, 1f)
        }
    }

    @Test fun `tall on a TV`() { show(126.dp, 189.dp); compose.assertNothingCutOff { compose.waitForIdle() } }

    @Test fun `wide on a TV`() { show(224.dp, 126.dp); compose.assertNothingCutOff { compose.waitForIdle() } }

    @Test @Config(qualifiers = PHONE) fun `tall on a phone`() { show(126.dp, 189.dp); compose.assertTapsFit() }

    @Test @Config(qualifiers = PHONE) fun `wide on a phone`() { show(170.dp, 96.dp); compose.assertTapsFit() }
}

private const val PHONE = "w411dp-h891dp-port-xhdpi"
