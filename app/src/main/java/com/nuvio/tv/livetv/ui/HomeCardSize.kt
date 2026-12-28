package com.nuvio.tv.livetv.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.ui.components.PosterCardStyle
import com.nuvio.tv.ui.components.pageCardWidth
import com.nuvio.tv.ui.components.pageCorner
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.flowOf

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface HomeCardSizeEntryPoint {
    fun layoutPreferences(): LayoutPreferenceDataStore
}

/** Null where the app isn't running as a whole (a page drawn by itself in a test): the default size then. */
private fun homeCardSizePrefs(context: Context): LayoutPreferenceDataStore? = runCatching {
    EntryPointAccessors.fromApplication(context.applicationContext, HomeCardSizeEntryPoint::class.java).layoutPreferences()
}.getOrNull()

/** The poster size in Settings > Layout. */
@Composable
internal fun rememberHomePosterSetting(): Int {
    val context = LocalContext.current
    val width by remember(context) { homeCardSizePrefs(context)?.posterCardWidthDp ?: flowOf(DEFAULT_POSTER_WIDTH) }
        .collectAsState(initial = DEFAULT_POSTER_WIDTH)
    return width
}

/**
 * The size of Home's wide (landscape) cards, for the Sports and Calendar cards: it follows the
 * poster size setting (Settings › Layout) as Home does (ModernHomeContent: width × 1.24 × 1.34, 16:9).
 */
@Composable
internal fun rememberHomeWideCardSize(): DpSize {
    val width = pageCardWidth(rememberHomePosterSetting()) // This page's own size, when it has one
    return remember(width) { homeWideCardSize(width) }
}

/** Home's wide card for a poster [posterWidth] dp wide. */
internal fun homeWideCardSize(posterWidth: Int): DpSize {
    val width = posterWidth.dp * HOME_WIDE_SCALE
    return DpSize(width, width / 1.77f)
}

/** How wide Home (Modern) draws a poster when the poster size setting is [posterWidth]. */
internal fun homePosterWidth(posterWidth: Int): Dp = posterWidth.dp * HOME_POSTER_SCALE

/** Home's poster, and its wide card with Landscape Posters on, for a poster size setting of [posterWidth]. */
internal fun homePosterCardStyle(posterWidth: Int, corner: Dp): PosterCardStyle {
    val width = homePosterWidth(posterWidth)
    return PosterCardStyle(width = width, height = width * 1.5f, cornerRadius = corner, wide = homeWideCardSize(posterWidth).width)
}

/** [homePosterCardStyle] as set in Settings > Layout, or for the page on screen when it has cards of its own. */
@Composable
internal fun rememberHomePosterCardStyle(): PosterCardStyle {
    val context = LocalContext.current
    val radius by remember(context) { homeCardSizePrefs(context)?.posterCardCornerRadiusDp ?: flowOf(DEFAULT_POSTER_RADIUS) }
        .collectAsState(initial = DEFAULT_POSTER_RADIUS)
    val width = pageCardWidth(rememberHomePosterSetting())
    val corner = pageCorner(radius.dp)
    return remember(width, corner) { homePosterCardStyle(width, corner) }
}

/** What Home (Modern) multiplies the poster size setting by: for a poster, and for a wide card. */
internal const val HOME_POSTER_SCALE = 0.84f * 1.08f
internal const val HOME_WIDE_SCALE = 1.24f * 1.34f

private const val DEFAULT_POSTER_WIDTH = 126
private const val DEFAULT_POSTER_RADIUS = 12
