package com.nuvio.tv.mobile

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.account.AccountUiState
import com.nuvio.tv.ui.screens.account.AuthTermsAcknowledgement
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

/**
 * Nuvio sign-in in the phone's own browser: a short code here, approved on Nuvio's page. The password is typed there
 * and never reaches the app. A new code replaces one that runs out; after a failure [onStart] is behind Retry.
 */
@Composable
internal fun MobileLinkSignIn(uiState: AccountUiState, onStart: () -> Unit, onReturn: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { onStart() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onReturn() }
    LaunchedEffect(uiState.qrLoginExpiresAtMillis) {
        val at = uiState.qrLoginExpiresAtMillis ?: return@LaunchedEffect
        delay((at - System.currentTimeMillis()).coerceAtLeast(0) + 1_000)
        onStart()
    }
    val failed = uiState.error?.takeIf { it.isNotBlank() }
    val url = uiState.qrLoginUrl ?: uiState.qrLoginVerificationUri
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            stringResource(R.string.mobile_link_private), style = MaterialTheme.typography.bodyMedium,
            color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center
        )
        if (failed != null) {
            Text(
                failed, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.Error, textAlign = TextAlign.Center
            )
            WideTouchButton(stringResource(R.string.action_retry), primary = true, onClick = onStart)
        } else {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).border(1.dp, NuvioTheme.colors.Border, NuvioTheme.shapes.button),
                contentAlignment = Alignment.Center
            ) { Text(uiState.qrLoginUserCode ?: "…", style = MaterialTheme.typography.headlineLarge, color = NuvioTheme.colors.TextPrimary) }
            WideTouchButton(stringResource(R.string.button_mapper_open_page, "nuvio.tv/link"), primary = true) {
                if (url != null) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            Text(
                stringResource(if (uiState.isLoading) R.string.auth_qr_please_wait else R.string.debrid_device_auth_waiting),
                style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center
            )
        }
        AuthTermsAcknowledgement(linkPadding = NuvioTheme.spacing.md)
    }
}
