package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * The title page's dark shading, over its picture while the page loads on a phone. Without it the picture showed at
 * full brightness for a moment between Home and the finished page, which are both shaded.
 */
@Composable
fun MobileDetailLoadingShade() {
    if (!rememberIsMobileView()) return
    val dark = NuvioTheme.colors.Background
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    0f to dark, 0.17f to dark.copy(alpha = 0.84f), 0.4f to dark.copy(alpha = 0.52f),
                    0.6f to dark.copy(alpha = 0.18f), 0.78f to dark.copy(alpha = 0f)
                )
            )
            .background(Brush.verticalGradient(0.3f to dark.copy(alpha = 0f), 1f to dark.copy(alpha = 0.9f)))
    )
}
