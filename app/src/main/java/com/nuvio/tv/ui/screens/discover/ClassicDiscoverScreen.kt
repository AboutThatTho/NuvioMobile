package com.nuvio.tv.ui.screens.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.livetv.ui.rememberHomePosterCardStyle
import com.nuvio.tv.mobile.PhonePosterCells
import com.nuvio.tv.mobile.besideMenuPill
import com.nuvio.tv.mobile.mobileDp
import com.nuvio.tv.mobile.phonePosterCell
import com.nuvio.tv.mobile.phonePosterGaps
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.ErrorState
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.LocalLandscapePosterMode
import com.nuvio.tv.ui.components.fittedTo
import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsHost
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsViewModel
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.home.HeroBackdropState
import com.nuvio.tv.ui.screens.library.LibraryDropdownPicker
import com.nuvio.tv.ui.screens.library.LibraryOption
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.dpadRepeatThrottle
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.localizedGenreLabel
import com.nuvio.tv.ui.util.restoreGridFocus
import kotlinx.coroutines.launch

private const val LOAD_AHEAD = 10
private const val ALL_GENRES = ""

private fun MetaPreview.gridKey() = "$apiType:$id"

/** What the classic Discover can be told to do. */
internal class ClassicDiscoverActions(
    val onType: (String) -> Unit = {},
    val onCatalog: (String) -> Unit = {},
    val onGenre: (String?) -> Unit = {},
    val onMore: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onOpen: (MetaPreview) -> Unit = {},
    val onOptions: (MetaPreview) -> Unit = {}
)

/** Discover with Personalized Discover off: base Nuvio's page, one add-on catalog at a time. */
@Composable
internal fun ClassicDiscoverScreen(
    onOpenTitle: (id: String, type: String, addonBaseUrl: String?) -> Unit,
    viewModel: ClassicDiscoverViewModel = hiltViewModel(),
    options: PosterOptionsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val movies by viewModel.watchedMovies.collectAsStateWithLifecycle()
    val shows by viewModel.watchedShows.collectAsStateWithLifecycle()
    val labels by viewModel.labels.collectAsStateWithLifecycle()
    val addonNames by viewModel.addonNames.collectAsStateWithLifecycle()
    ClassicDiscoverContent(
        state = state,
        labels = labels,
        addonNames = addonNames,
        isWatched = { if (it.apiType.equals("movie", ignoreCase = true)) it.id in movies else it.id in shows },
        actions = ClassicDiscoverActions(
            onType = viewModel::chooseType,
            onCatalog = viewModel::chooseCatalog,
            onGenre = viewModel::chooseGenre,
            onMore = viewModel::loadMore,
            onRetry = viewModel::retry,
            onOpen = {
                HeroBackdropState.update(it.backdropUrl)
                onOpenTitle(it.id, it.apiType, state.catalog?.addonBaseUrl)
            },
            onOptions = { options.controller.show(it, state.catalog?.addonBaseUrl.orEmpty()) }
        )
    )
    val optionsState by options.controller.state.collectAsStateWithLifecycle()
    PosterOptionsHost(
        calendarBell = true,
        state = optionsState,
        controller = options.controller,
        onNavigateToDetail = { id, type, addon -> onOpenTitle(id, type, addon) }
    )
}

