package com.nuvio.tv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/** The least a finger gets, however small a control is drawn (docs/THEME.md, "Made for fingers"). */
private val FINGER = 48.dp

/**
 * Goes beside every `LocalDensity provides`: Compose lets a small control take taps on 48 dp, but counts them in the page's own
 * density, so a page drawn at seven eighths of its size (Calendar, Sports) gave a finger 42. [density] is the one provided.
 */
@Composable
internal fun touchSizeAt(density: Density): ProvidedValue<ViewConfiguration> {
    val own = LocalViewConfiguration.current
    LocalConfiguration.current // A moved window can have another density
    val screen = LocalContext.current.resources.displayMetrics.density
    val finger = FINGER * (screen / density.density)
    return LocalViewConfiguration provides remember(own, finger) {
        object : ViewConfiguration by own {
            override val minimumTouchTargetSize = DpSize(finger, finger)
        }
    }
}
