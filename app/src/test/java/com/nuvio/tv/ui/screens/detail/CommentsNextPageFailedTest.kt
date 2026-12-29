package com.nuvio.tv.ui.screens.detail

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.data.repository.TraktCommentsService
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CommentsNextPageFailedTest {

    @After fun tearDown() = unmockkStatic("androidx.lifecycle.ViewModelKt")

    @Test
    fun `a page of comments that fails is not asked for again and again`() {
        val meta = mockk<Meta>(relaxed = true) {
            every { id } returns "tt1"
            every { type } returns ContentType.MOVIE
        }
        val state = MutableStateFlow(MetaDetailsUiState(meta = meta, commentsCurrentPage = 1, commentsPageCount = 5))
        val service = mockk<TraktCommentsService> {
            coEvery { getCommentsPage(any(), any(), any(), any(), any(), any()) } throws IOException("offline")
        }
        val viewModel = mockk<MetaDetailsViewModel>(relaxed = true) {
            every { _uiState } returns state
            every { traktCommentsEnabled } returns true
            every { traktAuthenticated } returns true
            every { traktCommentsService } returns service
        }
        mockkStatic("androidx.lifecycle.ViewModelKt")
        every { viewModel.viewModelScope } returns CoroutineScope(Dispatchers.Unconfined)

        // The list asks again each time loading ends with more pages to come.
        repeat(3) { viewModel.loadMoreComments() }

        coVerify(exactly = 1) { service.getCommentsPage(any(), any(), any(), any(), any(), any()) }
        assertFalse(state.value.isCommentsLoadingMore)
        assertEquals(1, state.value.commentsPageCount)
    }
}
