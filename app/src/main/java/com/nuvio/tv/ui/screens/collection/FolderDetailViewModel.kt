package com.nuvio.tv.ui.screens.collection

import com.nuvio.tv.domain.model.BackgroundMode
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.tmdb.TmdbCollectionSourceResolver
import com.nuvio.tv.core.util.hasNoReleaseInfo
import com.nuvio.tv.core.util.isUnreleased
import com.nuvio.tv.core.trakt.TraktPublicListSourceResolver
import com.nuvio.tv.data.trailer.TrailerService
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.CollectionSource
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.domain.model.FocusedPosterTrailerPlaybackTarget
import com.nuvio.tv.domain.model.FolderViewMode
import com.nuvio.tv.domain.model.HomeImdbRatingsVisibility
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.screens.home.HomeUiState
import com.nuvio.tv.ui.screens.home.ModernCarouselRowBuildCache
import com.nuvio.tv.domain.repository.CatalogRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FolderDetailUiState(
    val folder: CollectionFolder? = null,
    val collectionTitle: String = "",
    val viewMode: FolderViewMode = FolderViewMode.TABBED_GRID,
    val homeLayout: HomeLayout = HomeLayout.MODERN,
    val homeImdbRatingsVisibility: HomeImdbRatingsVisibility = HomeImdbRatingsVisibility.SHOW_ALL,
    val posterLabelsEnabled: Boolean = true,
    val modernPosterLabelsEnabled: Boolean = false,
    val catalogAddonNameEnabled: Boolean = true,
    val catalogTypeSuffixEnabled: Boolean = true,
    val collectionItemPreviewEnabled: Boolean = false,
    val hideUnreleasedContent: Boolean = false,
    val showFullReleaseDate: Boolean = true,
    val modernLandscapePostersEnabled: Boolean = false,
    val modernHeroFullScreenBackdropEnabled: Boolean = false,
    val homeBackgroundMode: BackgroundMode = BackgroundMode.NORMAL,
    val alwaysShowLandscapeClearlogo: Boolean = false,
    val heroDescriptionAutoScrollEnabled: Boolean = false,
    val focusedPosterBackdropExpandEnabled: Boolean = false,
    val focusedPosterBackdropExpandDelaySeconds: Int = 3,
    val focusedPosterBackdropTrailerEnabled: Boolean = false,
    val focusedPosterBackdropTrailerMuted: Boolean = true,
    val focusedPosterBackdropTrailerPlaybackTarget: FocusedPosterTrailerPlaybackTarget =
        FocusedPosterTrailerPlaybackTarget.HERO_MEDIA,
    val classicFocusGradientEnabled: Boolean = false,
    val posterCardWidthDp: Int = 126,
    val posterCardHeightDp: Int = 189,
    val posterCardCornerRadiusDp: Int = 12,
    val tabs: List<FolderTab> = emptyList(),
    val selectedTabIndex: Int = 0,
    val isLoading: Boolean = true,
    val followLayoutHomeState: HomeUiState? = null,
    val movieWatchedStatus: Map<String, Boolean> = emptyMap()
)

data class FolderTab(
    val label: String,
    val typeLabel: String = "",
    val rawType: String = "",
    val source: CollectionSource? = null,
    val catalogRow: CatalogRow? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val isAllTab: Boolean = false
)

data class FolderDetailGridFocusState(
    val verticalScrollIndex: Int = 0,
    val verticalScrollOffset: Int = 0,
    val focusedItemKey: String? = null,
    val hasSavedFocus: Boolean = false
)

internal const val TRAILER_PREVIEW_DEBOUNCE_MS = 180L

