package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.ui.screens.profile.ProfileSelectionSpacing
import com.nuvio.tv.ui.theme.NuvioPrimitives
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * The loading screen between the profile picker and Home: the picker's own background and logo, in the same
 * places, so picking a profile reads as the profiles fading away under the logo while Home loads behind it.
 */
@Composable
fun StartupSplashScreen(
    profileColorHex: String?,
    profileBackgroundUrl: String?,
    backgroundCacheKey: String? = null,
    skipGradient: Boolean = false,
    modifier: Modifier = Modifier
) {
    val avatarColor = remember(profileColorHex) {
        profileColorHex?.let {
            runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull()
        } ?: NuvioPrimitives.blue500
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (!profileBackgroundUrl.isNullOrBlank()) {
            val context = LocalContext.current
            val imageRequest = remember(context, profileBackgroundUrl, backgroundCacheKey) {
                val imageData: Any = if (profileBackgroundUrl.startsWith("file:")) {
                    java.io.File(java.net.URI(profileBackgroundUrl))
                } else {
                    profileBackgroundUrl
                }
                val request = ImageRequest.Builder(context)
                    .data(imageData)
                    .crossfade(false)
                if (backgroundCacheKey != null) {
                    request.memoryCacheKey(backgroundCacheKey)
                        .diskCacheKey(backgroundCacheKey)
                        .placeholderMemoryCacheKey(backgroundCacheKey)
                }
                request.build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else if (!skipGradient) {
            ProfileGlowBackground(avatarColor, Modifier.fillMaxSize())
        }

        // Where the profile picker puts its logo (ProfileSelectionMainContent).
        val phoneLook = com.nuvio.tv.mobile.rememberIsMobileView()
        LauncherLogo(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(if (phoneLook) Modifier.statusBarsPadding() else Modifier)
                .padding(top = if (phoneLook) 40.dp else ProfileSelectionSpacing.ScreenPaddingVertical)
                .height(ProfileSelectionSpacing.LogoHeight)
        )
        LoadingIndicator(modifier = Modifier.align(Alignment.Center).size(NuvioTheme.spacing.xxxl))
    }
}
