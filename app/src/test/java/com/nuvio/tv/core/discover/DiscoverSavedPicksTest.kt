package com.nuvio.tv.core.discover

import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.core.tracking.LOCAL_LIBRARY_ALL_KEY
import com.nuvio.tv.core.tracking.TrackingListStatus
import com.nuvio.tv.core.tracking.localLibraryListTabs
import com.nuvio.tv.core.tracking.localLibraryStatusKey
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbDetailsResponse
import com.nuvio.tv.data.remote.api.TmdbGenre
import com.nuvio.tv.data.remote.api.TmdbSeasonSummary
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.TmdbSettings
import com.nuvio.tv.domain.repository.LibraryRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class DiscoverSavedPicksTest {
    private fun saved(id: String, type: String = "movie", status: TrackingListStatus = TrackingListStatus.PLAN_TO_WATCH) = LibraryEntry(
        id = id, type = type, name = id, poster = null, background = null, logo = null, description = null, releaseInfo = null,
        imdbRating = null, genres = emptyList(), addonBaseUrl = null, listKeys = setOf(LOCAL_LIBRARY_ALL_KEY, localLibraryStatusKey(status))
    )

    private val items = MutableStateFlow(emptyList<LibraryEntry>())
    private val library = mockk<LibraryRepository> {
        every { listTabs } returns flowOf(localLibraryListTabs)
        every { libraryItems } returns items
    }
    private val tmdb = mockk<TmdbService> {
        coEvery { ensureTmdbId(any(), any(), any()) } answers { firstArg<String>().filter(Char::isDigit).ifEmpty { null } }
    }
    private val api = mockk<TmdbApi> {
        coEvery { getMovieDetails(any(), any(), any()) } answers {
            Response.success(TmdbDetailsResponse(id = firstArg(), title = "Film ${firstArg<Int>()}", posterPath = "/p.jpg", runtime = firstArg<Int>()))
        }
        coEvery { getTvDetails(any(), any(), any()) } answers { Response.success(TmdbDetailsResponse(id = firstArg(), name = "Show ${firstArg<Int>()}", posterPath = "/p.jpg")) }
    }
    private val settings = mockk<TmdbSettingsDataStore> { every { settings } returns MutableStateFlow(TmdbSettings()) }
    private val picks = DiscoverSavedPicks(library, tmdb, api, settings)

    private suspend fun draw(answers: DiscoverAnswers = DiscoverAnswers(), shown: Set<String> = emptySet(), enough: Int = 12) =
        picks.draw(answers, shown, enough) { it }.map { it.key }

    @Test
    fun `only what is saved to watch is drawn, and it is offered once there is some`() = runBlocking<Unit> {
        items.value = listOf(saved("tt1", status = TrackingListStatus.COMPLETED), saved("tt2", "series", TrackingListStatus.DROPPED))
        assertFalse(picks.offered.first())
        assertEquals(emptyList<String>(), draw())
        items.value += listOf(saved("tt3"), saved("tt4", "series"), saved("plex:x"), saved("tt5", "channel"))
        assertTrue(picks.offered.first())
        assertEquals(setOf("movie:3", "tv:4"), draw().toSet())
    }

    @Test
    fun `it follows the kind and the length chosen, and skips what was already up`() = runBlocking<Unit> {
        items.value = listOf(saved("tt80"), saved("tt85"), saved("tt140"), saved("tt4", "series"))
        assertEquals(listOf("tv:4"), draw(DiscoverAnswers(watch = DiscoverWatch.SERIES)))
        assertEquals(setOf("movie:80", "movie:85"), draw(DiscoverAnswers(time = DiscoverTime.UNDER_90)).toSet())
        assertEquals(listOf("movie:85"), draw(DiscoverAnswers(time = DiscoverTime.UNDER_90), setOf("movie:80")))
    }

    @Test
    fun `a long list is not looked up whole`() = runBlocking<Unit> {
        items.value = List(500) { saved("tt${it + 1}") }
        assertEquals(12, draw().size)
        coVerify(exactly = 12) { api.getMovieDetails(any(), any(), any()) }
    }

    @Test
    fun `a title that can't be looked up is passed over`() = runBlocking<Unit> {
        items.value = listOf(saved("tt1"), saved("tt2"))
        coEvery { api.getMovieDetails(1, any(), any()) } throws java.io.IOException()
        assertEquals(listOf("movie:2"), draw())
    }

    @Test
    fun `anime, documentaries and finished shows are told apart`() {
        fun title(genre: Int, language: String = "en", ended: Boolean = false, seasons: Int = 1) = TmdbDetailsResponse(
            id = 1, genres = listOf(TmdbGenre(genre, "")), originalLanguage = language, status = if (ended) "Ended" else null,
            seasons = List(seasons) { TmdbSeasonSummary(it + 1) }
        )
        val anime = DiscoverAnswers(watch = DiscoverWatch.ANIME)
        assertTrue(discoverSavedFits(title(16, "ja"), true, anime))
        assertFalse(discoverSavedFits(title(16), true, anime))
        assertTrue(discoverSavedFits(title(99), false, DiscoverAnswers(watch = DiscoverWatch.DOCUMENTARY)))
        assertFalse(discoverSavedFits(title(18), true, DiscoverAnswers(time = DiscoverTime.COMPLETE)))
        assertTrue(discoverSavedFits(title(18, ended = true, seasons = 4), true, DiscoverAnswers(time = DiscoverTime.COMPLETE)))
        assertFalse(discoverSavedFits(title(18, ended = true, seasons = 4), true, DiscoverAnswers(time = DiscoverTime.WEEKEND)))
    }
}