@HiltViewModel
class FolderDetailViewModel @Inject constructor(
    @ApplicationContext internal val appContext: Context,
    savedStateHandle: SavedStateHandle,
    internal val collectionsDataStore: CollectionsDataStore,
    internal val addonRepository: AddonRepository,
    internal val catalogRepository: CatalogRepository,
    internal val layoutPreferenceDataStore: LayoutPreferenceDataStore,
    internal val watchProgressRepository: WatchProgressRepository,
    internal val watchedSeriesStateHolder: com.nuvio.tv.data.local.WatchedSeriesStateHolder,
    internal val tmdbService: com.nuvio.tv.core.tmdb.TmdbService,
    internal val tmdbMetadataService: com.nuvio.tv.core.tmdb.TmdbMetadataService,
    internal val tmdbSettingsDataStore: com.nuvio.tv.data.local.TmdbSettingsDataStore,
    internal val mdbListRepository: com.nuvio.tv.data.repository.MDBListRepository,
    private val mdbListSettingsDataStore: com.nuvio.tv.data.local.MDBListSettingsDataStore,
    internal val metaRepository: com.nuvio.tv.domain.repository.MetaRepository,
    internal val trailerService: TrailerService,
    internal val tmdbCollectionSourceResolver: TmdbCollectionSourceResolver,
    internal val traktPublicListSourceResolver: TraktPublicListSourceResolver,
    internal val trailerPlayerPool: com.nuvio.tv.core.player.TrailerPlayerPool,
    internal val backgroundTrailerController: com.nuvio.tv.core.player.BackgroundTrailerController,
    val posterOptions: com.nuvio.tv.ui.components.posteroptions.PosterOptionsController,
    internal val builtInCatalogs: com.nuvio.tv.core.catalog.BuiltInCatalogs = com.nuvio.tv.core.catalog.BuiltInCatalogs.None,
    private val discoverFolders: com.nuvio.tv.core.discover.DiscoverFolderSupport? = null
) : ViewModel() {

    internal val collectionId: String = savedStateHandle["collectionId"] ?: ""
    internal val folderId: String = savedStateHandle["folderId"] ?: ""

    internal val _uiState = MutableStateFlow(FolderDetailUiState())
    val uiState: StateFlow<FolderDetailUiState> = _uiState.asStateFlow()

    internal var movieWatchedJob: Job? = null
    internal var enrichFocusJob: Job? = null
    internal val enrichedItemIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    internal val backgroundMetaPrefetchedIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    internal val _enrichingItemId = MutableStateFlow<String?>(null)
    val enrichingItemId: StateFlow<String?> = _enrichingItemId.asStateFlow()
    internal val _enrichedPreviews = MutableStateFlow<Map<String, MetaPreview>>(emptyMap())
    val enrichedPreviews: StateFlow<Map<String, MetaPreview>> = _enrichedPreviews.asStateFlow()
    internal val _trailerPreviewUrls = MutableStateFlow<Map<String, String>>(emptyMap())
    val trailerPreviewUrls: StateFlow<Map<String, String>> = _trailerPreviewUrls.asStateFlow()
    internal val _trailerPreviewAudioUrls = MutableStateFlow<Map<String, String>>(emptyMap())
    val trailerPreviewAudioUrls: StateFlow<Map<String, String>> = _trailerPreviewAudioUrls.asStateFlow()
    internal val trailerPreviewLoadingIds = mutableSetOf<String>()
    internal val trailerPreviewNegativeCache = mutableSetOf<String>()
    internal val trailerPreviewYoutubeKeys = mutableMapOf<String, String>()
    internal var continueTrailerInDetails = false
    internal val modernCarouselRowBuildCache = ModernCarouselRowBuildCache()
    internal var activeTrailerPreviewItemId: String? = null
    internal var trailerPreviewRequestVersion: Long = 0L
    internal var trailerPreviewJob: Job? = null

    /** Items for which enrichment was attempted but produced no enriched data. */
    internal val _failedEnrichmentIds = MutableStateFlow<Set<String>>(emptySet())
    val failedEnrichmentIds: StateFlow<Set<String>> = _failedEnrichmentIds.asStateFlow()

    internal val _scrollToTopTrigger = MutableStateFlow(0)
    val scrollToTopTrigger: StateFlow<Int> = _scrollToTopTrigger.asStateFlow()

    internal var adjacentItemPrefetchJob: Job? = null
    internal var pendingAdjacentPrefetchItemId: String? = null
    internal val prefetchedTmdbIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    internal val prefetchedExternalMetaIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    // MDBList batch prefetch for folder detail (follow-layout modern hero)
    internal val mdbBatchNegativeIds: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    internal var mdbBatchJob: Job? = null
    @Volatile internal var mdbBatchHasFired = false
    @Volatile internal var mdbLastFocusedRowKey: String? = null
    @Volatile internal var currentMdbListSettings: com.nuvio.tv.domain.model.MDBListSettings? = null

    internal val _rowsFocusState = MutableStateFlow(com.nuvio.tv.ui.screens.home.HomeScreenFocusState())
    val rowsFocusState: StateFlow<com.nuvio.tv.ui.screens.home.HomeScreenFocusState> = _rowsFocusState.asStateFlow()

    internal val _followLayoutFocusState = MutableStateFlow(com.nuvio.tv.ui.screens.home.HomeScreenFocusState())
    val followLayoutFocusState: StateFlow<com.nuvio.tv.ui.screens.home.HomeScreenFocusState> = _followLayoutFocusState.asStateFlow()

    internal val _tabFocusStates = MutableStateFlow<Map<Int, FolderDetailGridFocusState>>(emptyMap())
    val tabFocusStates: StateFlow<Map<Int, FolderDetailGridFocusState>> = _tabFocusStates.asStateFlow()

    init {
        posterOptions.bind(viewModelScope)
        loadFolder()
        observeWatchedStatusCombined()
        viewModelScope.launch {
            mdbListSettingsDataStore.settings.distinctUntilChanged().collect { currentMdbListSettings = it }
        }
        viewModelScope.launch {
            layoutPreferenceDataStore.focusedPosterTrailerContinueInDetails.collect { enabled ->
                continueTrailerInDetails = enabled
            }
        }
    }

    /** The Discover tile this page shows, if it is one. */
    private val discoverSliceId: String? get() = discoverFolders?.sliceId(collectionId, folderId)
    val discoverSliceSaved: kotlinx.coroutines.flow.Flow<Boolean>?
        get() = discoverSliceId?.let { id -> discoverFolders?.isSaved(id) }

    fun toggleDiscoverSlice() {
        val id = discoverSliceId ?: return
        viewModelScope.launch { discoverFolders?.toggleSaved(id) }
    }

    internal suspend fun discoverVisible(items: List<MetaPreview>): List<MetaPreview> =
        if (discoverSliceId != null) discoverFolders?.withoutSeen(items) ?: items else items

    internal val hasAllTab: Boolean
        get() {
            val state = _uiState.value
            val folder = state.folder ?: return false
            return state.tabs.firstOrNull()?.isAllTab == true && folder.sources.size >= 2
        }

    internal fun String.toCollectionRawType(): String {
        return if (lowercase() == "tv") "series" else this
    }
}

/**
 * Drops unreleased items from a freshly-loaded row when the user toggle is on.
 * [treatMissingDateAsUnreleased] additionally drops items that have no release
 * information at all — used for TMDB- and Trakt-resolved rows, where a missing
 * release date means the title is unannounced (#2793). Addon rows keep the
 * lenient behavior because sparse addon metadata often omits dates for
 * released content.
 */
internal fun CatalogRow.filteredForRelease(
    hideUnreleased: Boolean,
    treatMissingDateAsUnreleased: Boolean = false
): CatalogRow {
    if (!hideUnreleased) return this
    val today = java.time.LocalDate.now()
    val filtered = items.filterNot { item ->
        item.isUnreleased(today) || (treatMissingDateAsUnreleased && item.hasNoReleaseInfo())
    }
    return if (filtered.size == items.size) this else copy(items = filtered)
}
