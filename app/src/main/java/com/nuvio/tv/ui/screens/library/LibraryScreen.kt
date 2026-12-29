package com.nuvio.tv.ui.screens.library

import com.nuvio.tv.ui.components.skinShape
import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.util.tryRequestFocus
import androidx.compose.foundation.layout.statusBarsPadding
import com.nuvio.tv.mobile.rememberIsMobileView
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.core.cloud.CloudLibraryItem
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackInfo
import com.nuvio.tv.domain.model.LibrarySourceMode
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.screens.home.HeroBackdropState
import com.nuvio.tv.ui.screens.stream.PlayerChoiceDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.mobile.besideMenuPill
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.localizedGenreLabel
import com.nuvio.tv.ui.util.restoreGridFocus
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.fittedTo
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.rememberCardDeal
import com.nuvio.tv.ui.screens.collection.CollectionItemPreview
import com.nuvio.tv.ui.screens.collection.withMissingFrom

private const val KEY_REPEAT_THROTTLE_MS = 80L

// A requester can be attached before its card is ready to accept focus.
internal suspend fun requestLibraryFocus(
    attempts: Int = 2,
    retryDelayMs: Long = 16,
    request: () -> Boolean
): Boolean {
    repeat(attempts) { attempt ->
        if (attempt > 0) delay(retryDelayMs)
        try {
            if (request()) return true
        } catch (_: IllegalStateException) {
            // Lazy grid hasn't attached the requester yet.
        }
    }
    return false
}

internal enum class LibraryViewMode {
    Saved,
    Cloud,
    Servers
}

