package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.apps.IconPackInfo
import com.nuvio.tv.core.apps.IconPackManager
import com.nuvio.tv.core.apps.InstalledAppsRepository
import com.nuvio.tv.core.apps.OwnPackDownload
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/*
 * The launcher's icon pack picker in Settings → Appearance. It has its own ViewModel, so Nuvio One's
 * ThemeSettingsViewModel and its tests stay as they are; ThemeSettingsContent only calls
 * IconPackSettingsSection() (see docs/LAUNCHER_RULES.md).
 */

data class IconPackSettingsUiState(
    val installedIconPacks: List<IconPackInfo> = emptyList(),
    val selectedIconPackPackage: String? = null,
    val selectedIconPackName: String? = null,
    val isLoadingIconPacks: Boolean = false
)

@HiltViewModel
class IconPackSettingsViewModel @Inject constructor(
    private val iconPackManager: IconPackManager,
    private val installedAppsRepository: InstalledAppsRepository,
    private val ownPackDownload: OwnPackDownload
) : ViewModel() {

    private val _uiState = MutableStateFlow(IconPackSettingsUiState())
    val uiState: StateFlow<IconPackSettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            installedAppsRepository.selectedIconPack.collectLatest { pack ->
                val name = pack?.let { iconPackManager.installedName(it) ?: it }
                _uiState.update { it.copy(selectedIconPackPackage = pack, selectedIconPackName = name) }
            }
        }
    }

    val ownPackInstalled: StateFlow<Boolean> = installedAppsRepository.ownPackInstalled

    /** Null where the pack can't be downloaded from the app. */
    val ownPackStatus: StateFlow<OwnPackDownload.Status>? = ownPackDownload.status.takeIf { ownPackDownload.available }

    fun downloadOwnPack() = installedAppsRepository.downloadOwnPack(useForAll = true)

    fun select(packageName: String?) = installedAppsRepository.setIconPack(packageName)

    /** Looks for installed icon packs. Only done when the picker is opened, not at start-up. */
    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingIconPacks = true) }
            val packs = runCatching { iconPackManager.getInstalledIconPacks() }.getOrDefault(emptyList())
            _uiState.update { it.copy(installedIconPacks = packs, isLoadingIconPacks = false) }
        }
    }
}
