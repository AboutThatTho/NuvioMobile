package com.nuvio.tv.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.MoodGenreSection
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Every button, card and tile of Music's Home, New, Discover and mood pages is in full view when highlighted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicPagesTest {
    @get:Rule val compose = createComposeRule()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private val long = "The Long Way Home After Midnight, Live From the Old Harbour Hall"
    private fun song(i: Int) = Song("v$i", if (i % 3 == 0) long else "Song $i", "Artist $i", "https://a.invalid/$i")
    private fun album(i: Int) = ShelfItem(if (i % 3 == 0) long else "Album $i", "Artist $i", "https://a.invalid/$i", null, "MPRE$i")
    private fun track(i: Int) = ShelfItem(if (i % 3 == 0) long else "Track $i", "Artist $i", "https://a.invalid/$i", "t$i", null)
    private val albums = HomeShelf("New Albums", (0..7).map(::album), "For you")
    private val tracks = HomeShelf("Trending", (0..9).map(::track), layout = ShelfLayout.LIST)
    private val moods = (1..12).map { MoodGenre(if (it % 5 == 0) "Country & Americana Classics" else "Mood $it", "mood$it", null, "https://a.invalid/$it", null) }
    private val curation = MusicCuration(
        quickPicks = (1..6).map(::song),
        dailyMixes = (1..4).map { MusicCuratedMix("m$it", "Daily Mix $it", listOf("Artist $it", "The Satellites", "Harbour Lights"), listOf(song(it))) },
        discoverWeekly = MusicCuratedMix("dw", "Discover Weekly", listOf("Ivy Coast"), listOf(song(9))),
        releaseRadar = (1..6).map { MusicRelease("Release $it", "Artist $it", 2026, null, "MPRE$it", null) },
        fansAlsoLike = (1..6).map { MusicRelatedArtist("Artist $it", "UC$it", null) }
    )

    private fun check(content: @Composable () -> Unit) {
        asTelevision()
        compose.setContent {
            NuvioTheme { MusicTextTheme { CompositionLocalProvider(LocalInputModeManager provides remote) { Box(Modifier.padding(top = 60.dp)) { content() } } } }
        }
        settle()
        compose.assertNothingCutOff { settle() }
    }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    @Test
    fun home() = check {
        MusicHomeScreen(
            MusicHomeState(loading = false, shelves = listOf(albums, tracks), curation = curation),
            onShelfItemClick = { _, _ -> }, onHeroDetails = {}, onLoadMore = {}, onRetry = {},
            moods = moods, recentSongs = (20..27).map(::song)
        )
    }

    @Test
    fun `home's moods and compact list`() = check {
        androidx.compose.foundation.layout.Column {
            MusicMoodRow(moods, {}, {})
            MusicLayoutShelf(tracks) {}
        }
    }

    @Test fun new() = check { MusicNewScreen(MusicExploreState(loading = false, releases = listOf(albums), charts = listOf(tracks)), { _, _ -> }, {}) }
    @Test fun discover() = check { MusicDiscoverScreen(curation, false, {}, {}, {}) }
    @Test fun moods() = check { MusicMoodBrowser(listOf(MoodGenreSection("Moods", moods), MoodGenreSection("Genres", moods)), {}) }

    @Test
    fun `the hero takes its picks from the first shelves in turn, each once`() {
        val again = HomeShelf("Again", listOf(album(0), album(9)))
        val picks = musicHeroPicks(listOf(HomeShelf("Empty", emptyList()), albums, again, tracks))
        assertEquals(listOf("MPRE0", "t0", "MPRE1", "MPRE9", "t1"), picks.map { it.item.browseId ?: it.item.videoId })
    }
}
