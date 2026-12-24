package com.nuvio.tv.music

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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

/** Integrations' Spotify card: sign in and copy your playlists and Liked Songs, or copy one public playlist by its link. */
@Composable
internal fun MusicSpotifyCard(onLinkWithPhone: () -> Unit) {
    val context = LocalContext.current
    val session by MusicSpotifyWebSession.state.collectAsState()
    val sync by MusicSpotifyWebSync.state.collectAsState()
    val import by MusicSpotifyImport.state.collectAsState()
    val importFocus = remember { FocusRequester() }
    var link by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val signIn = rememberSpotifySignIn { message = context.getString(R.string.music_integrations_spotify_connected) }

    LaunchedEffect(Unit) { MusicSpotifyWebSession.init(context) }

    MusicServiceCard(
        icon = Icons.Default.MusicNote,
        title = stringResource(R.string.music_integrations_spotify),
        subtitle = if (session.connected) {
            stringResource(R.string.music_p2_connected_as, session.accountName ?: stringResource(R.string.music_integrations_spotify_account))
        } else {
            stringResource(R.string.music_integrations_spotify_subtitle)
        }
    ) {
        if (session.connected) MusicActions {
            // Stays highlightable while it syncs; a disabled button would lose the highlight to another card.
            MusicButton(
                stringResource(if (sync.busy) R.string.music_integrations_syncing else R.string.music_integrations_sync_spotify),
                { if (!sync.busy) MusicSpotifyWebSync.sync(context) }, icon = Icons.Default.Sync
            )
            MusicButton(stringResource(R.string.music_integrations_relink), { if (!sync.busy) signIn() }, icon = Icons.AutoMirrored.Filled.Login)
            MusicButton(stringResource(R.string.music_p2_disconnect), {
                if (!sync.busy) {
                    MusicSpotifyWebSession.clear(context)
                    MusicSpotifyWebSync.reset()
                    message = context.getString(R.string.music_integrations_spotify_disconnected)
                }
            }, icon = Icons.AutoMirrored.Filled.Logout)
        } else {
            MusicActions { MusicButton(stringResource(R.string.music_integrations_spotify_sign_in_tv), { signIn() }, icon = Icons.AutoMirrored.Filled.Login) }
            CardLine(stringResource(R.string.music_integrations_spotify_sign_in_help), MusicPalette.textMuted)
        }
        CardLine(message, MusicPalette.accent)
        CardLine(sync.progress, MusicPalette.textSecondary)
        CardLine(sync.result, MusicPalette.accent)
        CardLine(sync.error, MusicPalette.error)

        Spacer(Modifier.height(NuvioTheme.spacing.lg))
        Text(stringResource(R.string.music_integrations_or_import), color = MusicPalette.textMuted, fontSize = MusicType.Small)
        Spacer(Modifier.height(NuvioTheme.spacing.sm))
        MusicTextField(
            label = stringResource(R.string.music_integrations_playlist_link),
            value = link,
            placeholder = stringResource(R.string.music_example_spotify_playlist),
            onValueChange = { link = it },
            modifier = Modifier.fillMaxWidth(),
            onDone = { MusicSpotifyImport.start(context, link) },
            downFocus = importFocus
        )
        Spacer(Modifier.height(NuvioTheme.spacing.md))
        MusicActions {
            MusicButton(
                stringResource(if (import.busy) R.string.music_integrations_importing else R.string.music_integrations_import_playlist),
                { MusicSpotifyImport.start(context, link) },
                modifier = Modifier.focusRequester(importFocus), icon = Icons.Default.MusicNote
            )
            MusicButton(stringResource(R.string.music_link_with_phone), onLinkWithPhone, icon = Icons.Default.QrCode2)
        }
        MusicSpotifyImportText()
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

/** How the playlist import is going, or how it ended. */
@Composable
internal fun MusicSpotifyImportText() {
    val import by MusicSpotifyImport.state.collectAsState()
    CardLine(import.progress, MusicPalette.textSecondary)
    CardLine(import.result, MusicPalette.accent)
    CardLine(import.error, MusicPalette.error)
}

/** A line of text under a service card's buttons; nothing when there is none. */
@Composable
internal fun CardLine(text: String?, color: Color) {
    if (text.isNullOrBlank()) return
    Spacer(Modifier.height(NuvioTheme.spacing.sm))
    Text(knownText(text), color = color, fontSize = MusicType.Small)
}
