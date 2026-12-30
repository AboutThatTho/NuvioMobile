package com.nuvio.tv.core.tmdb

import com.nuvio.tv.core.tmdb.TmdbMetadataService.EpisodeSeasonKey
import android.util.Log
import com.nuvio.tv.data.remote.api.TmdbRecommendationResult
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.nuvio.tv.BuildConfig

private const val TAG = "TmdbMetadataService"
private val TMDB_API_KEY = BuildConfig.TMDB_API_KEY

suspend fun TmdbMetadataService.fetchEpisodeEnrichment(
    tmdbId: String,
    seasonNumbers: List<Int>,
    language: String = "en"
): Map<Pair<Int, Int>, TmdbEpisodeEnrichment> = withContext(ioDispatcher) {
    val numericId = tmdbId.toIntOrNull() ?: return@withContext emptyMap()
    val normalizedLanguage = normalizeTmdbLanguage(language)
    val semaphore = Semaphore(TMDB_SEASON_REQUEST_CONCURRENCY)
    val seasonResults = coroutineScope {
        seasonNumbers.distinct().map { season ->
            async { fetchEpisodeSeason(EpisodeSeasonKey(numericId, season, normalizedLanguage), semaphore) }
        }.awaitAll()
    }
    buildMap {
        seasonResults.forEach(::putAll)
    }
}

internal suspend fun TmdbMetadataService.fetchEpisodeSeason(
    key: EpisodeSeasonKey,
    semaphore: Semaphore
): Map<Pair<Int, Int>, TmdbEpisodeEnrichment> {
    while (true) {
        cachedSeason(key)?.let { return it }
        val existing = episodeSeasonRequests[key] ?: semaphore.withPermit {
            // Claim the season only when this batch has room to start it.
            val request = CompletableDeferred<Map<Pair<Int, Int>, TmdbEpisodeEnrichment>>()
            episodeSeasonRequests.putIfAbsent(key, request) ?: return requestEpisodeSeason(key, request)
        }

        try {
            return existing.await()
        } catch (e: CancellationException) {
            // A caller still waiting can take over when the request owner leaves.
            currentCoroutineContext().ensureActive()
        }
    }
}

