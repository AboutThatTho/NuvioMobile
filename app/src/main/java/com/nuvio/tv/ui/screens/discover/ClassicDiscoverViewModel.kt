package com.nuvio.tv.ui.screens.discover

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.poster.CustomPosterScreen
import com.nuvio.tv.data.local.DiscoverStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.catalogRowLegacyKey
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.model.mergeCatalogPage
import com.nuvio.tv.domain.model.nextCatalogSkip
import com.nuvio.tv.domain.model.skipStep
import com.nuvio.tv.domain.model.supportsExtra
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.core.util.isUnreleased
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject

/** One add-on catalog the classic Discover can show. */
@Immutable
data class ClassicCatalog(
    val key: String,
    val addonId: String,
    val addonName: String,
    val addonBaseUrl: String,
    val id: String,
    val name: String,
    val type: String,
    val genres: List<String>,
    /** It answers only with a genre, so the first one stands in for All. */
    val genreRequired: Boolean,
    val supportsSkip: Boolean,
    val skipStep: Int
)

@Immutable
data class ClassicDiscoverState(
    /** The add-ons have been read. */
    val ready: Boolean = false,
    val catalogs: List<ClassicCatalog> = emptyList(),
    val catalog: ClassicCatalog? = null,
    val genre: String? = null,
    val items: List<MetaPreview> = emptyList(),
    val loading: Boolean = false,
    val hasMore: Boolean = false,
    val failed: Boolean = false
)

/** The catalogs that can be browsed: not those that need a search, or an answer the page can't give. */
internal fun classicCatalogs(addons: List<Addon>): List<ClassicCatalog> = addons.flatMap { addon ->
    addon.catalogs.mapNotNull { catalog ->
        val required = (catalog.extra.filter { it.isRequired }.map { it.name } + catalog.extraRequired).map { it.trim().lowercase(Locale.ROOT) }.toSet()
        val genres = catalog.extra.firstOrNull { it.name.equals(GENRE, ignoreCase = true) }?.options.orEmpty().filter(String::isNotBlank).distinct()
        if ((required - setOf(GENRE, "skip")).isNotEmpty() || (GENRE in required && genres.isEmpty())) return@mapNotNull null
        ClassicCatalog(
            key = catalogRowLegacyKey(addon.id, catalog.apiType, catalog.id),
            addonId = addon.id,
            addonName = addon.displayName,
            addonBaseUrl = addon.baseUrl,
            id = catalog.id,
            name = catalog.name,
            type = catalog.apiType,
            genres = genres,
            genreRequired = GENRE in required,
            supportsSkip = catalog.supportsExtra("skip"),
            skipStep = catalog.skipStep()
        )
    }
}.distinctBy { it.key }

