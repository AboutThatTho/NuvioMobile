package com.nuvio.tv.ui.screens.collection

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.FolderViewMode
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.repository.CatalogRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderNextPageFailedTest {

    @After fun tearDown() = unmockkStatic("androidx.lifecycle.ViewModelKt")

    @Test
    fun `after a failed page the All tab stops loading and can ask again`() {
        val state = MutableStateFlow(
            FolderDetailUiState(
                viewMode = FolderViewMode.TABBED_GRID,
                tabs = listOf(
                    FolderTab(label = "All", isAllTab = true, isLoading = false, catalogRow = row("all")),
                    FolderTab(label = "One", isLoading = false, catalogRow = row("one")),
                    FolderTab(label = "Two", isLoading = false, catalogRow = row("two").copy(hasMore = false))
                )
            )
        )
        val catalogs = mockk<CatalogRepository> {
            every {
                getCatalog(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
            } returns flowOf(NetworkResult.Error("offline"))
        }
        val viewModel = mockk<FolderDetailViewModel>(relaxed = true) {
            every { _uiState } returns state
            every { hasAllTab } returns true
            every { catalogRepository } returns catalogs
        }
        mockkStatic("androidx.lifecycle.ViewModelKt")
        every { viewModel.viewModelScope } returns CoroutineScope(Dispatchers.Unconfined)

        viewModel.loadMoreItems(1)

        val all = checkNotNull(state.value.tabs[0].catalogRow)
        assertFalse("All is still loading", all.isLoading)
        assertTrue(all.hasMore)
        assertFalse(checkNotNull(state.value.tabs[1].catalogRow).isLoading)
    }

    private fun row(id: String) = CatalogRow(
        addonId = "addon", addonName = "Addon", addonBaseUrl = "https://example.com",
        catalogId = id, catalogName = id, type = ContentType.MOVIE,
        items = listOf(
            MetaPreview(
                id = "tt_$id", type = ContentType.MOVIE, name = id, poster = null, posterShape = PosterShape.POSTER,
                background = null, logo = null, description = null, releaseInfo = null, imdbRating = null, genres = emptyList()
            )
        )
    )
}
