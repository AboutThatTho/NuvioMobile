package com.nuvio.app.features.thor

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Sections shared with Nuvio TV Thor (Your Daily Dose and Anime), drawn by the Android app. Null where they aren't
 * available, so their tabs only appear on the Thor.
 */
object ThorSections {
    var dose: (@Composable (Modifier) -> Unit)? = null
    var anime: (@Composable (Modifier) -> Unit)? = null
}
