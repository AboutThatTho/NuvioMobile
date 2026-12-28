package com.nuvio.tv.ui.screens.ambient

import android.content.Context
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.LibraryListTab
import com.nuvio.tv.domain.model.LibrarySourceMode
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.repository.LibraryRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.tmdb.MetaPreviewEnricher
import com.nuvio.tv.core.util.filterReleasedItems
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.domain.model.AmbientModeSettings
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.model.skipStep
import com.nuvio.tv.domain.model.supportsExtra
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.ui.screens.home.shouldShowOnHome
import com.nuvio.tv.ui.screens.home.extractYear
import com.nuvio.tv.ui.util.localizedGenreLabel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

private const val ITEMS_PER_CATALOG = 10
private const val MAX_SLIDES = 30
private const val MAX_GENRES = 3

@Singleton
class AmbientSlideLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val addonRepository: AddonRepository,
    private val serverCatalog: ServerCatalog,
    private val catalogRepository: CatalogRepository,
    private val layoutPreferenceDataStore: LayoutPreferenceDataStore,
    private val tmdbSettingsDataStore: TmdbSettingsDataStore,
    private val metaPreviewEnricher: MetaPreviewEnricher,
    private val watchProgressRepository: WatchProgressRepository,
    private val libraryRepository: LibraryRepository,
    private val tmdbApi: TmdbApi,
    private val metaRepository: MetaRepository
) {
    /** Catalog-only loading for the Home hero carousel, retaining dev's catalogue labels and item actions. */
    suspend fun load(selectedKeys: List<String>): List<AmbientSlide> {
        val catalogs = loadCatalogArtwork(selectedKeys)
        return toSlides(catalogs.items, catalogs.names)
    }

    /** Ambient can mix catalog artwork with the opted-in personal and trending sources. */
    suspend fun load(
        settings: AmbientModeSettings,
        homeContinueWatching: List<ContinueWatchingItem>? = null
    ): List<AmbientSlide> = coroutineScope {
        val sources = settings.artwork
        val language = tmdbSettingsDataStore.settings.value.language
        val catalogTask = if (sources.includeCatalogs) async {
            try {
                withTimeoutOrNull(15_000L) { loadCatalogArtwork(settings.catalogKeys, isolateFailures = true) }
                    ?: CatalogArtwork()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CatalogArtwork()
            }
        } else null
        val rows = buildList {
            if (sources.continueWatchingCount > 0) add(async {
                fillMissingMetadata(safely { loadContinueWatching(homeContinueWatching, sources.continueWatchingCount) })
            })
            if (sources.watchlistCount > 0) add(async {
                fillMissingMetadata(safely { loadWatchlist(sources.watchlistCount) })
            })
            if (sources.trendingMovieCount > 0) add(async {
                safely { loadTrending("movie", sources.trendingPeriod.apiValue, sources.trendingMovieCount, language) }
            })
            if (sources.trendingTvCount > 0) add(async {
                safely { loadTrending("tv", sources.trendingPeriod.apiValue, sources.trendingTvCount, language) }
            })
        }.awaitAll()
        val catalogs = catalogTask?.await() ?: CatalogArtwork()
        toSlides((listOf(catalogs.items) + rows).interleave(), catalogs.names)
    }

    private data class CatalogArtwork(
        val items: List<MetaPreview> = emptyList(),
        val names: Map<String, String> = emptyMap()
    )

    private suspend fun loadCatalogArtwork(
        selectedKeys: List<String>,
        isolateFailures: Boolean = false
    ): CatalogArtwork = coroutineScope {
        val addons = addonRepository.getInstalledAddons().first().enabledAddons() +
            serverCatalog.addons.first()
        val catalogs = addons.ambientCatalogs()
        val keys = selectedKeys.ifEmpty { layoutPreferenceDataStore.heroCatalogSelections.first() }
        val chosen = keys
            .mapNotNull { key -> catalogs.firstOrNull { it.key == key } }
            .ifEmpty { catalogs.filter { it.catalog.shouldShowOnHome() }.take(1) }
            .take(AmbientModeSettings.MAX_CATALOGS)
        val hideUnreleased = layoutPreferenceDataStore.hideUnreleasedContent.first()
        val rows = chosen.map { entry ->
            async {
                if (isolateFailures) safely { fetchItems(entry, hideUnreleased) }
                else fetchItems(entry, hideUnreleased)
            }
        }.awaitAll()
        val names = HashMap<String, String>()
        rows.forEachIndexed { i, row ->
            row.forEach { names.putIfAbsent(it.slideKey(), chosen[i].catalog.name) }
        }
        CatalogArtwork(rows.interleave(), names)
    }

    private suspend fun toSlides(items: List<MetaPreview>, catalogNames: Map<String, String>): List<AmbientSlide> {
        val distinctItems = items.distinctBy { it.slideKey() }.take(MAX_SLIDES)
        val tmdbSettings = tmdbSettingsDataStore.settings.value
        val useTmdb = tmdbSettings.enabled &&
            (tmdbSettings.useArtwork || tmdbSettings.useBasicInfo || tmdbSettings.useDetails)
        val enriched = if (useTmdb) metaPreviewEnricher.enrich(distinctItems, tmdbSettings) else distinctItems
        return enriched.mapNotNull { it.toSlide(catalogNames[it.slideKey()]) }.shuffled()
    }

    private suspend fun loadContinueWatching(
        homeItems: List<ContinueWatchingItem>?,
        count: Int
    ): List<MetaPreview> {
        val items = homeItems?.mapNotNull { item ->
            when (item) {
                is ContinueWatchingItem.InProgress -> item.progress.let { progress ->
                    preview(progress.contentId, progress.contentType, progress.name,
                        progress.poster, progress.backdrop, progress.logo, item.genres, item.releaseInfo)
                }
                is ContinueWatchingItem.NextUp -> item.info.takeIf { it.hasAired }?.let { info ->
                    preview(info.contentId, info.contentType, info.name,
                        info.poster, info.backdrop, info.logo, info.genres, info.releaseInfo)
                }
            }
        } ?: watchProgressRepository.continueWatching.first().sortedByDescending { it.lastWatched }.map {
            preview(it.contentId, it.contentType, it.name, it.poster, it.backdrop, it.logo)
        }
        return items.filter { it.type == ContentType.MOVIE || it.type == ContentType.SERIES }
            .distinctBy { "${it.apiType}:${it.id}" }.take(count)
    }

    private suspend fun loadWatchlist(count: Int): List<MetaPreview> {
        val entries = combine(
            libraryRepository.sourceMode,
            libraryRepository.libraryItems,
            libraryRepository.listTabs
        ) { mode, items, tabs ->
            val watchlistKeys = tabs.filter { it.type == LibraryListTab.Type.WATCHLIST }.map { it.key }.toSet()
            if (mode == LibrarySourceMode.LOCAL) items
            else items.filter { item -> item.listKeys.any { it in watchlistKeys } }
        }.first()
        return entries.sortedByDescending { it.listedAt }
            .map { it.toMetaPreview() }
            .filter { it.type == ContentType.MOVIE || it.type == ContentType.SERIES }
            .distinctBy { "${it.apiType}:${it.id}" }.take(count)
    }

    private suspend fun loadTrending(mediaType: String, period: String, count: Int, language: String): List<MetaPreview> {
        if (BuildConfig.TMDB_API_KEY.isBlank()) return emptyList()
        val today = LocalDate.now()
        return tmdbApi.getAmbientTrending(mediaType, period, BuildConfig.TMDB_API_KEY, language)
            .body()?.results.orEmpty().asSequence()
            .filter { item ->
                val date = if (mediaType == "movie") item.releaseDate else item.firstAirDate
                item.adult != true && !item.backdropPath.isNullOrBlank() &&
                    date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { !it.isAfter(today) } == true
            }
            .mapNotNull { item ->
                val title = (if (mediaType == "movie") item.title else item.name)
                    ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                preview(
                    "tmdb:${item.id}", if (mediaType == "movie") "movie" else "series",
                    title, item.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" },
                    "https://image.tmdb.org/t/p/w1280${item.backdropPath}", null,
                    genres = ambientTmdbGenreNames(item.genreIds.orEmpty()),
                    releaseInfo = if (mediaType == "movie") item.releaseDate else item.firstAirDate
                )
            }.take(count).toList()
    }

    private fun preview(
        id: String,
        type: String,
        title: String,
        poster: String?,
        backdrop: String?,
        logo: String?,
        genres: List<String> = emptyList(),
        releaseInfo: String? = null
    ): MetaPreview = MetaPreview(
        id = id, type = ContentType.fromString(type), rawType = type,
        name = title, poster = poster, posterShape = PosterShape.POSTER,
        background = backdrop, logo = logo, description = null, releaseInfo = releaseInfo,
        imdbRating = null, genres = genres
    )

    // Personal sources may have artwork but not genres or release information.
    // Reuse cached addon metadata first, fetching only when something is missing.
    private suspend fun fillMissingMetadata(items: List<MetaPreview>): List<MetaPreview> = coroutineScope {
        val semaphore = Semaphore(4)
        items.map { item ->
            async {
                if (!item.needsAmbientMetadata()) return@async item
                semaphore.withPermit {
                    val cached = try {
                        metaRepository.getCachedMeta(item.apiType, item.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    val partial = cached?.let { item.withAmbientMetadata(it) } ?: item
                    if (!partial.needsAmbientMetadata()) return@withPermit partial
                    try {
                        val meta = withTimeoutOrNull(5_000L) {
                            (metaRepository.getMetaFromAllAddons(item.apiType, item.id)
                                .first { it !is NetworkResult.Loading } as? NetworkResult.Success)?.data
                        }
                        meta?.let { partial.withAmbientMetadata(it) } ?: partial
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        partial
                    }
                }
            }
        }.awaitAll()
    }

    private fun MetaPreview.needsAmbientMetadata(): Boolean =
        (background.isNullOrBlank() && landscapePoster.isNullOrBlank()) ||
            genres.isEmpty() || ambientReleaseYear() == null

    private fun MetaPreview.ambientReleaseYear(): String? =
        extractYear(releaseInfo) ?: extractYear(released)

    private fun MetaPreview.withAmbientMetadata(meta: com.nuvio.tv.domain.model.Meta): MetaPreview = copy(
        background = background?.takeIf { it.isNotBlank() } ?: meta.background,
        landscapePoster = landscapePoster?.takeIf { it.isNotBlank() } ?: meta.landscapePoster,
        logo = logo?.takeIf { it.isNotBlank() } ?: meta.logo,
        genres = genres.ifEmpty { meta.genres },
        releaseInfo = releaseInfo?.takeIf { extractYear(it) != null } ?: meta.releaseInfo,
        released = released?.takeIf { extractYear(it) != null } ?: meta.released
    )

    private suspend fun safely(load: suspend () -> List<MetaPreview>): List<MetaPreview> = try {
        withTimeoutOrNull(15_000L) { load() }.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    private suspend fun fetchItems(entry: AmbientCatalog, hideUnreleased: Boolean): List<MetaPreview> {
        val result = catalogRepository.getCatalog(
            addonBaseUrl = entry.addon.baseUrl,
            addonId = entry.addon.id,
            addonName = entry.addon.displayName,
            catalogId = entry.catalog.id,
            catalogName = entry.catalog.name,
            type = entry.catalog.apiType,
            skip = 0,
            skipStep = entry.catalog.skipStep(),
            supportsSkip = entry.catalog.supportsExtra("skip")
        ).firstOrNull { it !is NetworkResult.Loading }
        val row = (result as? NetworkResult.Success)?.data ?: return emptyList()
        val visible = if (hideUnreleased) row.filterReleasedItems(LocalDate.now()) else row
        return visible.items.take(ITEMS_PER_CATALOG)
    }

    private fun List<List<MetaPreview>>.interleave(): List<MetaPreview> {
        val longest = maxOfOrNull { it.size } ?: 0
        return (0 until longest).flatMap { index -> mapNotNull { it.getOrNull(index) } }
    }

    private fun MetaPreview.slideKey() = "$apiType:$id"

    private fun MetaPreview.toSlide(catalogName: String?): AmbientSlide? {
        val backdrop = background?.takeIf { it.isNotBlank() }
            ?: landscapePoster?.takeIf { it.isNotBlank() }
            ?: return null
        return AmbientSlide(
            id = slideKey(),
            title = name,
            backdropUrl = backdrop,
            logoUrl = logo?.takeIf { it.isNotBlank() },
            genres = genres.take(MAX_GENRES).map { localizedGenreLabel(context, it) },
            itemId = id,
            apiType = apiType,
            rating = imdbRating?.let { String.format("%.1f", it) },
            year = ambientReleaseYear(),
            catalogName = catalogName?.takeIf { it.isNotBlank() },
            item = this
        )
    }
}
