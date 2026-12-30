package com.nuvio.tv.core.tracking

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.local.WatchProgressSource
import com.nuvio.tv.domain.model.LibrarySourceMode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrackingSourceRepairTest {
    private val controller = mockk<TrackingSourceController>(relaxed = true)
    private val trakt = MutableStateFlow(false)
    private val simkl = MutableStateFlow(true)

    private fun repair(progress: WatchProgressSource, remembered: WatchProgressSource?, library: LibrarySourceMode): TrackingSourceRepair {
        val settings = mockk<TraktSettingsDataStore>(relaxed = true) {
            every { observeWatchProgressSource(1) } returns MutableStateFlow(progress)
            every { librarySourceMode } returns MutableStateFlow(library)
            coEvery { getWatchProgressSource(1) } returns progress
            coEvery { getLibrarySourceMode(1) } returns library
            coEvery { getRememberedWatchProgressSource(1) } returns remembered
            coEvery { getRememberedLibrarySourceMode(1) } returns null
        }
        fun provider(id: TrackingProviderId, on: MutableStateFlow<Boolean>) = mockk<TrackingProgressProvider>(relaxed = true) {
            every { providerId } returns id
            every { isAuthenticated } returns on
        }
        val registry = TrackingProgressProviderRegistry(setOf(provider(TrackingProviderId.TRAKT, trakt), provider(TrackingProviderId.SIMKL, simkl)))
        return TrackingSourceRepair(controller, settings, registry, mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) })
    }

    @Test
    fun `the chosen source comes back once its service is connected, without falling back the other`() = runTest {
        val repair = repair(WatchProgressSource.NUVIO_SYNC, WatchProgressSource.TRAKT, LibrarySourceMode.MDBLIST)
        backgroundScope.launch { repair.watch() }
        advanceTimeBy(5_000)
        coVerify(exactly = 0) { controller.reconcileConnectedProviders(any()) }

        trakt.value = true
        advanceTimeBy(5_000)
        // MDBList isn't connected here; its choice stays as it is.
        coVerify(exactly = 1) { controller.reconcileConnectedProviders(setOf(TrackingProviderId.TRAKT, TrackingProviderId.SIMKL, TrackingProviderId.MDBLIST)) }
    }

    @Test
    fun `Nuvio chosen by hand is left alone`() = runTest {
        repair(WatchProgressSource.NUVIO_SYNC, null, LibrarySourceMode.LOCAL).repair(1, setOf(TrackingProviderId.TRAKT))
        coVerify(exactly = 0) { controller.reconcileConnectedProviders(any()) }
    }
}
