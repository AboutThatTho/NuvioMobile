package com.nuvio.tv.livetv.mui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.home.HomeCardApp
import com.nuvio.tv.livetv.home.HomeSportsCard
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.Side
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsLookPrefs
import com.nuvio.tv.livetv.sports.SportsSpreads
import com.nuvio.tv.livetv.sports.SportsWatchGame
import com.nuvio.tv.livetv.sports.TeamInfo
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The game card designs with the score on the card. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = HomeCardApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MuiCardFaceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = 1_800_000_000_000L

    @After fun reset() { SportsLookPrefs.cardDesign = "gradient"; SportsLookPrefs.showSpread = false }

    private fun side(name: String, color: Long, score: String, won: Boolean) =
        Side(TeamInfo("football/nfl", name, name, name, name.take(3).uppercase(), null, color, null, null), score, null, won, false)

    private fun game(state: GameState, left: String = "21", right: String = "17") = SportsEvent(
        "$state$left", "football/nfl", now + 3_600_000L, true, state, "game", null, if (state == GameState.POST) "Final" else null,
        side("Buccaneers", 0xFFD50A0A, left, false), side("Washington Commanders", 0xFF5A1414, right, state == GameState.POST),
    )

    @Test fun `a design nobody picked stays Gradient`() {
        for (saved in listOf(null, "", "gradient", "ghost", "studio")) assertEquals(CardStyle.GRADIENT, CardStyle.of(saved))
        for (style in CardStyle.offered) assertEquals(style, CardStyle.of(style.id))
    }

    @Test fun `hidden scores are not on the card and nothing says who lost`() {
        val done = game(GameState.POST)
        val sides = listOf(done.away!!, done.home!!)
        assertEquals(-1, faceFacts(done, sides, hideScores = true).paler)
        assertNull(faceFacts(done, sides, hideScores = true).scores)
        assertTrue(faceFacts(done, sides, hideScores = false).paler >= 0)
    }

    private fun draw(name: String, width: Dp, height: Dp) {
        val games = listOf(game(GameState.PRE), game(GameState.LIVE), game(GameState.POST), game(GameState.LIVE, "245/6 (20 ov)", "198/10"))
        compose.setContent {
            NuvioTheme {
                val dates = rememberCardDates(now)
                val artwork = remember { SportsArtworkPositions() }
                Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    games.forEach { HomeSportsCard(SportsWatchGame(it, emptyList()), width, height, 12.dp, dates, artwork, use24h = false, hideScores = false, playing = false, reminded = false, onLongClick = {}, onClick = {}) }
                }
            }
        }
        for (style in listOf(CardStyle.FADE, CardStyle.STACKED, CardStyle.TILES)) {
            SportsLookPrefs.cardDesign = style.id
            compose.waitForIdle()
            compose.picture("$name ${style.id}")
            compose.assertNothingCutOff { compose.waitForIdle() }
        }
    }

    @Test fun `every design on a wide card`() = draw("wide", 210.dp, 118.dp)

    @Test fun `every design on a tall card`() = draw("tall", 126.dp, 189.dp)

    @Test fun `the point spread is under the card, and says who covers`() {
        val games = listOf(game(GameState.PRE), game(GameState.LIVE), game(GameState.POST))
        SportsSpreads.learn(games.associate { it.id to SportsSpreads.Line(3.5, it.startMs) })
        SportsLookPrefs.showSpread = true
        assertEquals("BUC -3.5", spreadText(games[1], SportsSpreads.lines.value.getValue(games[1].id), hideScores = true)?.short)
        assertEquals("BUC -3.5 ✓", spreadText(games[1], SportsSpreads.lines.value.getValue(games[1].id), hideScores = false)?.short)
        draw("spread", 126.dp, 189.dp)
    }
}
