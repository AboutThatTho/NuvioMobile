package com.nuvio.tv.ui.screens.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.data.local.savedWatchedPrefs
import com.nuvio.tv.data.local.watchedSeriesFactory
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.TmdbSettings
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.parkMain
import com.nuvio.tv.profileManagerMock
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

@OptIn(ExperimentalCoroutinesApi::class)
class WatchedBadgeSyncFixesTest {

    private val created = mutableListOf<HomeViewModel>()

    @Before
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        created.clear()
        parkMain()
    }

    @Test
    fun `legacy permanent Long MAX_VALUE deadline without fingerprint is treated as stale and heals`() = runTest {
        val stores = ConcurrentHashMap<Int, DataStore<Preferences>>()
        stores[1] = TestPreferencesStore(
            savedWatchedPrefs(
                ids = emptySet(),
                deadlines = mapOf("tt_hp" to Long.MAX_VALUE)
            )
        )
        val activeProfile = MutableStateFlow(1)
        val pm = profileManagerMock(activeProfile, ready = MutableStateFlow(false))
        val holder = WatchedSeriesStateHolder(watchedSeriesFactory(stores), pm, StandardTestDispatcher(testScheduler))
        holder.loadFromDisk(1)
        advanceUntilIdle()

        // Without watched fingerprint argument, legacy behavior is preserved.
        assertTrue(holder.isSeriesValidationFresh("tt_hp"))

        // With current watched episodes fingerprint, legacy Long.MAX_VALUE without stored fingerprint is stale.
        val fp = WatchedSeriesStateHolder.watchedEpisodesFingerprint(setOf(1 to 1, 1 to 2))
        assertFalse(holder.isSeriesValidationFresh("tt_hp", fp))
        assertEquals(setOf("tt_hp"), holder.filterStaleIds(setOf("tt_hp"), mapOf("tt_hp" to fp)))
    }

    @Test
    fun `permanent negative deadline stays fresh until watched episodes change and survives disk reload`() = runTest {
        val stores = ConcurrentHashMap<Int, DataStore<Preferences>>()
        val activeProfile = MutableStateFlow(1)
        val pm = profileManagerMock(activeProfile, ready = MutableStateFlow(false))
        val dispatcher = StandardTestDispatcher(testScheduler)
        val holder = WatchedSeriesStateHolder(watchedSeriesFactory(stores), pm, dispatcher)
        holder.loadFromDisk(1)
        advanceUntilIdle()

        val fpOneEp = WatchedSeriesStateHolder.watchedEpisodesFingerprint(setOf(1 to 1))
        holder.updateIdsWithValidation(
            validatedIds = setOf("tt_hp"),
            profileId = 1,
            revalidateAt = mapOf("tt_hp" to Long.MAX_VALUE),
            forceValidation = true,
            watchedFingerprints = mapOf("tt_hp" to fpOneEp)
        ) { it - "tt_hp" }
        advanceUntilIdle()

        // Same watched episodes -> stays fresh (no redundant re-fetch).
        assertTrue(holder.isSeriesValidationFresh("tt_hp", fpOneEp))
        assertEquals(emptySet<String>(), holder.filterStaleIds(setOf("tt_hp"), mapOf("tt_hp" to fpOneEp)))

        // Simulate app restart by creating a new holder reading from the same DataStore.
        val restored = WatchedSeriesStateHolder(watchedSeriesFactory(stores), pm, dispatcher)
        restored.loadFromDisk(1)
        advanceUntilIdle()

        assertTrue(restored.isSeriesValidationFresh("tt_hp", fpOneEp))

        // User watches episode 2 (synced via Trakt) -> fingerprint changes -> immediately stale!
        val fpTwoEps = WatchedSeriesStateHolder.watchedEpisodesFingerprint(setOf(1 to 1, 1 to 2))
        assertFalse(restored.isSeriesValidationFresh("tt_hp", fpTwoEps))
        assertEquals(setOf("tt_hp"), restored.filterStaleIds(setOf("tt_hp"), mapOf("tt_hp" to fpTwoEps)))
    }

    @Test
    fun `fully watched series becomes stale if an episode is unmarked`() = runTest {
        val stores = ConcurrentHashMap<Int, DataStore<Preferences>>()
        val activeProfile = MutableStateFlow(1)
        val pm = profileManagerMock(activeProfile, ready = MutableStateFlow(false))
        val holder = WatchedSeriesStateHolder(watchedSeriesFactory(stores), pm, StandardTestDispatcher(testScheduler))
        holder.loadFromDisk(1)
        advanceUntilIdle()

        val fpAll = WatchedSeriesStateHolder.watchedEpisodesFingerprint(setOf(1 to 1, 1 to 2))
        holder.updateIdsWithValidation(
            validatedIds = setOf("tt_hp"),
            profileId = 1,
            forceValidation = true,
            watchedFingerprints = mapOf("tt_hp" to fpAll)
        ) { it + "tt_hp" }
        advanceUntilIdle()

        assertTrue(holder.isSeriesValidationFresh("tt_hp", fpAll))

        val fpUnmarked = WatchedSeriesStateHolder.watchedEpisodesFingerprint(setOf(1 to 1))
        assertFalse(holder.isSeriesValidationFresh("tt_hp", fpUnmarked))
    }

    @Test
    fun `anime and show catalogs receive series watched badges and sibling IDs match`() = kotlinx.coroutines.runBlocking {
        val stores = ConcurrentHashMap<Int, DataStore<Preferences>>()
        val activeProfile = MutableStateFlow(1)
        val pm = profileManagerMock(activeProfile, ready = MutableStateFlow(false))
        val holder = WatchedSeriesStateHolder(watchedSeriesFactory(stores), pm, Dispatchers.Unconfined)
        holder.update(setOf("tt1234567"), profileId = 1)

        val tmdbService = mockk<TmdbService>(relaxed = true) {
            every { cachedTmdbId(any()) } returns null
            every { cachedTmdbId("tt9999999") } returns 888
        }
        val repo = mockk<WatchProgressRepository>(relaxed = true) {
            every { observeWatchedMovieIds() } returns MutableStateFlow(setOf("tt0000111", "tmdb:888"))
            every { watchedItems } returns MutableStateFlow(emptyList())
            every { activeProviderOwnsCompletedHistoryProjection() } returns true
        }
        val vm = newHomeViewModel(repo, holder, tmdbService)
        vm.cwLastShowIdSiblings = mapOf(
            "tt1234567" to setOf("tmdb:224372"),
            "tmdb:224372" to setOf("tt1234567")
        )

        val animeRow = CatalogRow(
            addonId = "helium",
            addonName = "Helium",
            addonBaseUrl = "https://helium.example",
            catalogId = "animes",
            catalogName = "Animes Atualizados",
            type = ContentType.UNKNOWN,
            rawType = "anime",
            items = listOf(preview("tmdb:224372", ContentType.UNKNOWN, "anime"))
        )
        val movieRow = CatalogRow(
            addonId = "helium",
            addonName = "Helium",
            addonBaseUrl = "https://helium.example",
            catalogId = "movies",
            catalogName = "Filmes",
            type = ContentType.MOVIE,
            rawType = "movie",
            items = listOf(
                preview("tt0000111:extra", ContentType.MOVIE, "movie"),
                preview("tt9999999", ContentType.MOVIE, "movie")
            )
        )

        vm.reconcilePosterStatusObserversPipeline(listOf(animeRow, movieRow))
        val animeKey = homeItemStatusKey("tmdb:224372", "anime")
        kotlinx.coroutines.withTimeout(2_000L) {
            while (animeKey !in vm._uiState.value.movieWatchedStatus) {
                kotlinx.coroutines.delay(10L)
            }
        }

        assertEquals(true, vm._uiState.value.movieWatchedStatus[animeKey])
        assertEquals(true, vm._uiState.value.movieWatchedStatus[homeItemStatusKey("tt0000111:extra", "movie")])
        assertEquals(true, vm._uiState.value.movieWatchedStatus[homeItemStatusKey("tt9999999", "movie")])
    }

    @Test
    fun `resolveBadgeGroup resolves once and cross-caches siblings without permanent null on failure`() = runTest {
        val metaRepository = mockk<MetaRepository>(relaxed = true)
        val meta = Meta(
            id = "tt1234567",
            type = ContentType.SERIES,
            rawType = "series",
            name = "Harry Potter",
            poster = null,
            posterShape = PosterShape.POSTER,
            background = null,
            logo = null,
            description = null,
            releaseInfo = "2026-",
            imdbRating = null,
            genres = emptyList(),
            runtime = null,
            director = emptyList(),
            writer = emptyList(),
            cast = emptyList(),
            videos = listOf(
                Video(id = "tt1234567:1:1", title = "Ep 1", released = "2026-01-01", thumbnail = null, season = 1, episode = 1, overview = null),
                Video(id = "tt1234567:1:2", title = "Ep 2", released = "2026-01-08", thumbnail = null, season = 1, episode = 2, overview = null)
            ),
            country = null,
            awards = null,
            language = null,
            links = emptyList()
        )
        every { metaRepository.getMetaFromPrimaryAddon("series", "tt1234567") } returns flowOf(NetworkResult.Success(meta))
        every { metaRepository.getMetaFromPrimaryAddon("series", "tt_offline") } returns flowOf(NetworkResult.Error("offline"))
        every { metaRepository.getMetaFromPrimaryAddon("tv", "tt_offline") } returns flowOf(NetworkResult.Error("offline"))
        every { metaRepository.getMetaFromAllAddons("series", "tt_offline") } returns flowOf(NetworkResult.Error("offline"))
        every { metaRepository.getMetaFromAllAddons("tv", "tt_offline") } returns flowOf(NetworkResult.Error("offline"))

        val stores = ConcurrentHashMap<Int, DataStore<Preferences>>()
        val pm = profileManagerMock(MutableStateFlow(1), ready = MutableStateFlow(false))
        val holder = WatchedSeriesStateHolder(watchedSeriesFactory(stores), pm, Dispatchers.Unconfined)
        val vm = newHomeViewModel(
            watchProgressRepository = mockk(relaxed = true),
            watchedSeriesStateHolder = holder,
            tmdbService = mockk(relaxed = true),
            metaRepository = metaRepository
        )

        val resolved = vm.resolveBadgeGroup(listOf("tt1234567", "tmdb:224372"))
        assertEquals(setOf(1 to 1, 1 to 2), resolved)
        assertEquals(setOf(1 to 1, 1 to 2), vm.cwBadgeEpisodeCache["series:tt1234567"])
        assertEquals(setOf(1 to 1, 1 to 2), vm.cwBadgeEpisodeCache["series:tmdb:224372"])
        verify(exactly = 0) { metaRepository.getMetaFromPrimaryAddon(any(), "tmdb:224372") }

        val failed = vm.resolveBadgeGroup(listOf("tt_offline"))
        assertNull(failed)
        assertFalse("Transient failures must not write permanent null into cwBadgeEpisodeCache", vm.cwBadgeEpisodeCache.containsKey("series:tt_offline"))
        assertNotNull(vm.cwBadgeNegativeCacheTimestamps["tt_offline"])
    }

    @Test
    fun `publishBadgeUpdate with resolved override evaluates all shows beyond LRU cache size`() = runTest {
        val stores = ConcurrentHashMap<Int, DataStore<Preferences>>()
        val pm = profileManagerMock(MutableStateFlow(1), ready = MutableStateFlow(false))
        val holder = WatchedSeriesStateHolder(watchedSeriesFactory(stores), pm, StandardTestDispatcher(testScheduler))
        holder.loadFromDisk(1)
        advanceUntilIdle()
        val tmdbService = mockk<TmdbService>(relaxed = true) {
            every { cachedTmdbId(any()) } returns null
        }
        val vm = newHomeViewModel(
            watchProgressRepository = mockk(relaxed = true),
            watchedSeriesStateHolder = holder,
            tmdbService = tmdbService
        )

        // Simulate 300 fully-watched shows — larger than cwBadgeEpisodeCache's bounded size (256).
        val watched = (1..300).associate { i -> "tt${1000000 + i}" to setOf(1 to 1, 1 to 2) }
        watched.keys.chunked(8).forEach { batch ->
            val override = batch.associateWith { setOf(1 to 1, 1 to 2) }
            vm.publishBadgeUpdate(
                allWatchedEpisodes = watched,
                pipelineProfileId = 1,
                resolvedEpisodesOverride = override,
                subsetIds = batch.toSet()
            )
        }
        advanceUntilIdle()

        assertEquals(300, holder.fullyWatchedSeriesIds.value.size)
        assertTrue("tt1000001" in holder.fullyWatchedSeriesIds.value)
        assertTrue("tt1000300" in holder.fullyWatchedSeriesIds.value)
    }

    private fun preview(id: String, type: ContentType, rawType: String) = MetaPreview(
        id = id,
        type = type,
        rawType = rawType,
        name = id,
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        imdbRating = null,
        genres = emptyList()
    )

    private fun newHomeViewModel(
        watchProgressRepository: WatchProgressRepository,
        watchedSeriesStateHolder: WatchedSeriesStateHolder,
        tmdbService: TmdbService,
        metaRepository: MetaRepository = mockk(relaxed = true)
    ): HomeViewModel {
        val profileManager = profileManagerMock(MutableStateFlow(1), ready = MutableStateFlow(false))
        val cwEnrichmentCache = mockk<com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache>(relaxed = true) {
            every { cacheCleared } returns MutableStateFlow(0)
        }
        val viewModel = HomeViewModel(
            episodeShuffleStore = mockk(relaxed = true),
            episodeShuffle = com.nuvio.tv.domain.model.EpisodeShuffle(),
            appContext = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            startupSyncService = mockk(relaxed = true),
            catalogRepository = mockk(relaxed = true),
            watchProgressRepository = watchProgressRepository,
            libraryRepository = mockk(relaxed = true),
            metaRepository = metaRepository,
            collectionsDataStore = mockk(relaxed = true),
            layoutPreferenceDataStore = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            tmdbSettingsDataStore = mockk(relaxed = true),
            mdbListSettingsDataStore = mockk(relaxed = true),
            traktSettingsDataStore = mockk(relaxed = true),
            authSessionNoticeDataStore = mockk(relaxed = true),
            tmdbService = tmdbService,
            tmdbMetadataService = mockk(relaxed = true),
            mdbListRepository = mockk(relaxed = true),
            imdbEpisodeRatingsRepository = mockk(relaxed = true),
            trailerService = mockk(relaxed = true),
            watchedSeriesStateHolder = watchedSeriesStateHolder,
            cwEnrichmentCache = cwEnrichmentCache,
            profileManager = profileManager,
            tvRecommendationManager = mockk(relaxed = true),
            simklSyncRepository = mockk(relaxed = true),
            simklRewatchWriter = mockk(relaxed = true),
            serverCatalog = mockk(relaxed = true),
            calendarRepository = mockk(relaxed = true) {
                every { premieres } returns flowOf(emptyList())
                every { premiereRefreshIds } returns flowOf(emptySet())
            },
            trailerPlayerPool = mockk(relaxed = true),
            backgroundTrailerController = mockk(relaxed = true),
            homeLiveRows = mockk(relaxed = true) {
                every { shownRows } returns MutableStateFlow(emptyList())
                every { names } returns MutableStateFlow(emptyMap())
                every { emptyRowIds } returns MutableStateFlow(emptySet())
                every { vodRows } returns MutableStateFlow(emptyMap())
            }
        )
        viewModel.startupGracePeriodActive = false
        viewModel.currentTmdbSettings = TmdbSettings(enabled = false)
        created += viewModel
        return viewModel
    }
}