/** Base Nuvio's Discover: one add-on catalog at a time, picked by type, catalog and genre. */
@HiltViewModel
class ClassicDiscoverViewModel @Inject constructor(
    private val addonRepository: AddonRepository,
    private val serverCatalog: ServerCatalog,
    private val catalogRepository: CatalogRepository,
    private val store: DiscoverStore,
    private val layout: LayoutPreferenceDataStore,
    watchProgress: WatchProgressRepository,
    watchedSeries: WatchedSeriesStateHolder
) : ViewModel() {
    private val _state = MutableStateFlow(ClassicDiscoverState())
    val state: StateFlow<ClassicDiscoverState> = _state.asStateFlow()
    val watchedMovies: StateFlow<Set<String>> =
        watchProgress.observeWatchedMovieIds().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val watchedShows: StateFlow<Set<String>> = watchedSeries.fullyWatchedSeriesIds
    val labels: StateFlow<Boolean> = layout.posterLabelsEnabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val addonNames: StateFlow<Boolean> = layout.catalogAddonNameEnabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private var row: CatalogRow? = null
    private var loadJob: Job? = null
    private var chosen = false

    init {
        viewModelScope.launch {
            combine(addonRepository.getInstalledAddons(), serverCatalog.searchAddons) { own, servers -> classicCatalogs(own.enabledAddons() + servers) }
                .distinctUntilChanged()
                .catch { emit(emptyList()) }
                .collect(::showCatalogs)
        }
    }

    /** The add-ons can still be coming in, so the catalog last used is looked for again until one is chosen here. */
    private suspend fun showCatalogs(catalogs: List<ClassicCatalog>) {
        val now = _state.value.catalog
        val current = catalogs.firstOrNull { it.key == now?.key }
        val saved = if (chosen) null else store.current().settings.classicCatalog.let { key -> catalogs.firstOrNull { it.key == key } }
        val next = saved ?: current ?: catalogs.firstOrNull()
        _state.update { it.copy(ready = true, catalogs = catalogs) }
        if (next != now || next == null) open(next)
    }

    fun chooseType(type: String) {
        if (type != _state.value.catalog?.type) _state.value.catalogs.firstOrNull { it.type == type }?.let(::choose)
    }

    fun chooseCatalog(key: String) {
        if (key != _state.value.catalog?.key) _state.value.catalogs.firstOrNull { it.key == key }?.let(::choose)
    }

    private fun choose(catalog: ClassicCatalog) {
        chosen = true
        viewModelScope.launch { store.update { it.copy(classicCatalog = catalog.key) } }
        open(catalog)
    }

    fun chooseGenre(genre: String?) {
        if (genre != _state.value.genre) open(_state.value.catalog, genre)
    }

    fun retry() = open(_state.value.catalog, _state.value.genre)

    private fun open(catalog: ClassicCatalog?, genre: String? = catalog?.genres?.firstOrNull()?.takeIf { catalog.genreRequired }) {
        loadJob?.cancel()
        row = null
        _state.update { it.copy(catalog = catalog, genre = genre, items = emptyList(), loading = catalog != null, hasMore = catalog != null, failed = false) }
        if (catalog != null) load(catalog, genre)
    }

    fun loadMore() {
        val state = _state.value
        if (state.loading || !state.hasMore) return
        _state.update { it.copy(loading = true) }
        load(state.catalog ?: return, state.genre)
    }

    /** Goes on past pages with nothing new to show (all of it unreleased, or seen on the page before). */
    private fun load(catalog: ClassicCatalog, genre: String?) {
        loadJob = viewModelScope.launch {
            val hideUnreleased = layout.hideUnreleasedContent.first()
            val shown = _state.value.items.size
            var items = _state.value.items
            var failed = false
            for (page in 1..MAX_EMPTY_PAGES) {
                val got = page(catalog, genre, row?.nextCatalogSkip() ?: 0)
                if (got == null) {
                    failed = true
                    break
                }
                val merged = row?.mergeCatalogPage(got) ?: got.copy(items = got.items.distinctBy { "${it.apiType}:${it.id}" })
                row = merged
                items = if (hideUnreleased) LocalDate.now().let { today -> merged.items.filterNot { it.isUnreleased(today) } } else merged.items
                if (items.size > shown || !merged.hasMore) break
            }
            // A page further on that fails ends the list; only an empty page says so.
            _state.update { it.copy(items = items, loading = false, hasMore = !failed && row?.hasMore == true, failed = failed && items.isEmpty()) }
        }
    }

    private suspend fun page(catalog: ClassicCatalog, genre: String?, skip: Int): CatalogRow? = catalogRepository.getCatalog(
        addonBaseUrl = catalog.addonBaseUrl,
        addonId = catalog.addonId,
        addonName = catalog.addonName,
        catalogId = catalog.id,
        catalogName = catalog.name,
        type = catalog.type,
        skip = skip,
        skipStep = catalog.skipStep,
        extraArgs = if (genre == null) emptyMap() else mapOf(GENRE to genre),
        supportsSkip = catalog.supportsSkip,
        posterScreen = CustomPosterScreen.SEARCH
    ).first { it !is NetworkResult.Loading }.let { (it as? NetworkResult.Success)?.data }

    private companion object {
        const val MAX_EMPTY_PAGES = 5
    }
}

private const val GENRE = "genre"
