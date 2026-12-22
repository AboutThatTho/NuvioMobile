package com.nuvio.tv.ui.components

import androidx.compose.runtime.Composable
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * The launcher's profile picture in the side menu (Settings → Layout → "pill shows profile"). Kept here so `MainActivity.kt` only calls these (see LAUNCHER_RULES.md).
 */

/** The floating pill shows this profile (its picture, or colour and initial) in place of the page's icon. */
@Composable
fun LauncherPillProfileAvatar(
    name: String,
    colorHex: String,
    avatarImageUrl: String?,
) {
    ProfileAvatarCircle(
        name = name,
        colorHex = colorHex,
        size = NuvioTheme.sizes.sidebar.leadingVisual - NuvioTheme.spacing.xs,
        avatarImageUrl = avatarImageUrl,
        imageCrossfade = false
    )
}
