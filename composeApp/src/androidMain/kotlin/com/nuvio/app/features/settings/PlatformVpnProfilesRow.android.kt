package com.nuvio.app.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.vpn.android.VpnProfilesActivity
import com.nuvio.vpn.android.VpnAppearance
import com.nuvio.app.core.ui.NuvioTokens
import com.nuvio.app.core.ui.nuvio
import com.nuvio.vpn.android.R as VpnR

@Composable
internal actual fun PlatformVpnProfilesRow(isTablet: Boolean) {
    val context = LocalContext.current
    val colors = MaterialTheme.nuvio.colors
    val type = MaterialTheme.typography
    val appearance = VpnAppearance(false)
        .colors(
            colors.background.toArgb(), colors.surface.toArgb(), colors.borderSubtle.toArgb(),
            colors.textPrimary.toArgb(), colors.textMuted.toArgb(), colors.accent.toArgb(),
            colors.focusBackground.toArgb(), colors.textPrimary.toArgb(), colors.focusRing.toArgb(),
            colors.danger.toArgb(),
        )
        .typography(type.headlineLarge.fontSize.value, type.bodyLarge.fontSize.value, type.bodyMedium.fontSize.value)
        .corners(NuvioTokens.Radius.card.value, NuvioTokens.Radius.compactCard.value)
        .fontAsset("composeResources/nuvio.composeapp.generated.resources/font/jetbrains_sans_regular.ttf")
    SettingsGroupDivider(isTablet = isTablet)
    SettingsNavigationRow(
        title = stringResource(VpnR.string.vpn_profiles_title),
        description = stringResource(VpnR.string.vpn_profiles_description),
        icon = Icons.Default.VpnKey,
        isTablet = isTablet,
        onClick = { VpnProfilesActivity.open(context, appearance) },
    )
    // Private Internet Access: sign in here instead of importing a file.
    val pia by com.nuvio.app.core.vpn.PiaVpn.ui.collectAsState()
    SettingsNavigationRow(
        title = "Private Internet Access",
        description = when {
            pia.active -> "On · ${pia.connectedRegion ?: "connected"}"
            pia.signedIn -> "Signed in as ${pia.username} · tap to connect"
            else -> "Sign in to PIA and pick a region"
        },
        icon = Icons.Default.Shield,
        isTablet = isTablet,
        onClick = { com.nuvio.app.core.vpn.PiaVpn.openScreen() },
    )
    // Nuvio Thor: lights around the TV that follow the picture (WiZ, Smart Life).
    SettingsNavigationRow(
        title = "Room lights",
        description = "WiZ and Smart Life lights around the TV follow the picture, also while casting",
        icon = Icons.Default.Lightbulb,
        isTablet = isTablet,
        onClick = { com.nuvio.app.core.lights.SmartLights.openScreen() },
    )
    // Nuvio Thor: what the Thor features and your account sync are doing, to share when something breaks.
    SettingsNavigationRow(
        title = "Diagnostics",
        description = "Check your add-ons and account sync, AI dub, casting · Sync account · Share report",
        icon = Icons.Default.BugReport,
        isTablet = isTablet,
        onClick = { com.nuvio.app.features.player.dualscreen.ThorDiagnostics.show(onTop = true, context = context) },
    )
}
