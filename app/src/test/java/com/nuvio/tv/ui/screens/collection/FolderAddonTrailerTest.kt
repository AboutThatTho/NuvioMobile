package com.nuvio.tv.ui.screens.collection

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.data.trailer.TrailerPlaybackSource
import com.nuvio.tv.data.trailer.TrailerService
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderAddonTrailerTest {

    @After fun tearDown() = unmockkStatic("androidx.lifecycle.ViewModelKt")

    @Test
    fun `an add-on's trailer link plays when TMDB has none`() = runTest {
        assertEquals("https://example.com/a.mp4", trailerFor(this, tmdb = null, urls = listOf("https://example.com/a.mp4"), ytIds = listOf("yt1")))
    }

    @Test
    fun `an add-on's YouTube trailer plays when it has no link`() = runTest {
        assertEquals("https://example.com/from-youtube-yt1", trailerFor(this, tmdb = null, ytIds = listOf("yt1")))
    }

    @Test
    fun `TMDB's trailer still comes first`() = runTest {
        assertEquals("https://example.com/tmdb", trailerFor(this, tmdb = "https://example.com/tmdb", urls = listOf("https://example.com/a.mp4")))
    }

    private fun trailerFor(scope: TestScope, tmdb: String?, urls: List<String> = emptyList(), ytIds: List<String> = emptyList()): String? {
        val item = MetaPreview(
            id = "tt1", type = ContentType.MOVIE, name = "One", poster = null, posterShape = PosterShape.POSTER,
            background = null, logo = null, description = null, releaseInfo = null, imdbRating = null, genres = emptyList(),
            trailerYtIds = ytIds, trailerUrls = urls
        )
        val row = CatalogRow(
            addonId = "addon", addonName = "Addon", addonBaseUrl = "https://example.com",
            catalogId = "one", catalogName = "one", type = ContentType.MOVIE, items = listOf(item)
        )
        val service = mockk<TrailerService>(relaxed = true) {
            coEvery { getTrailerPlaybackSource(any(), any(), any(), any()) } returns tmdb?.let { TrailerPlaybackSource(it) }
            coEvery { getTrailerPlaybackSourceFromYouTubeUrl(any(), any(), any()) } answers {
                TrailerPlaybackSource("https://example.com/from-youtube-" + firstArg<String>().substringAfter("v="))
            }
        }
        val found = MutableStateFlow<Map<String, String>>(emptyMap())
        var active: String? = null
        var version = 0L
        val viewModel = mockk<FolderDetailViewModel>(relaxed = true) {
            every { _uiState } returns MutableStateFlow(FolderDetailUiState(tabs = listOf(FolderTab(label = "One", isLoading = false, catalogRow = row))))
            every { trailerService } returns service
            every { _trailerPreviewUrls } returns found
            every { _trailerPreviewAudioUrls } returns MutableStateFlow(emptyMap())
            every { trailerPreviewLoadingIds } returns mutableSetOf()
            every { trailerPreviewNegativeCache } returns mutableSetOf()
            every { trailerPreviewYoutubeKeys } returns mutableMapOf()
            every { activeTrailerPreviewItemId } answers { active }
            every { activeTrailerPreviewItemId = any() } answers { active = firstArg() }
            every { trailerPreviewRequestVersion } answers { version }
            every { trailerPreviewRequestVersion = any() } answers { version = firstArg() }
        }
        mockkStatic("androidx.lifecycle.ViewModelKt")
        every { viewModel.viewModelScope } returns scope

        viewModel.requestTrailerPreview("tt1", "One", null, "movie")
        scope.advanceUntilIdle()
        return found.value["tt1"]
    }
}
