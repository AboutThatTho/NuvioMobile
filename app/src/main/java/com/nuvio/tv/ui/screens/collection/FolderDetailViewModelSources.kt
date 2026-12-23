package com.nuvio.tv.ui.screens.collection

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import com.nuvio.tv.domain.model.TmdbCollectionSource
import com.nuvio.tv.domain.model.TraktCollectionSource
import com.nuvio.tv.core.poster.withCustomPosterUrls
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun FolderDetailViewModel.loadTmdbSourceForTab(tabIndex: Int, source: TmdbCollectionSource, page: Int, append: Boolean) {
    if (append) {
        _uiState.update { s ->
            val tabs = s.tabs.toMutableList()
            val row = tabs.getOrNull(tabIndex)?.catalogRow
            if (row != null) tabs[tabIndex] = tabs[tabIndex].copy(catalogRow = row.copy(isLoading = true))
            s.copy(tabs = tabs)
        }
        rebuildAllTab()
        rebuildFollowLayoutState()
    }
    viewModelScope.launch {
        tmdbCollectionSourceResolver.resolve(source, page).collect { result ->
            when (result) {
                is NetworkResult.Success -> {
                    val posterPattern = layoutPreferenceDataStore.customPosterUrlPattern.first()
                    val enabledScreens = layoutPreferenceDataStore.customPosterEnabledScreens.first()
                    _uiState.update { s ->
                        val tabs = s.tabs.toMutableList()
                        val currentRow = tabs.getOrNull(tabIndex)?.catalogRow
                        val filteredData = result.data.filteredForRelease(
                            hideUnreleased = s.hideUnreleasedContent,
                            treatMissingDateAsUnreleased = true
                        )
                        val row = if (append && currentRow != null) {
                            val existingIds = currentRow.items.map { "${it.apiType}:${it.id}" }.toHashSet()
                            val newItems = filteredData.items.filter { "${it.apiType}:${it.id}" !in existingIds }
                            filteredData.copy(
                                items = currentRow.items + newItems,
                                hasMore = filteredData.hasMore && newItems.isNotEmpty(),
                                isLoading = false
                            )
                        } else {
                            filteredData
                        }
                        if (tabIndex < tabs.size) tabs[tabIndex] = tabs[tabIndex].copy(catalogRow = row.copy(items = discoverVisible(row.items).withCustomPosterUrls(com.nuvio.tv.core.poster.patternForScreen(posterPattern, com.nuvio.tv.core.poster.CustomPosterScreen.COLLECTIONS, enabledScreens))), isLoading = false)
                        s.copy(tabs = tabs)
                    }
                    rebuildAllTab()
                    rebuildFollowLayoutState()
                }
                is NetworkResult.Error -> {
                    _uiState.update { s ->
                        val tabs = s.tabs.toMutableList()
                        val current = tabs.getOrNull(tabIndex)
                        if (current != null) {
                            tabs[tabIndex] = current.copy(
                                isLoading = false,
                                // Titles already there stay: only a source with nothing says what went wrong.
                                error = result.message.takeIf { current.catalogRow?.afterFailure() == null },
                                catalogRow = current.catalogRow?.afterFailure()
                            )
                        }
                        s.copy(tabs = tabs)
                    }
                    rebuildAllTab()
                    rebuildFollowLayoutState()
                }
                NetworkResult.Loading -> {}
            }
        }
    }
}
internal fun FolderDetailViewModel.loadTraktSourceForTab(tabIndex: Int, source: TraktCollectionSource, page: Int, append: Boolean) {
    if (append) {
        _uiState.update { s ->
            val tabs = s.tabs.toMutableList()
            val row = tabs.getOrNull(tabIndex)?.catalogRow
            if (row != null) tabs[tabIndex] = tabs[tabIndex].copy(catalogRow = row.copy(isLoading = true))
            s.copy(tabs = tabs)
        }
        rebuildAllTab()
        rebuildFollowLayoutState()
    }
    viewModelScope.launch {
        traktPublicListSourceResolver.resolve(source, page).collect { result ->
            when (result) {
                is NetworkResult.Success -> {
                    val posterPattern = layoutPreferenceDataStore.customPosterUrlPattern.first()
                    val enabledScreens = layoutPreferenceDataStore.customPosterEnabledScreens.first()
                    _uiState.update { s ->
                        val tabs = s.tabs.toMutableList()
                        val currentRow = tabs.getOrNull(tabIndex)?.catalogRow
                        val filteredData = result.data.filteredForRelease(
                            hideUnreleased = s.hideUnreleasedContent,
                            treatMissingDateAsUnreleased = true
                        )
                        val row = if (append && currentRow != null) {
                            val existingIds = currentRow.items.map { "${it.apiType}:${it.id}" }.toHashSet()
                            val newItems = filteredData.items.filter { "${it.apiType}:${it.id}" !in existingIds }
                            filteredData.copy(
                                items = currentRow.items + newItems,
                                hasMore = filteredData.hasMore && newItems.isNotEmpty(),
                                isLoading = false
                            )
                        } else {
                            filteredData
                        }
                        if (tabIndex < tabs.size) tabs[tabIndex] = tabs[tabIndex].copy(catalogRow = row.copy(items = row.items.withCustomPosterUrls(com.nuvio.tv.core.poster.patternForScreen(posterPattern, com.nuvio.tv.core.poster.CustomPosterScreen.COLLECTIONS, enabledScreens))), isLoading = false)
                        s.copy(tabs = tabs)
                    }
                    rebuildAllTab()
                    rebuildFollowLayoutState()
                }
                is NetworkResult.Error -> {
                    _uiState.update { s ->
                        val tabs = s.tabs.toMutableList()
                        val current = tabs.getOrNull(tabIndex)
                        if (current != null) {
                            tabs[tabIndex] = current.copy(
                                isLoading = false,
                                // Titles already there stay: only a source with nothing says what went wrong.
                                error = result.message.takeIf { current.catalogRow?.afterFailure() == null },
                                catalogRow = current.catalogRow?.afterFailure()
                            )
                        }
                        s.copy(tabs = tabs)
                    }
                    rebuildAllTab()
                    rebuildFollowLayoutState()
                }
                NetworkResult.Loading -> {}
            }
        }
    }
}
internal fun FolderDetailViewModel.buildAddonTabLabels(source: AddonCatalogCollectionSource, catalogName: String?): Pair<String, String> {
    val typeLabel = when (source.type.lowercase()) {
        "movie" -> appContext.getString(R.string.type_movies)
        "series" -> appContext.getString(R.string.type_series_plural)
        else -> source.type.replaceFirstChar { it.uppercase() }
    }
    val baseName = if (!catalogName.isNullOrBlank()) {
        catalogName.replaceFirstChar { it.uppercase() }
    } else {
        typeLabel
    }
    val effectiveGenre = source.genre?.takeIf { it.isNotBlank() && !it.equals("None", ignoreCase = true) }
    val name = effectiveGenre?.let { "$baseName · $it" } ?: baseName
    return name to typeLabel
}
internal fun FolderDetailViewModel.buildTmdbTypeLabel(source: TmdbCollectionSource): String {
    return when (source.sourceType.name) {
        "LIST" -> appContext.getString(R.string.collections_editor_tmdb_default_list)
        "COLLECTION" -> appContext.getString(R.string.collections_editor_tmdb_movie_collection)
        "COMPANY" -> appContext.getString(R.string.collections_editor_tmdb_mode_production)
        "NETWORK" -> appContext.getString(R.string.collections_editor_tmdb_mode_network)
        "PERSON" -> appContext.getString(R.string.collections_editor_tmdb_person_credits)
        "DIRECTOR" -> appContext.getString(R.string.collections_editor_tmdb_director_credits)
        else -> appContext.getString(R.string.collections_editor_tmdb_default_discover)
    }
}
internal fun FolderDetailViewModel.buildTraktTypeLabel(source: TraktCollectionSource): String {
    return when (source.mediaType) {
        com.nuvio.tv.domain.model.TmdbCollectionMediaType.MOVIE -> appContext.getString(R.string.collections_editor_trakt_movie_list)
        com.nuvio.tv.domain.model.TmdbCollectionMediaType.TV -> appContext.getString(R.string.collections_editor_trakt_series_list)
    }
}
internal fun FolderDetailViewModel.buildTmdbSourceKey(source: TmdbCollectionSource): String {
    return buildString {
        append("tmdb_")
        append(source.sourceType.name.lowercase(java.util.Locale.US))
        source.tmdbId?.let {
            append("_")
            append(it)
        }
        append("_")
        append(source.mediaType.value)
        append("_")
        append(source.sortBy.replace('.', '_'))
        if (source.sourceType == com.nuvio.tv.domain.model.TmdbCollectionSourceType.DISCOVER) {
            append("_")
            append(source.filters.hashCode().toUInt().toString(16))
        }
    }
}
internal fun FolderDetailViewModel.buildTraktSourceKey(source: TraktCollectionSource): String {
    return listOf(
        "trakt",
        "list",
        source.traktListId.toString(),
        source.mediaType.value,
        source.sortBy.lowercase(java.util.Locale.US),
        source.sortHow.lowercase(java.util.Locale.US)
    ).joinToString("_")
}
internal fun FolderDetailViewModel.buildCatalogExtraArgs(source: AddonCatalogCollectionSource): Map<String, String> {
    val genre = source.genre?.takeIf { it.isNotBlank() && !it.equals("None", ignoreCase = true) } ?: return emptyMap()
    return mapOf("genre" to genre)
}
