package com.nuvio.tv.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PersonDetail
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsState
import com.nuvio.tv.ui.screens.cast.CastDetailScreen
import com.nuvio.tv.ui.screens.cast.CastDetailUiState
import com.nuvio.tv.ui.screens.cast.CastDetailViewModel
import com.nuvio.tv.ui.testing.EveryScreen
import com.nuvio.tv.ui.testing.LONG_NAME
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow

private fun title(id: Int, type: ContentType) = MetaPreview(
    id = "tt$id", type = type, name = if (id == 1) LONG_NAME else "Title $id", poster = null, posterShape = PosterShape.POSTER,
    background = null, logo = null, description = null, releaseInfo = "${2025 - id}", imdbRating = null, genres = emptyList()
)

private val PERSON = PersonDetail(
    tmdbId = 1, name = "Christopher Alexander Nolan-Featherstonehaugh", biography = "A life story that is told in a good many words. ".repeat(20).trim(),
    birthday = "1970-07-30", deathday = null, placeOfBirth = "Westminster, London, England, United Kingdom", profilePhoto = null, knownFor = null,
    movieCredits = (1..14).map { title(it, ContentType.MOVIE) }, tvCredits = (15..20).map { title(it, ContentType.SERIES) }
)

@Composable
private fun Person(state: CastDetailUiState) {
    val viewModel = remember {
        mockk<CastDetailViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(state)
            every { personId } returns 1
            every { personName } returns PERSON.name
            every { watchedMovieIds } returns MutableStateFlow(setOf("tt2"))
            every { watchedSeriesIds } returns MutableStateFlow(emptySet())
            every { posterCardCornerRadiusDp } returns MutableStateFlow(12)
            every { posterOptions.state } returns MutableStateFlow(PosterOptionsState())
        }
    }
    CastDetailScreen(viewModel, onBackPress = {}, onNavigateToDetail = { _, _, _ -> })
}

/** A person's page: a long name, facts, a life story and more films than fit. */
class PersonOnEveryScreenTest : EveryScreen("person") {
    /** Highlighting All, Movies or Series deals the posters out anew, so the walk doesn't know them again. */
    override fun skip(control: String) = control.startsWith("Title ") || control.startsWith(LONG_NAME)

    @Composable override fun Page() = Person(CastDetailUiState.Success(PERSON))
}

/** A person's page that couldn't load. */
class PersonErrorOnEveryScreenTest : EveryScreen("person error") {
    @Composable override fun Page() = Person(CastDetailUiState.Error("The information about this person didn't load."))
}
