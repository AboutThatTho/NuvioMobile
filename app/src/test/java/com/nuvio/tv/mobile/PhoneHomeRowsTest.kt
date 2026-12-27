package com.nuvio.tv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.nuvio.tv.livetv.home.AddHomeRowDialog
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.home.HomeRowOptionsDialog
import com.nuvio.tv.livetv.home.HomeRowsSetupViewModel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.ui.screens.addon.CatalogOrderItem
import com.nuvio.tv.ui.screens.addon.CatalogOrderScreen
import com.nuvio.tv.ui.screens.addon.CatalogOrderUiState
import com.nuvio.tv.ui.screens.addon.CatalogOrderViewModel
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Home's rows on an upright phone: the list of them, and the pop-ups that add and change one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneHomeRowsTest {
    @get:Rule val compose = createComposeRule()

    private val sports = HomeLiveRow.sports("")
    private val rows = mockk<HomeRowsSetupViewModel>(relaxed = true) {
        every { playlistNames } returns MutableStateFlow(true)
        every { liveSettings } returns MutableStateFlow(LiveTvSettings())
        every { liveRowShown } returns MutableStateFlow(true)
        every { customGroups } returns MutableStateFlow(emptyList())
        every { this@mockk.rows } returns MutableStateFlow(listOf(sports))
        every { names } returns MutableStateFlow(mapOf(sports.id to "Sports"))
        every { emptyRowIds } returns MutableStateFlow(emptySet())
        every { groups } returns MutableStateFlow(emptyList())
        every { favoritesCount } returns MutableStateFlow(1234)
        every { sportsChoices } returns MutableStateFlow(emptyList())
        every { vodGroups } returns MutableStateFlow(emptyList())
    }

    @Before fun phone() { MobileMode.phoneDevice = true }

    @After fun clear() { MobileMode.phoneDevice = false }

    private fun check(content: @Composable () -> Unit) {
        compose.setContent { NuvioTheme(content = content) }
        compose.mainClock.autoAdvance = false
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
        compose.assertTapsFit()
    }

    @Test fun `adding a row`() = check { AddHomeRowDialog(rows) {} }

    @Test fun `a Sports row's options`() = check { HomeRowOptionsDialog(sports, rows) {} }

    @Test
    fun `the list of rows`() {
        val order = mockk<CatalogOrderViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(CatalogOrderUiState(isLoading = false, items = (0..5).map {
                CatalogOrderItem(
                    key = "$it", disableKey = "$it", catalogName = if (it == 0) "Sports" else "Popular Movies $it", addonName = "Some Add-on", typeLabel = "movie",
                    isDisabled = it == 2, canMoveUp = it > 0, canMoveDown = it < 5, canMove = true, liveRow = sports.takeIf { _ -> it == 0 }
                )
            }))
        }
        val store = ViewModelStore().apply { put("androidx.lifecycle.ViewModelProvider.DefaultKey:" + HomeRowsSetupViewModel::class.java.canonicalName, rows) }
        val owner = object : ViewModelStoreOwner { override val viewModelStore = store }
        check { CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { CatalogOrderScreen(order, onBackPress = {}, onNavigateToCollections = {}) } }
    }
}
