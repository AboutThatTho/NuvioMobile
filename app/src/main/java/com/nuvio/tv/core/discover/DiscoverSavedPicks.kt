package com.nuvio.tv.core.discover

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbDetailsResponse
import com.nuvio.tv.domain.model.DiscoverPick
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.TmdbCollectionFilters
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.domain.model.listedTitles
import com.nuvio.tv.domain.repository.LibraryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

private const val SAVED_WAIT_MS = 5_000L
private const val SAVED_AT_ONCE = 12
private const val SAVED_LOOKUPS = 120
private const val ANIMATION_GENRE = 16
private const val DOCUMENTARY_GENRE = 99
private const val JAPANESE = "ja"
private const val ENDED = "Ended"

/** Surprise Me's draw from what the profile saved to watch: its library's Plan to Watch, or its tracker's watchlist. */
@Singleton
class DiscoverSavedPicks @Inject constructor(
    private val library: LibraryRepository,
    private val tmdbService: TmdbService,
    private val tmdbApi: TmdbApi,
    private val tmdbSettings: TmdbSettingsDataStore
) {
    private val saved: Flow<List<LibraryEntry>> = combine(library.listTabs, library.libraryItems) { tabs, items ->
        val lists = listedTitles(tabs, items).planListKeys
        items.filter { entry -> entry.listKeys.any(lists::contains) && (entry.isFilm || isSeriesLikeType(entry.type)) }
    }.flowOn(Dispatchers.Default)

    val offered: Flow<Boolean> = saved.map { it.isNotEmpty() }.distinctUntilChanged()

    /**
     * Up to [enough] saved titles in a random order that suit [answers], without the ones in [shown]. [fitting] is the
     * profile's rating limit. Titles are looked up a few at a time, so a long list costs no more than a short one.
     */
    suspend fun draw(
        answers: DiscoverAnswers,
        shown: Set<String>,
        enough: Int,
        fitting: suspend (List<DiscoverPick>) -> List<DiscoverPick>
    ): List<DiscoverPick> {
        val slice = answers.slice()
        val language = tmdbSettings.settings.first().language
        val entries = withTimeoutOrNull(SAVED_WAIT_MS) { saved.first() }.orEmpty()
            .filter { (if (it.isFilm) slice.movie else slice.tv) != null }
            .shuffled()
        val drawn = LinkedHashMap<String, DiscoverPick>()
        for (batch in entries.take(SAVED_LOOKUPS + shown.size).chunked(SAVED_AT_ONCE)) {
            val found = coroutineScope { batch.map { async { lookUp(it, answers, shown, language) } }.awaitAll() }.filterNotNull()
            fitting(found).forEach { drawn[it.key] = it }
            if (drawn.size >= enough) break
        }
        return drawn.values.take(enough)
    }

    private suspend fun lookUp(entry: LibraryEntry, answers: DiscoverAnswers, shown: Set<String>, language: String): DiscoverPick? = try {
        val tv = !entry.isFilm
        val id = entry.tmdbId ?: tmdbService.ensureTmdbId(entry.id, if (tv) "tv" else "movie", entry.imdbId)?.toIntOrNull()
        if (id == null || (if (tv) "tv:$id" else "movie:$id") in shown) null
        else {
            val key = BuildConfig.TMDB_API_KEY
            val details = (if (tv) tmdbApi.getTvDetails(id, key, language) else tmdbApi.getMovieDetails(id, key, language)).body()
            details?.takeIf { discoverSavedFits(it, tv, answers) }?.toPick(tv)
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}

private val LibraryEntry.isFilm: Boolean get() = type.equals("movie", ignoreCase = true)

/** Whether a saved title is of the kind and length chosen at the top of Discover. */
internal fun discoverSavedFits(title: TmdbDetailsResponse, tv: Boolean, answers: DiscoverAnswers): Boolean {
    val wanted: TmdbCollectionFilters = answers.slice().let { if (tv) it.tv else it.movie } ?: return false
    val genres = title.genres.orEmpty().map { it.id }
    val kind = when (answers.watch) {
        DiscoverWatch.ANIME -> ANIMATION_GENRE in genres && title.originalLanguage == JAPANESE
        DiscoverWatch.DOCUMENTARY -> DOCUMENTARY_GENRE in genres
        else -> true
    }
    val minutes = (if (tv) title.episodeRunTime?.firstOrNull() ?: title.lastEpisodeToAir?.runtime else title.runtime) ?: 0
    val least = wanted.withRuntimeGte
    val most = wanted.withRuntimeLte
    val length = (least == null || minutes >= least) && (most == null || minutes in 1..most)
    val ended = title.status == ENDED
    val oneSeason = title.seasons.orEmpty().count { (it.seasonNumber ?: 0) > 0 } == 1
    return kind && length && (wanted.withStatus == null || ended) && (wanted.withType == null || (ended && oneSeason))
}
