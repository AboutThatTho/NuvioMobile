package com.nuvio.tv.music

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.util.knownText
import com.nuvio.tv.ui.components.skinFocusFill
import com.nuvio.tv.ui.theme.NuvioButtonColors
import com.nuvio.tv.ui.theme.NuvioTheme

/** Integrations' Spotify card: sign in, then how the sync of your playlists and Liked Songs goes. */
@Composable
internal fun MusicSpotifyCard() {
    val context = LocalContext.current
    val session by MusicSpotifyWebSession.state.collectAsState()
    val spotify by MusicSpotify.state.collectAsState()
    val signIn = rememberSpotifySignIn {}

    LaunchedEffect(Unit) { MusicSpotify.refresh(context) }

    MusicServiceCard(
        icon = Icons.Default.MusicNote,
        title = stringResource(R.string.music_integrations_spotify),
        subtitle = if (session.connected) {
            stringResource(R.string.music_p2_connected_as, session.accountName ?: stringResource(R.string.music_integrations_spotify_account))
        } else {
            stringResource(R.string.music_spotify_about)
        }
    ) {
        if (!session.connected) {
            MusicButton(stringResource(R.string.music_spotify_sign_in), { signIn() }, icon = Icons.AutoMirrored.Filled.Login)
            CardLine(stringResource(R.string.music_integrations_spotify_sign_in_help), MusicPalette.textMuted)
            return@MusicServiceCard
        }
        MusicActions {
            // Stays highlightable while it syncs; a disabled button would lose the highlight to another card.
            MusicButton(stringResource(R.string.iptv_settings_sync_now), { MusicSpotify.refresh(context, force = true) }, icon = Icons.Default.Sync)
            if (spotify.error != null) MusicButton(stringResource(R.string.music_integrations_relink), { signIn() }, icon = Icons.AutoMirrored.Filled.Login)
            MusicButton(stringResource(R.string.music_p2_disconnect), { MusicSpotify.disconnect(context) }, icon = Icons.AutoMirrored.Filled.Logout)
        }
        val liked = spotify.liked
        when {
            spotify.error != null -> CardLine(spotify.error, MusicPalette.error)
            spotify.loading && (liked == null || spotify.likedDone >= liked) -> CardLine(stringResource(R.string.music_spotify_reading_library), MusicPalette.accent)
            spotify.loading -> CardLine(stringResource(R.string.music_spotify_adding_liked, spotify.likedDone, liked ?: 0), MusicPalette.accent)
            // Liked Songs is one of the pages, but no playlist.
            liked != null -> CardLine(stringResource(R.string.music_spotify_synced, spotify.playlists.size - 1, liked), MusicPalette.accent)
        }
        CardLine(stringResource(R.string.music_spotify_both_ways), MusicPalette.textMuted)
    }
}

/** Opens Spotify's sign-in page, in the app's colours; [onConnected] when it worked. */
@Composable
internal fun rememberSpotifySignIn(onConnected: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val login = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onConnected()
    }
    val pageColors = listOf(
        NuvioTheme.colors.BackgroundElevated, NuvioTheme.colors.TextPrimary, NuvioButtonColors.container,
        skinFocusFill(NuvioButtonColors.focusedContainer),
        if (NuvioTheme.skin.softRows) NuvioTheme.colors.TextPrimary else NuvioButtonColors.focusedContent
    ).map { it.toArgb() }
    return { login.launch(SpotifyLoginActivity.intent(context, pageColors)) }
}

/** A line of text under a service card's buttons; nothing when there is none. */
@Composable
internal fun CardLine(text: String?, color: Color) {
    if (text.isNullOrBlank()) return
    Spacer(Modifier.height(NuvioTheme.spacing.sm))
    Text(knownText(text), color = color, fontSize = MusicType.Small)
}
