package com.nuvio.tv.updater.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.mobile.MobileTouchArea
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.AppColors
import com.nuvio.tv.ui.theme.NuvioTheme

/** How long the banner stays before closing by itself. */
private const val AUTO_DISMISS_MS = 20_000

/** Narrower than this, the buttons go under the text. */
private const val SIDE_BY_SIDE_DP = 700

/**
 * "Updated to ..." as a banner across the top of the page, with Release Notes and Dismiss, closing by itself after 20
 * seconds with a thin bar running down. The time holds while its release notes are open ([paused]).
 *
 * It has a window of its own, as a page's Up key can't be counted on to reach a banner, and a banner inside the page
 * once left the remote with nothing highlighted. On a TV it opens with Release Notes highlighted; Down gives the remote
 * back to the page, whose highlight never moved, and the banner stays until its time is up. Back closes it. On a phone
 * it never takes the page's touches or keys.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalTvMaterial3Api::class)
@Composable
internal fun UpdatedBanner(
    tag: String,
    onShowReleaseNotes: () -> Unit,
    onDismiss: () -> Unit,
    paused: Boolean = false
) = AppColors {
    val phone = rememberIsPhoneDevice()
    var hasRemote by remember { mutableStateOf(!phone) }
    val remaining = remember(tag) { Animatable(1f) }
    val currentDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(tag, paused) {
        if (paused) return@LaunchedEffect
        remaining.animateTo(0f, tween((remaining.value * AUTO_DISMISS_MS).toInt(), easing = LinearEasing))
        currentDismiss()
    }
    val first = remember { FocusRequester() }
    // Read from the page: a popup isn't told about the status bar and the camera.
    val clear = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal).asPaddingValues()
    val sideBySide = LocalConfiguration.current.screenWidthDp >= SIDE_BY_SIDE_DP
    Popup(
        alignment = Alignment.TopCenter,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = hasRemote, dismissOnClickOutside = false, clippingEnabled = false)
    ) {
        if (!phone) LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
        MobileTouchArea {
            Column(
                Modifier
                    .fillMaxWidth()
                    .skinPanel(RectangleShape)
                    .onPreviewKeyEvent { event ->
                        if (event.key != Key.DirectionDown) return@onPreviewKeyEvent false
                        // On letting go of the key, so the page doesn't get half a press.
                        if (event.type == KeyEventType.KeyUp) hasRemote = false
                        true
                    }
                    .focusProperties { canFocus = hasRemote }
            ) {
                val buttons: @Composable () -> Unit = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                    ) {
                        NuvioActionButton(
                            stringResource(R.string.update_release_notes), onShowReleaseNotes,
                            Modifier.focusRequester(first), selected = true
                        )
                        NuvioActionButton(stringResource(R.string.update_notes_dismiss), onDismiss)
                    }
                }
                val page = if (sideBySide) NuvioTheme.spacing.xxl else NuvioTheme.spacing.lg
                Column(
                    Modifier.padding(clear).padding(horizontal = page, vertical = NuvioTheme.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
                    ) {
                        Box(Modifier.size(28.dp).background(NuvioTheme.colors.Success, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = NuvioTheme.colors.TextPrimary, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.update_banner_updated_to, tag),
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                stringResource(R.string.update_installed_automatically),
                                style = MaterialTheme.typography.bodySmall,
                                color = NuvioTheme.colors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (sideBySide) buttons()
                    }
                    if (!sideBySide) buttons()
                }
                UpdateBar { remaining.value }
            }
        }
    }
}
