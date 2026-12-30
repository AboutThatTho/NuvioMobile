package com.nuvio.tv.mobile

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Live TV on a phone, going in and out of full screen (rememberPhoneLiveTurn). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-port")
class PhoneLiveTurnTest {
    @get:Rule val compose = createComposeRule()

    private var full by mutableStateOf(false)
    private var landscape by mutableStateOf(false)
    private lateinit var turn: PhoneLiveTurn

    @After fun letGo() {
        MobileMode.heldView = null
        MobileMode.turningBack = false
    }

    private fun play() = compose.setContent {
        val now = Configuration(LocalConfiguration.current).apply {
            orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        }
        CompositionLocalProvider(LocalConfiguration provides now) {
            turn = rememberPhoneLiveTurn(follows = true, fullscreen = full) { full = it }
        }
    }

    private fun goFullScreen() {
        compose.runOnIdle { full = true }
        compose.runOnIdle { assertEquals("The phone turns for it", true, turn.sideways); landscape = true }
        compose.runOnIdle { assertTrue(full) }
    }

    @Test fun `TV Guide on the play bar turns the phone back upright`() {
        play()
        goFullScreen()
        compose.runOnIdle { full = false } // TV Guide closes full screen itself, without waiting for a turn
        compose.runOnIdle { assertEquals(false, turn.sideways); landscape = false }
        compose.runOnIdle { assertFalse("It stays on the guide", full) }
        goFullScreen() // and full screen still works after it
    }

    @Test fun `a phone turned sideways goes full screen by itself`() {
        play()
        compose.runOnIdle { landscape = true }
        compose.runOnIdle { assertTrue(full); assertEquals(null, turn.sideways) }
    }
}
