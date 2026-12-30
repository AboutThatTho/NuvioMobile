package com.nuvio.tv.ui.screens.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.OpenLinkButton
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.PROMO_EDGE
import com.nuvio.tv.ui.components.PROMO_PANEL
import com.nuvio.tv.ui.components.PROMO_TEXT
import com.nuvio.tv.ui.components.PromoTile
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Behind the "?" on the setup's first screen, in the promo art's style: the address to open on a phone that can't scan
 * ([phoneUrl]), a look at the TV's own switches ([onCheckTv]: PreflightChecklist), and the TV route ([onTvInstead]).
 */
@Composable
internal fun SetupHelpDialog(phoneUrl: String?, onCheckTv: () -> Unit, onTvInstead: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    NuvioDialog(
        onDismiss = onDismiss, title = stringResource(R.string.setup_help_title), width = 620.dp,
        usePlatformDefaultWidth = false, containerBrush = PROMO_PANEL, containerBorderColor = PROMO_EDGE, contentPadding = 28.dp
    ) {
        if (phoneUrl != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PromoIcon(Icons.Default.Wifi)
            Column {
                Text(stringResource(R.string.setup_help_open), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
                Text(phoneUrl.removePrefix("http://"), style = MaterialTheme.typography.headlineLarge.copy(brush = Brush.horizontalGradient(PROMO_TEXT)))
            }
            OpenLinkButton(phoneUrl)
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            HelpTile(
                Icons.Default.Tune, stringResource(R.string.setup_check_tv), stringResource(R.string.setup_help_stuck),
                Modifier.weight(1f).fillMaxHeight().focusRequester(first), onCheckTv
            )
            HelpTile(
                Icons.Default.SettingsRemote, stringResource(R.string.setup_no_phone), stringResource(R.string.setup_help_remote),
                Modifier.weight(1f).fillMaxHeight(), onTvInstead
            )
        }
    }
}

@Composable
private fun HelpTile(icon: ImageVector, title: String, line: String, modifier: Modifier, onClick: () -> Unit) {
    PromoTile(onClick, modifier) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PromoIcon(icon)
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
            Text(line, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        }
    }
}

@Composable
private fun PromoIcon(icon: ImageVector) {
    Box(Modifier.size(52.dp).background(Brush.linearGradient(ALL_SET_COLORS), CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp)) // theme-check: ok: the promo art's icons
    }
}
