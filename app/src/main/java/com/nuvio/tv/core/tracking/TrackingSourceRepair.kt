package com.nuvio.tv.core.tracking

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.local.WatchProgressSource
import com.nuvio.tv.domain.model.LibrarySourceMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * A library or watch progress source that fell back to Nuvio goes back to the one chosen as soon as its service is
 * connected. Only Settings > Integrations did that before, so Home stayed on Nuvio until that page was opened.
 */
@Singleton
class TrackingSourceRepair @Inject constructor(
    private val controller: TrackingSourceController,
    private val settings: TraktSettingsDataStore,
    private val providers: TrackingProgressProviderRegistry,
    private val profiles: ProfileManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start() { scope.launch { watch() } }

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    internal suspend fun watch() {
        val connected = combine(providers.providers().map { p -> p.isAuthenticated.map { on -> p.providerId.takeIf { on } } }) { it.filterNotNull().toSet() }
        profiles.activeProfileId.flatMapLatest { profile ->
            combine(connected, settings.observeWatchProgressSource(profile), settings.librarySourceMode) { ids, _, _ -> profile to ids }
                // Sign-ins are read one by one after a start or a profile switch.
                .debounce(SETTLE_MS)
        }.collectLatest { (profile, ids) -> repair(profile, ids) }
    }

    internal suspend fun repair(profile: Int, connected: Set<TrackingProviderId>) {
        val progress = settings.getWatchProgressSource(profile)
        val library = settings.getLibrarySourceMode(profile)
        val lost = (progress == WatchProgressSource.NUVIO_SYNC && settings.getRememberedWatchProgressSource(profile)?.providerId in connected) ||
            (library == LibrarySourceMode.LOCAL && settings.getRememberedLibrarySourceMode(profile)?.providerId in connected)
        if (!lost || profiles.activeProfileId.value != profile) return
        // What is chosen now counts as connected: this only puts choices back, it never falls back.
        controller.reconcileConnectedProviders(connected + listOfNotNull(progress.providerId, library.providerId))
    }

    private companion object { const val SETTLE_MS = 1_500L }
}