@Composable
internal fun localizedTypeLabel(key: String): String = when (key.lowercase()) {
    LibraryTypeTab.ALL_KEY -> stringResource(R.string.library_type_all)
    else -> localizedContentType(key)
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel = hiltViewModel(),
    serversViewModel: LibraryServersViewModel = hiltViewModel(),
    showBuiltInHeader: Boolean = true,
    onOpenDownloads: () -> Unit,
    onNavigateToDetail: (String, String, String?) -> Unit,
    onNavigateToCatalogSeeAll: (String, String, String) -> Unit = { _, _, _ -> },
    onCloudPlaybackResolved: (CloudLibraryPlaybackInfo) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val watchedMovieIds by viewModel.watchedMovieIds.collectAsState()
    val watchedSeriesIds by viewModel.watchedSeriesIds.collectAsState()
    val activityContext = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDeleteConfirm by remember(uiState.showManageDialog) { mutableStateOf(false) }
    var expandedPicker by remember { mutableStateOf<String?>(null) }
    var selectedViewMode by rememberSaveable { mutableStateOf(LibraryViewMode.Saved) }
    val servers by serversViewModel.servers.collectAsState()
    val serverShelves by serversViewModel.shelves.collectAsState()
    val hasServers = servers.enabledConnections.isNotEmpty()
    val viewModes = remember(hasServers) {
        LibraryViewMode.entries.filter { it != LibraryViewMode.Servers || hasServers }
    }
    val viewMode = selectedViewMode.takeIf { it in viewModes } ?: LibraryViewMode.Saved
    var activeCloudItem by remember { mutableStateOf<CloudLibraryItem?>(null) }
    var pendingCloudPlayback by remember { mutableStateOf<CloudLibraryPlaybackInfo?>(null) }
    var showCloudPlayerChoice by remember { mutableStateOf(false) }
    val primaryFocusRequester = remember { FocusRequester() }
    val selectorFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    var pendingPrimaryFocus by remember { mutableStateOf(true) }
    var serverFocusTarget by remember {
        mutableStateOf(serversViewModel.focusedShelfKey?.let { key -> serversViewModel.focusedIndexes[key]?.let { key to it } })
    }
    // Only read this in effects and focus callbacks, never on every grid recomposition.
    var lastFocusedPosterKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Changing the list, the order or a filter deals the posters out again; anything else shows at once.
    val deal = rememberCardDeal(
        items = uiState.visibleItems,
        arrangement = listOf(uiState.selectedListKey, uiState.selectedTypeTab?.key, uiState.selectedSortOption, uiState.selectedGenre, uiState.selectedYear, uiState.selectedWatchedFilter)
            .takeUnless { uiState.isLoading },
        grid = gridState
    )
    val shownItems = deal.cards
    val gathering = deal.gathering
    // A TV has the tabs and filters fixed at the top and the highlighted title's details beside the posters.
    val withPreview = !com.nuvio.tv.mobile.MobileMode.scaffoldShown && !rememberIsMobileView()
    val visibleItemKeys = remember(shownItems) {
        shownItems.map { "${it.type}:${it.id}" }
    }
    val visibleItemIndexByKey = remember(visibleItemKeys) {
        visibleItemKeys.withIndex().associate { (index, key) -> key to index }
    }
    val posterFocusRequesters = remember(visibleItemKeys) {
        mutableMapOf<String, FocusRequester>()
    }
    val layoutDirection = LocalLayoutDirection.current
    val firstVisiblePosterKey = visibleItemKeys.firstOrNull()
    val firstVisibleCardKey = visibleItemKeys.let { keys ->
        if (layoutDirection == LayoutDirection.Rtl) {
            keys.lastOrNull()  // Last in logical order = rightmost in RTL
        } else {
            keys.firstOrNull() // First in logical order = leftmost in LTR
        }
    }
    val libraryInset = com.nuvio.tv.mobile.mobileDp(NuvioTheme.spacing.xxxl, 16.dp) // Narrower side margin on a phone
    val cardWidthDp = com.nuvio.tv.ui.components.pageCardWidth(uiState.posterCardWidthDp)
    val cardCorner = com.nuvio.tv.ui.components.pageCorner(uiState.posterCardCornerRadiusDp.dp)
    val posterCardStyle = remember(cardWidthDp, cardCorner) {
        com.nuvio.tv.livetv.ui.homePosterCardStyle(cardWidthDp, cardCorner)
    }.let { // No highlight on a phone
        it.copy(focusedBorderWidth = com.nuvio.tv.mobile.mobileDp(it.focusedBorderWidth, 0.dp))
    }

    val routeCloudPlayback: (CloudLibraryPlaybackInfo) -> Unit = { info ->
        scope.launch {
            when (viewModel.getPlayerPreference()) {
                PlayerPreference.INTERNAL -> onCloudPlaybackResolved(info)
                PlayerPreference.EXTERNAL -> {
                    viewModel.launchCloudPlaybackExternally(info, activityContext)
                }
                PlayerPreference.ASK_EVERY_TIME -> {
                    pendingCloudPlayback = info
                    showCloudPlayerChoice = true
                }
            }
        }
    }

    LaunchedEffect(viewMode, uiState.cloudLibrary.isEnabled, uiState.cloudLibrary.isLoaded, uiState.cloudLibrarySettingsVersion) {
        if (viewMode == LibraryViewMode.Cloud) {
            viewModel.ensureCloudLibraryLoaded()
        }
    }

    LaunchedEffect(viewMode, servers.revision) {
        if (viewMode == LibraryViewMode.Servers) serversViewModel.load()
    }

    LaunchedEffect(uiState.isLoading) {
        if (uiState.isLoading) {
            pendingPrimaryFocus = true
        }
    }

    LaunchedEffect(uiState.isLoading, uiState.sourceMode, uiState.listTabs.size) {
        if (!uiState.isLoading && pendingPrimaryFocus && viewMode == LibraryViewMode.Servers && serverFocusTarget != null) {
            pendingPrimaryFocus = false
        }
        if (!uiState.isLoading && pendingPrimaryFocus) {
            val restoreKey = lastFocusedPosterKey
            val restoreIndex = restoreKey?.let { visibleItemIndexByKey[it] }
            val restoreRequester = if (restoreIndex != null && restoreKey != null) {
                posterFocusRequesters.getOrPut(restoreKey) { FocusRequester() }
            } else {
                null
            }

            var focused = false
            if (restoreIndex != null && restoreRequester != null) {
                if (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0) {
                    runCatching { gridState.scrollToItem(restoreIndex) }
                }
                focused = requestLibraryFocus { restoreRequester.requestFocus() }
            }
            if (!focused) {
                requestLibraryFocus { primaryFocusRequester.requestFocus() }
            }
            pendingPrimaryFocus = false
        }
    }

    LaunchedEffect(uiState.sortSelectionVersion, firstVisiblePosterKey, gathering) {
        if (uiState.sortSelectionVersion <= 0L || gathering) return@LaunchedEffect
        val targetKey = firstVisiblePosterKey ?: return@LaunchedEffect
        runCatching { gridState.scrollToItem(0) }
        val targetRequester = posterFocusRequesters.getOrPut(targetKey) { FocusRequester() }
        requestLibraryFocus(attempts = 6, retryDelayMs = 24) { targetRequester.requestFocus() }
    }

    if (uiState.isLoading) {
        val loadingFocusRequester = remember { FocusRequester() }
        val loadingLabel = stringResource(R.string.library_syncing_library)
        LaunchedEffect(uiState.isLoading) {
            loadingFocusRequester.requestFocus()
        }

        Box(
            modifier = Modifier
                .fillMaxSize(),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(loadingFocusRequester)
                    .semantics { contentDescription = loadingLabel }
                    .focusable()
            )
            Column(
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                LoadingIndicator()
                Text(
                    text = stringResource(R.string.library_syncing_library),
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.TextSecondary
                )
            }
        }
        return
    }

    val lastKeyRepeatTime = remember { longArrayOf(0L) }

    val globalLandscape = com.nuvio.tv.ui.components.LocalLandscapePosterMode.current

    val tabs: @Composable () -> Unit = {
        LibraryViewModeRow(
            modifier = Modifier.besideMenuPill(NuvioTheme.spacing.xl),
            modes = viewModes,
            selectedMode = viewMode,
            primaryFocusRequester = primaryFocusRequester,
            onSelected = { mode ->
                selectedViewMode = mode
                expandedPicker = null
            },
            // Refresh belongs to the cloud view only, pinned right in line with the tabs.
            // Downloads beside it (a way in when On Demand is off the menu).
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                if (viewMode == LibraryViewMode.Cloud) {
                    CloudRefreshButton(uiState.cloudLibrary.isRefreshing, viewModel::refreshCloudLibrary)
                }
                if (withPreview && viewMode == LibraryViewMode.Saved && uiState.listManagement != null && uiState.isSourceAvailable) {
                    val free = !uiState.pendingOperation && !uiState.isSyncing
                    NuvioTab(text = stringResource(R.string.library_manage_lists), selected = false, onClick = viewModel::onOpenManageLists, enabled = free)
                    NuvioTab(text = stringResource(if (uiState.isSyncing) R.string.library_syncing_btn else R.string.library_sync_btn), selected = false, onClick = viewModel::onRefresh, enabled = free)
                }
                NuvioTab(text = stringResource(R.string.iptv_od_downloads), selected = false, onClick = onOpenDownloads)
                }
            }
        )
    }
    val filters: @Composable () -> Unit = {
        LibrarySelectorsRow(
            listTabs = uiState.listTabs,
            typeTabs = uiState.availableTypeTabs,
            sortOptions = uiState.availableSortOptions,
            genres = uiState.availableGenres,
            years = uiState.availableYears,
            selectedListKey = uiState.selectedListKey,
            selectedTypeTab = uiState.selectedTypeTab,
            selectedSortOption = uiState.selectedSortOption,
            selectedGenre = uiState.selectedGenre,
            selectedYear = uiState.selectedYear,
            selectedWatchedFilter = uiState.selectedWatchedFilter,
            primaryFocusRequester = selectorFocusRequester,
            upFocusRequester = primaryFocusRequester,
            expandedPicker = expandedPicker,
            onExpandedChange = { picker, shouldExpand ->
                expandedPicker = if (shouldExpand) picker else null
            },
            onSelectList = { key ->
                viewModel.onSelectListTab(key)
                expandedPicker = null
            },
            onSelectType = { type ->
                viewModel.onSelectTypeTab(type)
                expandedPicker = null
            },
            onSelectSort = { sort ->
                viewModel.onSelectSortOption(sort)
                expandedPicker = null
            },
            onSelectGenre = { key ->
                viewModel.onSelectGenre(key)
                expandedPicker = null
            },
            onSelectYear = { key ->
                viewModel.onSelectYear(key)
                expandedPicker = null
            },
            onSelectWatchedFilter = { filter ->
                viewModel.onSelectWatchedFilter(filter)
                expandedPicker = null
            },
            oneLine = withPreview
        )
    }

    Column(Modifier.menuReturn().pageBackground()) {
    if (withPreview) {
        Box(Modifier.padding(start = libraryInset, end = libraryInset, top = NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.sm)) { tabs() }
        // The room for a highlighted tab comes off the page's margin, so the first one lines up.
        if (viewMode == LibraryViewMode.Saved) Box(Modifier.padding(horizontal = libraryInset - NUVIO_TAB_LIFT_ROOM)) { filters() }
    }
    Row(Modifier.weight(1f)) {
    BoxWithConstraints(Modifier.weight(3f)) {
    val gridCardStyle = if (rememberIsMobileView()) posterCardStyle else posterCardStyle.fittedTo(maxWidth - libraryInset * 2, NuvioTheme.spacing.md, globalLandscape)
    LazyVerticalGrid(
        columns = (if (globalLandscape) gridCardStyle.landscapeWidth else gridCardStyle.width).let { card ->
            if (rememberIsMobileView()) com.nuvio.tv.mobile.PhonePosterCells(com.nuvio.tv.mobile.phonePosterCell(globalLandscape), card) // 2-3 posters across
            else GridCells.Adaptive(minSize = card)
        },
        state = gridState,
        modifier = Modifier
            .then(if (rememberIsMobileView()) Modifier.statusBarsPadding() else Modifier) // Clear of the status bar in the mobile view
            .fillMaxSize()
            .restoreGridFocus {
                val key = lastFocusedPosterKey?.takeIf { it in visibleItemIndexByKey } ?: firstVisibleCardKey
                key?.let { posterFocusRequesters[it] }
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount > 0) {
                    val now = System.currentTimeMillis()
                    if (now - lastKeyRepeatTime[0] < KEY_REPEAT_THROTTLE_MS) {
                        return@onPreviewKeyEvent true
                    }
                    lastKeyRepeatTime[0] = now
                }
                false
            },
        contentPadding = PaddingValues(start = com.nuvio.tv.mobile.mobileDp(NuvioTheme.spacing.xxxl, 16.dp), end = com.nuvio.tv.mobile.mobileDp(NuvioTheme.spacing.xxxl, 16.dp), top = if (withPreview) NuvioTheme.spacing.md else NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.xxl),
        horizontalArrangement = com.nuvio.tv.mobile.phonePosterGaps(NuvioTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        // Fork: no page title, as on the other pages (the tabs below say where you are).
        if (!withPreview) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            tabs()
        }
        }

        if (viewMode == LibraryViewMode.Saved) {
            if (!withPreview) item(span = { GridItemSpan(maxLineSpan) }) {
                filters()
            }

            if (!withPreview && uiState.listManagement != null && uiState.isSourceAvailable) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LibraryActionsRow(
                        pending = uiState.pendingOperation,
                        isSyncing = uiState.isSyncing,
                        showManageLists = uiState.listManagement != null,
                        onManageLists = viewModel::onOpenManageLists,
                        onRefresh = viewModel::onRefresh
                    )
                }
            }

            if (shownItems.isEmpty() && !gathering) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val title = when {
                        uiState.sourceMode == LibrarySourceMode.TRAKT && !uiState.isSourceAvailable -> stringResource(R.string.library_empty_trakt_not_auth_title)
                        uiState.sourceMode == LibrarySourceMode.SIMKL && !uiState.isSourceAvailable -> stringResource(R.string.library_empty_simkl_not_auth_title)
                        else -> stringResource(R.string.library_empty_title)
                    }
                    val subtitle = when {
                        uiState.sourceMode == LibrarySourceMode.TRAKT && !uiState.isSourceAvailable -> stringResource(R.string.library_empty_trakt_not_auth_subtitle)
                        uiState.sourceMode == LibrarySourceMode.SIMKL && !uiState.isSourceAvailable -> stringResource(R.string.library_empty_simkl_not_auth_subtitle)
                        uiState.sourceMode == LibrarySourceMode.TRAKT || uiState.sourceMode == LibrarySourceMode.MDBLIST -> stringResource(R.string.library_empty_trakt_hint)
                        uiState.sourceMode == LibrarySourceMode.SIMKL -> stringResource(R.string.library_empty_simkl_hint)
                        else -> stringResource(R.string.library_empty_local_hint)
                    }
                    EmptyScreenState(
                        title = title,
                        subtitle = subtitle,
                        icon = Icons.Default.BookmarkBorder,
                        modifier = Modifier.padding(vertical = NuvioTheme.spacing.xl),
                        height = Dp.Unspecified
                    )
                }
            }

            items(shownItems, key = { "${it.type}:${it.id}" }, contentType = { "poster" }) { item ->
                val focusKey = "${item.type}:${item.id}"
                val isSeries = item.type.equals("series", ignoreCase = true) || item.type.equals("tv", ignoreCase = true)
                val previewForLongPress = remember(item) {
                    item.toMetaPreview().copy(posterShape = PosterShape.POSTER)
                }
                GridContentCard(
                    item = previewForLongPress,
                    modifier = with(deal) { Modifier.dealt(focusKey) },
                    posterCardStyle = gridCardStyle,
                    isWatched = if (isSeries) item.id in watchedSeriesIds else item.id in watchedMovieIds,
                    isInLibrary = false,
                    focusRequester = posterFocusRequesters.getOrPut(focusKey) { FocusRequester() },
                    showLabel = true,
                    onFocused = {
                        lastFocusedPosterKey = focusKey
                        viewModel.prefetchMetaOnFocus(item.id, item.type)
                    },
                    onClick = {
                        lastFocusedPosterKey = focusKey
                        val backdrop = viewModel.getCachedBackdrop(item.id, item.type)
                        HeroBackdropState.update(backdrop)
                        onNavigateToDetail(item.id, item.type, item.addonBaseUrl)
                    },
                    onLongPress = {
                        lastFocusedPosterKey = focusKey
                        viewModel.posterOptions.show(previewForLongPress, item.addonBaseUrl)
                    }
                )
            }
        } else if (viewMode == LibraryViewMode.Servers) {
            libraryServerContent(
                shelves = serverShelves,
                posterCardStyle = posterCardStyle,
                rowInset = libraryInset,
                focusTarget = serverFocusTarget,
                focusedIndexes = serversViewModel.focusedIndexes,
                onItemFocused = { shelfKey, index ->
                    val target = serverFocusTarget
                    if (target == null || target == shelfKey to index) {
                        serverFocusTarget = null
                        serversViewModel.onItemFocused(shelfKey, index)
                    }
                },
                isWatched = { item ->
                    val isSeries = item.apiType.equals("series", ignoreCase = true) || item.apiType.equals("tv", ignoreCase = true)
                    if (isSeries) item.id in watchedSeriesIds else item.id in watchedMovieIds
                },
                onItemClick = { itemId, itemType, addonBaseUrl -> onNavigateToDetail(itemId, itemType, addonBaseUrl) },
                onSeeAll = { row -> onNavigateToCatalogSeeAll(row.catalogId, row.addonId, row.apiType) },
                onItemLongPress = { item, addonBaseUrl -> viewModel.posterOptions.show(item, addonBaseUrl) },
                onRetry = serversViewModel::retry
            )
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                CloudLibrarySelectorsRow(
                    providerOptions = uiState.availableCloudProviders,
                    typeOptions = uiState.availableCloudTypes,
                    selectedProviderId = uiState.selectedCloudProviderId,
                    selectedType = uiState.selectedCloudType,
                    upFocusRequester = primaryFocusRequester,
                    expandedPicker = expandedPicker,
                    onExpandedChange = { picker, shouldExpand ->
                        expandedPicker = if (shouldExpand) picker else null
                    },
                    onSelectProvider = { providerId ->
                        viewModel.onSelectCloudProvider(providerId)
                        expandedPicker = null
                    },
                    onSelectType = { type ->
                        viewModel.onSelectCloudType(type)
                        expandedPicker = null
                    }
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                CloudLibrarySearchRow(
                    query = uiState.cloudSearchQuery,
                    onQueryChange = viewModel::onCloudSearchQueryChange
                )
            }

            if (uiState.cloudLibrary.isRefreshing && uiState.visibleCloudItems.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    CloudLibraryLoadingState()
                }
            } else if (!uiState.cloudLibrary.isEnabled) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyScreenState(
                        title = stringResource(R.string.cloud_library_disabled_title),
                        subtitle = stringResource(R.string.cloud_library_disabled_message),
                        icon = Icons.Default.BookmarkBorder,
                        height = 260.dp
                    )
                }
            } else if (!uiState.cloudLibrary.hasConnectedProvider) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyScreenState(
                        title = stringResource(R.string.cloud_library_connect_title),
                        subtitle = stringResource(R.string.cloud_library_connect_message),
                        icon = Icons.Default.BookmarkBorder,
                        height = 260.dp
                    )
                }
            } else if (uiState.cloudLibrary.items.isEmpty() && uiState.cloudLibrary.providers.any { it.errorMessage != null }) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyScreenState(
                        title = stringResource(R.string.error_generic),
                        subtitle = uiState.cloudLibrary.providers.firstNotNullOfOrNull { it.errorMessage },
                        icon = Icons.Default.BookmarkBorder,
                        height = 300.dp,
                        onRetry = viewModel::refreshCloudLibrary
                    )
                }
            } else if (uiState.visibleCloudItems.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyScreenState(
                        title = stringResource(R.string.cloud_library_empty_title),
                        subtitle = stringResource(R.string.cloud_library_empty_message),
                        icon = Icons.Default.BookmarkBorder,
                        height = 260.dp
                    )
                }
            }

            items(
                items = uiState.visibleCloudItems,
                key = { it.stableKey },
                span = { GridItemSpan(maxLineSpan) }
            ) { item ->
                CloudLibraryCard(
                    item = item,
                    isResolving = uiState.resolvingCloudFileKey?.startsWith(item.stableKey) == true,
                    onClick = {
                        viewModel.openCloudItem(item) { opened ->
                            val playableFiles = opened.playableFiles
                            when (playableFiles.size) {
                                0 -> viewModel.onCloudItemHasNoPlayableFiles()
                                1 -> viewModel.resolveCloudPlayback(opened, playableFiles.first(), routeCloudPlayback)
                                else -> activeCloudItem = opened
                            }
                        }
                    }
                )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm)) }
    }
    }
    if (withPreview && viewMode == LibraryViewMode.Saved && shownItems.isNotEmpty()) LibraryPreview(
        items = shownItems,
        focusedIndex = { lastFocusedPosterKey?.let { visibleItemIndexByKey[it] } ?: 0 },
        viewModel = viewModel,
        showRating = uiState.showImdbRatings,
        modifier = Modifier.weight(1f).padding(top = NuvioTheme.spacing.md, end = libraryInset, bottom = NuvioTheme.spacing.xl)
    )
    }
    }

    if (uiState.showManageDialog && uiState.listManagement != null) {
        ManageListsDialog(
            capabilities = requireNotNull(uiState.listManagement),
            tabs = uiState.listTabs,
            selectedKey = uiState.manageSelectedListKey,
            errorMessage = uiState.errorMessage,
            pending = uiState.pendingOperation,
            onSelect = viewModel::onSelectManageList,
            onCreate = viewModel::onStartCreateList,
            onEdit = viewModel::onStartEditList,
            onMoveUp = viewModel::onMoveSelectedListUp,
            onMoveDown = viewModel::onMoveSelectedListDown,
            onDelete = { showDeleteConfirm = true },
            onDismiss = viewModel::onCloseManageLists
        )
    }

    if (showDeleteConfirm && uiState.showManageDialog) {
        ConfirmDeleteDialog(
            pending = uiState.pendingOperation,
            onConfirm = {
                showDeleteConfirm = false
                viewModel.onDeleteSelectedList()
            },
            onCancel = { showDeleteConfirm = false }
        )
    }

    val listEditor = uiState.listEditorState
    if (listEditor != null && uiState.showManageDialog && uiState.listManagement != null) {
        ListEditorDialog(
            capabilities = requireNotNull(uiState.listManagement),
            state = listEditor,
            pending = uiState.pendingOperation,
            onNameChanged = viewModel::onUpdateEditorName,
            onDescriptionChanged = viewModel::onUpdateEditorDescription,
            onPrivacyChanged = viewModel::onUpdateEditorPrivacy,
            onSave = viewModel::onSubmitEditor,
            onCancel = viewModel::onCancelEditor
        )
    }

    activeCloudItem?.let { item ->
        CloudFilePickerDialog(
            item = item,
            resolvingFileKey = uiState.resolvingCloudFileKey,
            onPlay = { file ->
                viewModel.resolveCloudPlayback(item, file) { info ->
                    activeCloudItem = null
                    routeCloudPlayback(info)
                }
            },
            onDismiss = { activeCloudItem = null }
        )
    }

    if (showCloudPlayerChoice && pendingCloudPlayback != null) {
        PlayerChoiceDialog(
            onInternalSelected = {
                showCloudPlayerChoice = false
                pendingCloudPlayback?.let(onCloudPlaybackResolved)
                pendingCloudPlayback = null
            },
            onExternalSelected = {
                showCloudPlayerChoice = false
                val info = pendingCloudPlayback
                pendingCloudPlayback = null
                if (info != null) {
                    scope.launch { viewModel.launchCloudPlaybackExternally(info, activityContext) }
                }
            },
            onDismiss = {
                showCloudPlayerChoice = false
                pendingCloudPlayback = null
            }
        )
    }

    val transientMessage = uiState.transientMessage
    if (!transientMessage.isNullOrBlank()) {
        Box(
            modifier = Modifier
                .fillMaxSize(),
            contentAlignment = androidx.compose.ui.Alignment.TopCenter
        ) {
            Text(
                text = transientMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.TextPrimary,
                modifier = Modifier
                    .padding(top = NuvioTheme.spacing.xl)
                    .background(NuvioTheme.colors.BackgroundElevated, skinShape(NuvioTheme.skin.parts.overlayCorner))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }
    }

    val posterOptionsState by viewModel.posterOptions.state.collectAsState()
    com.nuvio.tv.ui.components.posteroptions.PosterOptionsHost(
        state = posterOptionsState,
        controller = viewModel.posterOptions,
        onNavigateToDetail = { id, type, addonBaseUrl ->
            onNavigateToDetail(id, type, addonBaseUrl.takeIf { it.isNotBlank() })
        }
    )
}

/** The highlighted title's details beside the posters. It reads the highlight by itself, so a step doesn't draw the page again. */
@Composable
private fun LibraryPreview(items: List<LibraryEntry>, focusedIndex: () -> Int, viewModel: LibraryViewModel, showRating: Boolean, modifier: Modifier) {
    val entry = items.getOrNull(focusedIndex())
    val meta by viewModel.focusedMeta.collectAsState()
    val item = remember(entry, meta) {
        val own = entry?.toMetaPreview()
        meta?.takeIf { it.id == own?.id }?.let { own?.withMissingFrom(it) } ?: own
    }
    CollectionItemPreview(item, showRating, modifier)
}
