package com.nuvio.tv.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

/**
 * The nuTube page (and Music, for a music video) to the player and back: a quick fade through black instead of a cross-fade, so the page full of
 * thumbnails and the starting player are never drawn together (that overlap made opening a video choppy).
 */
internal object NuTubePlayerTransition {
    private const val OUT_MS = 120
    private const val IN_MS = 200

    fun applies(from: String, to: String): Boolean =
        (isPage(from) && to.startsWith("player/")) || (from.startsWith("player/") && isPage(to))

    private fun isPage(route: String) = route == Screen.YouTube.route || route == Screen.Music.route

    val enter: EnterTransition = fadeIn(tween(IN_MS, delayMillis = OUT_MS))
    val exit: ExitTransition = fadeOut(tween(OUT_MS))
}
