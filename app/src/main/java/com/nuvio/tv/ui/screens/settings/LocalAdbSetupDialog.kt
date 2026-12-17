package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import com.nuvio.tv.ui.components.NuvioMenuRow
import androidx.tv.material3.MaterialTheme
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.LauncherSelfSetup
import com.nuvio.tv.core.launcher.LocalAdbSetup
import com.nuvio.tv.core.launcher.PhonePairingSession
import com.nuvio.tv.core.launcher.SetupStep
import com.nuvio.tv.core.player.ExternalPlaybackKeepAliveService
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * The TV side of the phone setup: a QR code for the phone, and the progress the phone is driving. The steps and the
 * pairing code are on the phone, because the TV's own Settings screens cover this dialog while the user follows them.
 */
@Composable
internal fun LocalAdbSetupDialog(
    setup: LocalAdbSetup,
    onDismiss: () -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    // The server starts before first composition so the phone address is available immediately.
    val session = remember { PhonePairingSession(context, setup).also { it.startPhoneServer() } }
    DisposableEffect(session) {
        // While the user is in Settings flipping switches, Nuvio is in the background and the TV can freeze it,
        // which leaves the phone's request hanging. A foreground service prevents that.
        ExternalPlaybackKeepAliveService.start(context)
        onDispose {
            session.stop()
            ExternalPlaybackKeepAliveService.stop(context)
        }
    }
    val sessionState by session.state.collectAsStateWithLifecycle()
    // When the setup has finished, show it for a moment, then close and let the checklist refresh.
    LaunchedEffect(sessionState) {
        val done = sessionState as? PhonePairingSession.State.Done
        if (done != null && !done.tool) {
            kotlinx.coroutines.delay(2_500)
            onFinished()
        }
    }
    val running = sessionState is PhonePairingSession.State.Working
    val setUpBefore = remember { LauncherSelfSetup.wasSetUpFromPhone(context) }

    val progress = when (val s = sessionState) {
        is PhonePairingSession.State.Working -> stringResource(
            when (s.step) {
                SetupStep.TUNNEL -> R.string.self_setup_step_tunnel
                SetupStep.ALLOW_ON_TV -> R.string.self_setup_step_allow
                SetupStep.HOME -> R.string.self_setup_step_home
                SetupStep.NOTIFICATIONS -> R.string.self_setup_step_notifications
                SetupStep.CHECKS -> R.string.self_setup_step_checks
                SetupStep.CONNECT, null -> R.string.self_setup_step_connect
            }
        )
        PhonePairingSession.State.NeedsCode -> stringResource(R.string.self_setup_needs_code)
        is PhonePairingSession.State.Done -> if (s.tool) null else stringResource(R.string.self_setup_done)
        is PhonePairingSession.State.Failed -> stringResource(R.string.self_setup_failed, s.message)
        PhonePairingSession.State.Idle -> null
    }

    // Nuvio's dialog (docs/THEME.md).
    NuvioDialog(
        onDismiss = { if (!running) onDismiss() },
        title = stringResource(R.string.self_setup_dialog_title),
        width = 560.dp, // A panel over the page, not the whole screen
        usePlatformDefaultWidth = false // Or Android caps it narrower and the text wraps
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl), verticalAlignment = Alignment.CenterVertically) {
            session.phoneUrl?.let { url ->
                val qr = remember(url) { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(url, 360, margin = 1) }.getOrNull() }
                qr?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = stringResource(R.string.self_setup_scan_phone),
                        modifier = Modifier
                            .size(150.dp)
                            .clip(RoundedCornerShape(NuvioTheme.radii.md))
                            .background(Color.White) // A QR code needs its white background to scan
                            .padding(8.dp)
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.self_setup_scan_phone), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
                // No camera to scan with: the same page opens from any browser on the Wi-Fi.
                session.phoneUrl?.let { url ->
                    Text(
                        text = stringResource(R.string.self_setup_or_browser, url.removePrefix("http://")),
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextSecondary
                    )
                }
                // What the phone is doing, as one line.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val failed = sessionState is PhonePairingSession.State.Failed
                    Box(
                        Modifier.size(9.dp).background(
                            when {
                                failed -> com.nuvio.tv.ui.theme.NuvioColors.Error
                                sessionState is PhonePairingSession.State.Done -> com.nuvio.tv.ui.theme.NuvioColors.Success
                                else -> NuvioTheme.colors.FocusRing
                            },
                            RoundedCornerShape(50)
                        )
                    )
                    Text(
                        text = progress ?: stringResource(R.string.self_setup_waiting),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (failed) com.nuvio.tv.ui.theme.NuvioColors.Error else NuvioTheme.colors.TextPrimary
                    )
                }
            }
        }
        // Already paired (or network debugging, allowed before): no phone needed to run it again.
        if (setUpBefore && !running) {
            NuvioMenuRow(
                label = stringResource(R.string.self_setup_run_again),
                onClick = { session.submit(null) }
            )
        }
    }
}
