package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.TrackingRatingState
import com.nuvio.tv.core.tracking.buildTrackingMediaReference
import com.nuvio.tv.domain.model.DetailImdbRatingsVisibility
import com.nuvio.tv.domain.model.DiscoverTitle
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaCastMember
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.WatchProgress

// What a title page works out before it draws. Kept out of MetaDetailsContent, which is too large (see DetailPictures).

/** The people of a title: who made it ([leads]: its creators, else directors, else writers), and everyone else. */
internal class DetailPeople(val leads: List<MetaCastMember>, val cast: List<MetaCastMember>)

@Composable
internal fun rememberDetailPeople(meta: Meta): DetailPeople {
    val castMembersToShow = remember(meta.castMembers, meta.cast) {
        if (meta.castMembers.isNotEmpty()) {
            meta.castMembers
        } else {
            meta.cast.map { name -> MetaCastMember(name = name) }
        }
    }

    fun isLeadCreditRole(role: String?): Boolean {
        val r = role?.trim().orEmpty()
        return r.equals("Creator", ignoreCase = true) ||
            r.equals("Director", ignoreCase = true) ||
            r.equals("Writer", ignoreCase = true)
    }

    val directorWriterMembers = remember(castMembersToShow) {
        val creators = castMembersToShow.filter { it.character.equals("Creator", ignoreCase = true) }
        val directors = castMembersToShow.filter { it.character.equals("Director", ignoreCase = true) }
        val writers = castMembersToShow.filter { it.character.equals("Writer", ignoreCase = true) }
        when {
            creators.isNotEmpty() -> creators
            directors.isNotEmpty() -> directors
            else -> writers
        }
    }

    val normalCastMembers = remember(castMembersToShow, directorWriterMembers) {
        val leadingKeys = directorWriterMembers.map {
            listOf(
                it.tmdbId?.toString().orEmpty(),
                it.name.trim().lowercase(),
                it.character.orEmpty().trim().lowercase()
            ).joinToString("|")
        }.toSet()
        castMembersToShow.filterNot {
            isLeadCreditRole(it.character) && listOf(
                it.tmdbId?.toString().orEmpty(),
                it.name.trim().lowercase(),
                it.character.orEmpty().trim().lowercase()
            ).joinToString("|") in leadingKeys
        }
    }
    return DetailPeople(directorWriterMembers, normalCastMembers)
}

/** The scores that may be shown for each episode, by the user's choice for watched and unwatched ones. */
@Composable
internal fun rememberVisibleEpisodeRatings(
    episodeImdbRatings: Map<Pair<Int, Int>, Double>,
    detailImdbRatingsVisibility: DetailImdbRatingsVisibility,
    episodeProgressMap: Map<Pair<Int, Int>, WatchProgress>,
    watchedEpisodes: Set<Pair<Int, Int>>
): Map<Pair<Int, Int>, Double> = remember(
        episodeImdbRatings,
        detailImdbRatingsVisibility,
        episodeProgressMap,
        watchedEpisodes
    ) {
        episodeImdbRatings.filterKeys { episodeKey ->
            val isWatched = episodeProgressMap[episodeKey]?.isCompleted() == true ||
                watchedEpisodes.contains(episodeKey)
            detailImdbRatingsVisibility.showEpisodeRating(isWatched)
        }
    }

/** Whose suggestions More Like This shows. */
@Composable
internal fun moreLikeThisLabel(moreLikeThisSource: MoreLikeThisSource?): String? = when (moreLikeThisSource) {
        MoreLikeThisSource.TMDB -> stringResource(R.string.detail_more_like_this_powered_by_tmdb)
        MoreLikeThisSource.TRAKT -> stringResource(R.string.detail_more_like_this_powered_by_trakt)
        MoreLikeThisSource.SIMKL -> stringResource(R.string.detail_more_like_this_powered_by_simkl)
        null -> null
    }