@Composable
internal fun ClassicDiscoverContent(
    state: ClassicDiscoverState,
    labels: Boolean,
    addonNames: Boolean,
    isWatched: (MetaPreview) -> Boolean,
    actions: ClassicDiscoverActions
) {
    val grid = rememberLazyGridState()
    val firstPicker = remember { FocusRequester() }
    val posters = remember(state.catalog?.key, state.genre) { HashMap<String, FocusRequester>() }
    var lastPoster by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var onPoster by remember { mutableStateOf(false) }

    // Coming back from a title lands on it again; otherwise the page starts on its first choice.
    LaunchedEffect(state.ready) {
        if (!state.ready) return@LaunchedEffect
        // Its poster is laid out a moment later, so its place is made here if it isn't there yet.
        val target = lastPoster?.takeIf { key -> state.items.any { it.gridKey() == key } }?.let { posters.getOrPut(it) { FocusRequester() } }
        if (target?.requestFocusAfterFrames() != true) firstPicker.requestFocusAfterFrames()
    }
    BackHandler(enabled = onPoster) {
        onPoster = false
        scope.launch {
            grid.scrollToItem(0) // Further down, the choices aren't laid out
            firstPicker.requestFocusAfterFrames()
        }
    }
    LaunchedEffect(grid, state.items.size, state.hasMore, state.loading) {
        if (!state.hasMore || state.loading) return@LaunchedEffect
        snapshotFlow { grid.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - LOAD_AHEAD } }
            .collect { if (it) actions.onMore() }
    }

    val phone = rememberIsMobileView()
    val landscape = LocalLandscapePosterMode.current
    val edge = mobileDp(NuvioTheme.spacing.xxxl, 16.dp)
    val homeStyle = rememberHomePosterCardStyle().let { it.copy(focusedBorderWidth = mobileDp(it.focusedBorderWidth, 0.dp)) } // No highlight on a phone
    BoxWithConstraints(Modifier.fillMaxSize().pageBackground().menuReturn()) {
        val style = if (phone) homeStyle else homeStyle.fittedTo(maxWidth - edge * 2, NuvioTheme.spacing.md, landscape)
        val card = if (landscape) style.landscapeWidth else style.width
        LazyVerticalGrid(
            columns = if (phone) PhonePosterCells(phonePosterCell(landscape), card) else GridCells.Adaptive(minSize = card),
            state = grid,
            modifier = Modifier
                .then(if (phone) Modifier.statusBarsPadding() else Modifier)
                .fillMaxSize()
                .restoreGridFocus { posters[lastPoster] ?: firstPicker }
                .dpadRepeatThrottle(),
            contentPadding = PaddingValues(start = edge, end = edge, top = NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.xxl),
            horizontalArrangement = phonePosterGaps(NuvioTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            wide("title") {
                Box(Modifier.besideMenuPill(NuvioTheme.spacing.xl)) { DiscoverPageTitle(stringResource(R.string.nav_discover)) }
            }
            if (state.catalog != null) wide("pickers") {
                Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                    ClassicPickers(state, firstPicker, actions)
                    if (addonNames) Text(
                        text = stringResource(R.string.catalog_see_all_from, state.catalog.addonName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextSecondary
                    )
                }
            }
            items(state.items, key = { it.gridKey() }, contentType = { "poster" }) { item ->
                val key = item.gridKey()
                GridContentCard(
                    item = item,
                    posterCardStyle = style,
                    showLabel = labels,
                    isWatched = isWatched(item),
                    modifier = Modifier.onFocusChanged { if (it.hasFocus) onPoster = true else if (lastPoster == key) onPoster = false },
                    focusRequester = posters.getOrPut(key) { FocusRequester() },
                    onFocused = { lastPoster = key },
                    onClick = {
                        lastPoster = key
                        actions.onOpen(item)
                    },
                    onLongPress = {
                        lastPoster = key
                        actions.onOptions(item)
                    }
                )
            }
            when {
                state.loading || !state.ready -> wide("loading") {
                    Box(Modifier.fillMaxWidth().padding(vertical = NuvioTheme.spacing.xxl), contentAlignment = Alignment.Center) { LoadingIndicator() }
                }
                state.failed -> wide("failed") { ErrorState(message = "", onRetry = actions.onRetry, modifier = Modifier.fillMaxWidth()) }
                state.catalog == null -> wide("none") {
                    EmptyScreenState(stringResource(R.string.discover_classic_none), stringResource(R.string.discover_classic_none_sub), Icons.Default.GridView, height = Dp.Unspecified)
                }
                state.items.isEmpty() -> wide("empty") {
                    EmptyScreenState(stringResource(R.string.catalog_see_all_empty_title), stringResource(R.string.catalog_see_all_empty_subtitle), Icons.Default.GridView, height = Dp.Unspecified)
                }
            }
        }
    }
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key) { content() }

/** Type, Catalog and Genre: one line, or on an upright phone the catalog, whose names run long, on a line of its own. */
@Composable
private fun ClassicPickers(state: ClassicDiscoverState, first: FocusRequester, actions: ClassicDiscoverActions) {
    val catalog = state.catalog ?: return
    var open by remember { mutableStateOf<String?>(null) }
    val types = remember(state.catalogs) { state.catalogs.map { it.type }.distinct() }
    val sameType = remember(state.catalogs, catalog.type) { state.catalogs.filter { it.type == catalog.type } }
    // Two add-ons can both have a "Popular": those say whose they are.
    fun nameOf(it: ClassicCatalog) = if (sameType.count { other -> other.name == it.name } > 1) "${it.name} · ${it.addonName}" else it.name

    @Composable
    fun Picker(id: String, title: Int, value: String, selected: String, options: List<LibraryOption>, modifier: Modifier, onPick: (String) -> Unit) =
        LibraryDropdownPicker(
            modifier = modifier,
            title = stringResource(title),
            value = value,
            selectedValue = selected,
            expanded = open == id,
            options = options,
            onExpandedChange = { open = if (it) id else null },
            onSelect = {
                open = null
                onPick(it.value)
            }
        )

    @Composable
    fun Type(modifier: Modifier) = Picker(
        "type", R.string.library_filter_type, localizedContentType(catalog.type), catalog.type,
        types.map { LibraryOption(localizedContentType(it), it) }, modifier.focusRequester(first), actions.onType
    )

    @Composable
    fun Catalog(modifier: Modifier) = Picker(
        "catalog", R.string.catalog_see_all_title_fallback, nameOf(catalog), catalog.key,
        sameType.map { LibraryOption(nameOf(it), it.key) }, modifier, actions.onCatalog
    )

    @Composable
    fun Genre(modifier: Modifier) {
        val all = stringResource(R.string.library_type_all)
        Picker(
            "genre", R.string.library_filter_genre, state.genre?.let { localizedGenreLabel(it) } ?: all, state.genre ?: ALL_GENRES,
            listOfNotNull(LibraryOption(all, ALL_GENRES).takeUnless { catalog.genreRequired }) + catalog.genres.map { LibraryOption(localizedGenreLabel(it), it) },
            modifier
        ) { actions.onGenre(it.ifEmpty { null }) }
    }

    val gap = Arrangement.spacedBy(NuvioTheme.spacing.md)
    val phone = rememberIsMobileView()
    Column(verticalArrangement = gap) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            Type(Modifier.weight(1f))
            if (!phone) Catalog(Modifier.weight(1f))
            if (catalog.genres.isNotEmpty()) Genre(Modifier.weight(1f))
        }
        if (phone) Catalog(Modifier.fillMaxWidth())
    }
}
