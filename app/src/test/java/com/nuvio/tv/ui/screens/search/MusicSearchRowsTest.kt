package com.nuvio.tv.ui.screens.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.radio.RadioStation
import com.nuvio.tv.ui.components.PosterCardDefaults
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

/** Radio stations in the app-wide search. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class MusicSearchRowsTest {
    @get:Rule val compose = createComposeRule()

    private val stations = (1..4).map { RadioStation("$it", "Radio $it With Quite A Long Station Name", "https://a.invalid/$it", country = "Netherlands", tags = listOf("pop")) }
    private val songs = MusicSearchRow(R.string.music_search_songs, listOf(SearchResult.Track(Song("v", "Song", "Artist", null))))
    private val artists = MusicSearchRow(R.string.music_search_artists, emptyList())

    @Test
    fun `stations are the second row, or the only one`() {
        fun titles(rows: List<MusicSearchRow>) = withStations(rows, stations).map { it.title }
        assertEquals(listOf(R.string.music_search_songs, R.string.radio_stations, R.string.music_search_artists), titles(listOf(songs, artists)))
        assertEquals(listOf(R.string.radio_stations), titles(emptyList()))
        assertEquals(listOf(songs), withStations(listOf(songs), emptyList()))
    }

    @Test
    fun `the stations' row is drawn whole`() {
        asTelevision()
        fun settle() {
            compose.mainClock.autoAdvance = false
            repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
        }
        compose.setContent {
            NuvioTheme {
                Box(Modifier.verticalScroll(rememberScrollState()).padding(40.dp)) {
                    MusicSearchRows(withStations(listOf(songs), stations), FocusRequester(), null, PosterCardDefaults.Style, { _, _ -> }, {}, {})
                }
            }
        }
        settle()
        compose.onNodeWithText("Music · Radio Stations").assertExists()
        compose.assertNothingCutOff { settle() }
    }
}
