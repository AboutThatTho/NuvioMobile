package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.nuvio.tv.LocalOpenSidebar
import com.nuvio.tv.ui.screens.ambient.AmbientSlide
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The full-screen hero driven by the remote's keys. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land", application = android.app.Application::class)
class HeroLandingKeysTest {
    @get:Rule val compose = createComposeRule()

    private var index = 0
    private var menuOpened = 0
    private var cardFocused = false

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle() // hands the state change to the next frame
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
    }

    @Test
    fun `right only goes on, and left opens the side menu from every title`() {
        val slides = List(3) { AmbientSlide("$it", "Title $it", "", null, emptyList(), itemId = "$it", apiType = "movie") }
        val viewModel = mockk<HeroLandingViewModel>(relaxed = true)
        every { viewModel.enabled } returns MutableStateFlow(true)
        every { viewModel.slides } returns MutableStateFlow(slides)
        every { viewModel.landing } returns true
        every { viewModel.slideIndex } returns 0
        every { viewModel.peek } returns HeroPeek()
        every { viewModel.slideIndex = any() } answers { index = firstArg() }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalOpenSidebar provides { menuOpened++ }) {
                    HeroLandingHost(onOpen = { _, _ -> }, scrollToTopTrigger = 0, viewModel = viewModel) {
                        // A row left scrolled sideways: its first card hangs off the left edge.
                        Row(Modifier.offset(x = (-60).dp, y = 200.dp)) {
                            repeat(4) { Box(Modifier.size(120.dp).onFocusChanged { if (it.isFocused) cardFocused = true }.focusable()) }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        cardFocused = false

        press(Key.DirectionLeft)
        assertEquals(listOf(0, 1), listOf(index, menuOpened))
        for ((step, expected) in listOf(1, 2, 0).withIndex()) {
            press(Key.DirectionRight)
            assertEquals(expected, index)
            press(Key.DirectionLeft)
            assertEquals(listOf(expected, step + 2), listOf(index, menuOpened))
        }
        assertEquals(false, cardFocused)
    }
}
