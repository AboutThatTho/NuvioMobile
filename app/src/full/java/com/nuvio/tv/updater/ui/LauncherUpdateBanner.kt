@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.updater.ui

import android.os.Build
import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.updater.UpdateUiState
import com.nuvio.tv.updater.model.AppUpdate
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxHeight
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton

/**
 * A new version as a Nuvio dialog in front of the page (it was a banner across the top, as in base Nuvio, that never
 * took the highlight: Up from the top of a page reached it, and backing out of a page under it could leave nothing
 * focused and the remote dead): Download, then Install, with the highlight on it as it opens; Release Notes; Close.
 * Download progress shows as a bar. Back is Close (this version isn't offered again unless asked for in Settings; a
 * finished download brings it back). A dialog has its own window, so the page keeps its highlight and gets it back when
 * this closes. A version just installed is told by [UpdatedBanner] instead.
 */
@Composable
internal fun LauncherUpdateBanner(
    state: UpdateUiState,
    update: AppUpdate,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onShowReleaseNotes: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val progress by animateFloatAsState(
        targetValue = if (state.isDownloading) (state.downloadProgress ?: 0f).coerceIn(0f, 1f) else 0f,
        animationSpec = tween(180),
        label = "updateBannerProgress"
    )
    val subtitle = when {
        state.errorMessage != null -> state.errorMessage
        state.isDownloading && state.downloadProgress != null ->
            stringResource(R.string.update_downloading_progress, (state.downloadProgress * 100).toInt().coerceIn(0, 100))
        state.isDownloading -> stringResource(R.string.update_preparing_download)
        state.downloadedApkPath != null && state.optimizeDuringInstall && state.optimizeDuringInstallSupported ->
            stringResource(if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) R.string.update_ready_closes_and_reopens else R.string.update_ready_closes)
        state.downloadedApkPath != null -> stringResource(R.string.update_download_complete)
        else -> update.assetSizeBytes?.let { Formatter.formatShortFileSize(context, it) }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(update.tag) { first.requestFocusAfterFrames() }
    NuvioDialog(
        onDismiss = onDismiss,
        title = listOfNotNull(stringResource(R.string.update_available), update.tag).joinToString(" · "),
        subtitle = subtitle,
        width = 560.dp
    ) {
        if (state.isDownloading) UpdateBar { progress }
        SettingsDialogActionButton(
            text = stringResource(
                when {
                    state.isDownloading -> R.string.update_downloading_ellipsis
                    state.downloadedApkPath != null -> R.string.update_install
                    state.errorMessage != null -> R.string.action_retry
                    else -> R.string.update_download
                }
            ),
            onClick = {
                when {
                    state.isDownloading -> Unit
                    state.downloadedApkPath != null -> onInstall()
                    else -> onDownload()
                }
            },
            primary = true,
            modifier = Modifier.fillMaxWidth().focusRequester(first)
        )
        if (update.notes.isNotBlank()) {
            SettingsDialogActionButton(
                text = stringResource(R.string.update_release_notes),
                onClick = onShowReleaseNotes,
                modifier = Modifier.fillMaxWidth()
            )
        }
        SettingsDialogActionButton(
            text = stringResource(R.string.update_close),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** A thin bar: download progress, or the time left before the "updated" banner closes. */
@Composable
internal fun UpdateBar(fraction: () -> Float) {
    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(NuvioTheme.colors.BackgroundCard)) {
        Box(Modifier.fillMaxWidth(fraction().coerceIn(0f, 1f)).fillMaxHeight().background(NuvioTheme.colors.Secondary))
    }
}

/**
 * Nuvio One's [UpdateBannerHost], unchanged, with the banner above in place of its popup card. The host
 * still handles everything else (unknown-sources prompt, messages); it's only told there is no card to show. Kept
 * as a wrapper so Nuvio One's own update files merge in without conflicts. MainActivity calls this instead.
 */
@Composable
fun LauncherUpdateBannerHost(
    state: UpdateUiState,
    onDismissBanner: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onConfirmOptimizedInstall: () -> Unit,
    onUseSystemInstaller: () -> Unit,
    onDismissOptimizedInstallNotice: () -> Unit,
    onDismissUnknownSources: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onFeedbackShown: () -> Unit,
    /** False over the player, Multiview and the first-run setup. */
    overlaysAllowed: Boolean,
    content: @Composable () -> Unit
) {
    var showReleaseNotes by remember { mutableStateOf(false) }
    // A newer release first; otherwise the release that was just installed.
    val newer = state.update?.takeIf { state.showBanner }
    val update = newer ?: state.installedUpdate?.takeIf { state.showBanner }

    UpdateBannerHost(
        state = state.copy(showBanner = false),
        onDismissBanner = onDismissBanner,
        onDownload = onDownload,
        onInstall = onInstall,
        onConfirmOptimizedInstall = onConfirmOptimizedInstall,
        onUseSystemInstaller = onUseSystemInstaller,
        onDismissOptimizedInstallNotice = onDismissOptimizedInstallNotice,
        onDismissUnknownSources = onDismissUnknownSources,
        onOpenUnknownSources = onOpenUnknownSources,
        onFeedbackShown = onFeedbackShown
    ) {
        Box(Modifier.fillMaxSize()) {
            content()
            if (overlaysAllowed && newer != null) {
                LauncherUpdateBanner(
                    state = state,
                    update = newer,
                    onDownload = onDownload,
                    onInstall = onInstall,
                    onShowReleaseNotes = { showReleaseNotes = true },
                    onDismiss = onDismissBanner
                )
            } else if (overlaysAllowed && update != null) {
                UpdatedBanner(
                    tag = update.tag,
                    onShowReleaseNotes = { showReleaseNotes = true },
                    onDismiss = onDismissBanner,
                    paused = showReleaseNotes
                )
            }
        }
    }
    if (showReleaseNotes && update != null) {
        UpdateReleaseNotesDialog(update = update, onDismiss = {
            showReleaseNotes = false
            if (newer == null) onDismissBanner() // Read: the "updated" banner is done
        })
    }
}

/**
 * Release notes as GitHub shows them: GitHub keeps each line break, but Markdown joins lines into one paragraph,
 * so notes written line by line came out as one block of text. Each line ends in a hard break (two spaces) except
 * blank lines and code blocks. GitHub's "Full Changelog" link line is dropped.
 */
internal fun readableNotes(raw: String): String {
    var inCode = false
    return raw.replace("\r\n", "\n").lines()
        .filterNot { it.contains("Full Changelog", ignoreCase = true) }
        .joinToString("\n") { line ->
            if (line.trimStart().startsWith("```")) inCode = !inCode
            if (inCode || line.isBlank() || line.endsWith("  ")) line else "$line  "
        }
        .trim()
}