internal suspend fun TmdbMetadataService.requestEpisodeSeason(
    key: EpisodeSeasonKey,
    request: CompletableDeferred<Map<Pair<Int, Int>, TmdbEpisodeEnrichment>>
): Map<Pair<Int, Int>, TmdbEpisodeEnrichment> {
    try {
        // Another batch may have finished while we waited for a permit.
        cachedSeason(key)?.let {
            request.complete(it)
            return it
        }
        val body = tmdbApi.getTvSeasonDetails(key.tmdbId, key.season, TMDB_API_KEY, key.language).body()
        val seasonPoster = body?.posterPath
            ?.takeIf { it.isNotBlank() }
            ?.let { "https://image.tmdb.org/t/p/w500$it" }
        val result = body?.episodes.orEmpty().mapNotNull { episode ->
            val episodeNumber = episode.episodeNumber ?: return@mapNotNull null
            (key.season to episodeNumber) to episode.toEnrichment(seasonPoster)
        }.toMap()
        if (result.isNotEmpty()) {
            cacheSeason(key, result)
            request.complete(result)
        }
        return result
    } catch (e: CancellationException) {
        episodeSeasonRequests.remove(key, request)
        request.cancel(e)
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Failed to fetch TMDB season ${key.season}: ${e.message}")
        return emptyMap()
    } finally {
        episodeSeasonRequests.remove(key, request)
        if (!request.isCompleted) request.complete(emptyMap())
    }
}
suspend fun TmdbMetadataService.fetchMoreLikeThis(
    tmdbId: String,
    contentType: ContentType,
    language: String = "en",
    maxItems: Int = 12
): List<MetaPreview> = withContext(ioDispatcher) {
    val normalizedLanguage = normalizeTmdbLanguage(language)
    val itemLimit = maxItems.coerceAtLeast(1)
    val cacheKey = "$tmdbId:${contentType.name}:$normalizedLanguage:more_like:$itemLimit"
    moreLikeThisCache[cacheKey]?.let { return@withContext it }

    val numericId = tmdbId.toIntOrNull() ?: return@withContext emptyList()
    val tmdbType = when (contentType) {
        ContentType.SERIES, ContentType.TV -> "tv"
        else -> "movie"
    }

    val includeImageLanguage = buildString {
        append(normalizedLanguage.substringBefore("-"))
        append(",")
        append(normalizedLanguage)
        append(",en,null")
    }

    try {
        val recommendations = when (tmdbType) {
            "tv" -> tmdbApi.getTvRecommendations(numericId, TMDB_API_KEY, normalizedLanguage).body()
            else -> tmdbApi.getMovieRecommendations(numericId, TMDB_API_KEY, normalizedLanguage).body()
        }

        val rawResults = recommendations?.results
            .orEmpty()
            .filter { it.id > 0 }
        val languageCode = normalizedLanguage.substringBefore("-")
        val sortedResults = rawResults
            .sortedWith(
                compareByDescending<TmdbRecommendationResult> {
                    it.originalLanguage?.equals(languageCode, ignoreCase = true) == true
                }
                    .thenByDescending { it.voteCount ?: 0 }
                    .thenByDescending { it.voteAverage ?: 0.0 }
            )
        val qualityFilteredResults = sortedResults.filter { rec ->
            val voteCount = rec.voteCount ?: 0
            val voteAverage = rec.voteAverage ?: 0.0
            val localized = rec.originalLanguage?.equals(languageCode, ignoreCase = true) == true
            localized || voteCount >= 20 || voteAverage >= 6.0
        }
        val recommendationResults = (if (qualityFilteredResults.isNotEmpty()) {
            qualityFilteredResults
        } else {
            sortedResults
        }).take(itemLimit)

        val items = coroutineScope {
            recommendationResults.map { rec ->
                async {
                    val recTmdbType = when (rec.mediaType?.trim()?.lowercase()) {
                        "tv" -> "tv"
                        "movie" -> "movie"
                        else -> tmdbType
                    }
                    val recContentType = if (recTmdbType == "tv") ContentType.SERIES else ContentType.MOVIE
                    val title = rec.title?.takeIf { it.isNotBlank() }
                        ?: rec.name?.takeIf { it.isNotBlank() }
                        ?: rec.originalTitle?.takeIf { it.isNotBlank() }
                        ?: rec.originalName?.takeIf { it.isNotBlank() }
                        ?: return@async null

                    val localizedBackdropPath = runCatching {
                        when (recTmdbType) {
                            "tv" -> tmdbApi.getTvImages(rec.id, TMDB_API_KEY, includeImageLanguage).body()
                            else -> tmdbApi.getMovieImages(rec.id, TMDB_API_KEY, includeImageLanguage).body()
                        }
                    }.getOrNull()?.let { images ->
                        selectBestLocalizedImagePath(
                            images = images.backdrops.orEmpty(),
                            normalizedLanguage = normalizedLanguage
                        )
                    }

                    val backdrop = buildImageUrl(localizedBackdropPath ?: rec.backdropPath, size = "w1280")
                    val fallbackPoster = buildImageUrl(rec.posterPath, size = "w780")

                    val releaseInfo = if (recTmdbType == "tv") {
                        val startYear = rec.firstAirDate.yearPart()
                        if (startYear != null) {
                            val tvDetails = runCatching {
                                tmdbApi.getTvDetails(rec.id, TMDB_API_KEY, normalizedLanguage).body()
                            }.getOrNull()
                            val status = tvDetails?.status
                            val endYear = tvDetails?.lastAirDate.yearPart()
                            buildShowYearRange(startYear, endYear, status)
                        } else null
                    } else {
                        rec.releaseDate.yearPart()
                    }

                    MetaPreview(
                        id = "tmdb:${rec.id}",
                        type = recContentType,
                        name = title,
                        poster = backdrop ?: fallbackPoster,
                        posterShape = PosterShape.LANDSCAPE,
                        background = backdrop,
                        logo = null,
                        description = rec.overview?.takeIf { it.isNotBlank() },
                        releaseInfo = releaseInfo,
                        imdbRating = rec.voteAverage?.toFloat(),
                        genres = emptyList(),
                        landscapePoster = backdrop,
                        rawPosterUrl = fallbackPoster
                    )
                }
            }.awaitAll().filterNotNull()
        }

        moreLikeThisCache[cacheKey] = items
        items
    } catch (e: Exception) {
        Log.w(TAG, "Failed to fetch recommendations for $tmdbId: ${e.message}")
        emptyList()
    }
}
suspend fun TmdbMetadataService.fetchMovieCollection(
    collectionId: Int,
    language: String = "en"
): TmdbMovieCollection = withContext(ioDispatcher) {
    val normalizedLanguage = normalizeTmdbLanguage(language)
    val cacheKey = "$collectionId:$normalizedLanguage:collection"
    collectionCache[cacheKey]?.let { return@withContext it }

    try {
        val collectionResponse = tmdbApi.getCollectionDetails(collectionId, TMDB_API_KEY, normalizedLanguage).body()
        val rawParts = collectionResponse?.parts.orEmpty()
        val isCjkLanguage = normalizedLanguage.startsWith("ja") ||
            normalizedLanguage.startsWith("ko") ||
            normalizedLanguage.startsWith("zh")
        val englishCollection = if (
            normalizedLanguage != "en" &&
            !isCjkLanguage &&
            (
                containsCjkOrHangul(collectionResponse?.name ?: "") ||
                collectionPartsContainCjkTitles(rawParts)
            )
        ) {
            runCatching {
                tmdbApi.getCollectionDetails(collectionId, TMDB_API_KEY, "en").body()
            }.getOrNull()
        } else {
            null
        }
        val englishTitlesById = englishCollectionTitlesById(englishCollection?.parts.orEmpty())
        val resolvedCollectionName = resolveDisplayLabel(
            localized = collectionResponse?.name,
            original = null,
            fallbackEnglish = englishCollection?.name,
            preferredLanguage = normalizedLanguage
        )

        // Show in release order
        val sortedParts = rawParts.sortedBy { it.releaseDate?.takeIf(String::isNotBlank) ?: "9999" }

        val includeImageLanguage = buildString {
            append(normalizedLanguage.substringBefore("-"))
            append(",")
            append(normalizedLanguage)
            append(",en,null")
        }

        val items = coroutineScope {
            sortedParts.map { part ->
                async {
                    val title = resolveDisplayLabel(
                        localized = part.title,
                        original = part.originalTitle,
                        fallbackEnglish = englishTitlesById[part.id],
                        preferredLanguage = normalizedLanguage
                    ) ?: return@async null

                    val localizedBackdropPath = runCatching {
                        tmdbApi.getMovieImages(part.id, TMDB_API_KEY, includeImageLanguage).body()
                    }.getOrNull()?.let { images ->
                        selectBestLocalizedImagePath(
                            images = images.backdrops.orEmpty(),
                            normalizedLanguage = normalizedLanguage
                        )
                    }

                    val backdrop = buildImageUrl(localizedBackdropPath ?: part.backdropPath, size = "w1280")
                    val fallbackPoster = buildImageUrl(part.posterPath, size = "w780")
                    val releaseInfo = part.releaseDate?.take(4)

                    MetaPreview(
                        id = "tmdb:${part.id}",
                        type = ContentType.MOVIE,
                        name = title,
                        poster = backdrop ?: fallbackPoster,
                        posterShape = PosterShape.LANDSCAPE,
                        background = backdrop,
                        logo = null,
                        description = part.overview?.takeIf { it.isNotBlank() },
                        releaseInfo = releaseInfo,
                        imdbRating = part.voteAverage?.toFloat(),
                        genres = emptyList(),
                        landscapePoster = backdrop,
                        rawPosterUrl = fallbackPoster
                    )
                }
            }.awaitAll().filterNotNull()
        }
        val collection = TmdbMovieCollection(
            name = resolvedCollectionName,
            items = items
        )
        collectionCache[cacheKey] = collection
        collection
    } catch (e: Exception) {
        Log.w(TAG, "Failed to fetch collection for $collectionId: ${e.message}")
        TmdbMovieCollection(name = null, items = emptyList())
    }
}
