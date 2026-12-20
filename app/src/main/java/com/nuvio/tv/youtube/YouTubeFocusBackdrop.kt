package com.nuvio.tv.youtube

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.nuvio.tv.ui.screens.home.ClassicFocusArtwork
import com.nuvio.tv.ui.screens.home.ClassicFocusGradientBackdrop
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * nuTube's background follows the highlighted card, as Home's does: Home's own focus gradient
 * (ClassicFocusGradientBackdrop) in the colour of the card's thumbnail, changing as you move along.
 */
internal object YouTubeFocusBackdrop {
    /** The thumbnail of the card the remote is on (and its id, the colour's seed when there is none). */
    val artwork = MutableStateFlow<ClassicFocusArtwork?>(null)

    fun focused(item: YtItem) {
        artwork.value = ClassicFocusArtwork(item.thumbnail, item.videoId ?: item.uniqueKey())
    }
}

/** Behind the page: the highlighted card's colour. */
@Composable
internal fun YouTubeFocusBackdropLayer() {
    val art by YouTubeFocusBackdrop.artwork.collectAsState()
    ClassicFocusGradientBackdrop(artworkProvider = { art }, enabled = true, modifier = Modifier.fillMaxSize())
}
