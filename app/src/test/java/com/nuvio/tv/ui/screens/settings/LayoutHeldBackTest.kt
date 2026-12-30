package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.core.performance.PerformanceMode.Effect
import com.nuvio.tv.core.performance.PerformanceMode.Setting
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.SidebarGlass
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Settings › Layout says when Performance Mode turned something off, and a press there turns it back on. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LayoutHeldBackTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()

    private val on = MutableStateFlow(true)
    private val store = mockk<LayoutPreferenceDataStore>(relaxed = true) {
        every { modernSidebarBlurEnabled } returns on
        every { modernSidebarGlass } returns MutableStateFlow(SidebarGlass.LIGHT)
        every { focusedPosterBackdropExpandEnabled } returns on
        every { focusedPosterBackdropTrailerEnabled } returns on
    }

    @After fun back() = PerformanceMode.set(Setting.AUTOMATIC)

    @Test
    fun `held back switches read as off until pressed`() = runTest {
        PerformanceMode.set(Setting.ON)
        val page = LayoutSettingsViewModel(
            mockk(relaxed = true), store, mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)
        )
        fun shown() = page.uiState.value.run {
            mapOf(
                Effect.MENU_BLUR to modernSidebarBlurEnabled,
                Effect.EXPAND_POSTERS to focusedPosterBackdropExpandEnabled,
                Effect.HOME_TRAILERS to focusedPosterBackdropTrailerEnabled
            )
        }
        runCurrent()
        assertEquals(Effect.entries.toSet(), page.uiState.value.heldBack)
        assertFalse(shown().values.any { it })

        page.onEvent(LayoutSettingsEvent.SetFocusedPosterBackdropTrailerEnabled(true))
        runCurrent()
        assertEquals(setOf(Effect.HOME_TRAILERS), shown().filterValues { it }.keys)

        page.onEvent(LayoutSettingsEvent.SetFocusedPosterBackdropExpandEnabled(true))
        page.onEvent(LayoutSettingsEvent.SetModernSidebarGlass(SidebarGlass.DARK))
        runCurrent()
        assertTrue(shown().values.all { it })
        assertEquals(emptySet<Effect>(), page.uiState.value.heldBack)
    }
}
