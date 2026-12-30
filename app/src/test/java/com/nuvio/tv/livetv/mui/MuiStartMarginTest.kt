package com.nuvio.tv.livetv.mui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.LocalForkPageInset
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Beside the side menu the redesigned pages start as far in as every other page, so the first button isn't cut off while highlighted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-mdpi", application = LayoutTestApp::class)
class MuiStartMarginTest {
    @get:Rule val compose = createComposeRule()

    private fun startOf(menu: Dp): Float {
        asTelevision()
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalForkPageInset provides menu) {
                    MuiTheme { MuiScale { Box(Modifier.fillMaxSize().muiPageFrame()) { Box(Modifier.size(10.dp).testTag("first")) } } }
                }
            }
        }
        compose.waitForIdle()
        return compose.onNodeWithTag("first").fetchSemanticsNode().boundsInRoot.left
    }

    @Test fun `beside the side menu`() = assertEquals(28f, startOf(72.dp), 1f)

    @Test fun `with no menu the design's own margin stays`() = assertEquals(21f, startOf(0.dp), 1f)
}