/** The tabs over the people row: one for each part the title has, in this order. Null: it has none of that. */
@Composable
internal fun rememberPeopleTabItems(
    cast: FocusRequester?,
    ratings: FocusRequester?,
    moreLikeThis: FocusRequester?,
    trailers: FocusRequester?,
    collection: FocusRequester?,
    collectionName: String
): List<PeopleTabItem> {
    val castLabel = stringResource(R.string.detail_tab_cast)
    val ratingsLabel = stringResource(R.string.detail_tab_ratings)
    val moreLikeThisLabel = stringResource(R.string.detail_tab_more_like_this)
    val trailersLabel = stringResource(R.string.detail_tab_trailer)
    return remember(cast, ratings, moreLikeThis, trailers, collection, collectionName) {
        listOfNotNull(
            cast?.let { PeopleTabItem(PeopleSectionTab.CAST, castLabel, it) },
            ratings?.let { PeopleTabItem(PeopleSectionTab.RATINGS, ratingsLabel, it) },
            moreLikeThis?.let { PeopleTabItem(PeopleSectionTab.MORE_LIKE_THIS, moreLikeThisLabel, it) },
            trailers?.let { PeopleTabItem(PeopleSectionTab.TRAILER, trailersLabel, it) },
            collection?.let { PeopleTabItem(PeopleSectionTab.COLLECTION, collectionName, it) }
        )
    }
}

/** Posters for the season tabs. Null: plain tabs, when not [wanted] or no season has a poster. */
@Composable
internal fun rememberSeasonPosterStyle(meta: Meta, seasons: List<Int>, wanted: Boolean): SeasonPosterTabsStyle? =
    remember(wanted, meta, seasons) {
        if (!wanted) null else resolveSeasonPosters(meta, seasons)?.let { posters ->
            SeasonPosterTabsStyle(posters = seasons.associateWith { season -> posters[season] ?: meta.poster })
        }
    }

/**
 * A page opened for one episode: chooses its season, then calls [onReady] with the episode once it is listed. [onGiveUp]
 * when the title has no such episode.
 */
@Composable
internal fun EntryEpisodeEffect(
    pending: Boolean,
    episodeId: String?,
    season: Int?,
    selectedSeason: Int,
    episodesForSeason: List<Video>,
    onSeasonSelected: (Int) -> Unit,
    onGiveUp: () -> Unit,
    onReady: suspend (episodeId: String) -> Unit
) {
    LaunchedEffect(pending, episodeId, season, selectedSeason, episodesForSeason) {
        if (!pending) return@LaunchedEffect
        if (episodeId == null || season == null) {
            onGiveUp()
            return@LaunchedEffect
        }
        if (season != selectedSeason) {
            onSeasonSelected(season)
            return@LaunchedEffect
        }
        if (episodesForSeason.none { it.id == episodeId }) {
            onGiveUp()
            return@LaunchedEffect
        }

        // Keep late watch-progress updates from replacing the focused row on entry.
        onSeasonSelected(season)
        onReady(episodeId)
    }
}

/** The menu of a season tab. Whatever is chosen also closes it. */
@Composable
internal fun SeasonOptions(
    season: Int,
    seasons: List<Int>,
    isFullyWatched: Boolean,
    onDismiss: () -> Unit,
    onWatched: (Int) -> Unit,
    onUnwatched: (Int) -> Unit,
    onPreviousWatched: (Int) -> Unit
) = SeasonOptionsDialog(
    season = season,
    isFullyWatched = isFullyWatched,
    hasPreviousSeasons = seasons.any { it != 0 && it < season },
    onDismiss = onDismiss,
    onMarkSeasonWatched = { onWatched(season); onDismiss() },
    onMarkSeasonUnwatched = { onUnwatched(season); onDismiss() },
    onMarkPreviousSeasonsWatched = { onPreviousWatched(season); onDismiss() }
)

/** Rate this title: in the tracker's list, and the score this profile keeps itself. */
@Composable
internal fun TitleRatingDialog(
    meta: Meta,
    openedWithId: String,
    media: TrackingMediaReference,
    rating: TrackingRatingState,
    onDismiss: () -> Unit
) {
    val kept = rememberDetailRate(DiscoverTitle(meta.id, meta.apiType, meta.name, meta.poster), openedWithId)
    rating.orKept(kept)?.let { state ->
        RatingDialog(media = media, title = meta.name, state = state, onDismiss = onDismiss, thumb = kept)
    }
}
