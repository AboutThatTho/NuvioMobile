package com.nuvio.tv.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.data.local.AmbientModeDataStore
import com.nuvio.tv.domain.model.AmbientModeSettings
import com.nuvio.tv.domain.model.AmbientTrendingPeriod
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.ui.screens.ambient.AmbientCatalog
import com.nuvio.tv.ui.screens.ambient.AmbientPhotoAlbum
import com.nuvio.tv.ui.screens.ambient.AmbientPhotos
import com.nuvio.tv.ui.screens.ambient.ambientCatalogs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AmbientModeSettingsUiState(
    val settings: AmbientModeSettings = AmbientModeSettings(),
    val catalogs: List<AmbientCatalog> = emptyList(),
    /** Null until the device has been searched. */
    val albums: List<AmbientPhotoAlbum>? = null
)

@HiltViewModel
class AmbientModeSettingsViewModel @Inject constructor(
    private val dataStore: AmbientModeDataStore,
    private val photos: AmbientPhotos,
    addonRepository: AddonRepository
) : ViewModel() {

    private val albums = MutableStateFlow<List<AmbientPhotoAlbum>?>(null)

    val uiState: StateFlow<AmbientModeSettingsUiState> = combine(
        dataStore.settings,
        addonRepository.getInstalledAddons().map { it.enabledAddons().ambientCatalogs() },
        albums
    ) { settings, catalogs, albums ->
        AmbientModeSettingsUiState(settings = settings, catalogs = catalogs, albums = albums)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AmbientModeSettingsUiState())

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { dataStore.setEnabled(enabled) }
    }

    fun setTimeoutMinutes(minutes: Int) {
        viewModelScope.launch { dataStore.setTimeoutMinutes(minutes) }
    }

    fun setShowDuringMusic(enabled: Boolean) {
        viewModelScope.launch { dataStore.setShowDuringMusic(enabled) }
    }

    fun setIncludeCatalogs(enabled: Boolean) {
        viewModelScope.launch { dataStore.setIncludeCatalogs(enabled) }
    }

    fun setContinueWatchingCount(count: Int) {
        viewModelScope.launch { dataStore.setContinueWatchingCount(count) }
    }

    fun setWatchlistCount(count: Int) {
        viewModelScope.launch { dataStore.setWatchlistCount(count) }
    }

    fun setTrendingMovieCount(count: Int) {
        viewModelScope.launch { dataStore.setTrendingMovieCount(count) }
    }

    fun setTrendingTvCount(count: Int) {
        viewModelScope.launch { dataStore.setTrendingTvCount(count) }
    }

    fun setTrendingPeriod(period: AmbientTrendingPeriod) {
        viewModelScope.launch { dataStore.setTrendingPeriod(period) }
    }

    fun setAllowTvSleep(allow: Boolean) {
        viewModelScope.launch { dataStore.setAllowTvSleep(allow) }
    }

    fun setSlideHoldSeconds(seconds: Int) {
        viewModelScope.launch { dataStore.setSlideHoldSeconds(seconds) }
    }

    fun setUsePhotos(enabled: Boolean) {
        viewModelScope.launch { dataStore.setUsePhotos(enabled) }
    }

    fun setPhotoAlbum(albumId: String?) {
        viewModelScope.launch { dataStore.setPhotoAlbum(albumId) }
    }

    fun loadAlbums() {
        viewModelScope.launch { albums.value = photos.albums() }
    }

    fun setCatalogKeys(keys: List<String>) {
        viewModelScope.launch { dataStore.setCatalogKeys(keys) }
    }
}
