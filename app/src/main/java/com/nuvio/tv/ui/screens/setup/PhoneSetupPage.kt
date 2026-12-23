package com.nuvio.tv.ui.screens.setup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.OutlinedIconButton
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.ui.components.LauncherLogo
import com.nuvio.tv.ui.components.promoGlowBackground
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

internal enum class PhoneSetupTone { BUSY, DONE, FAILED }

/**
 * How the setup's first screen looks, in the style of the launcher's promo art: logo and slogan on the left with the
 * two buttons under them, the QR code with its one [status] line on the right. What it does is [PhoneSetupWelcome]'s.
 */
@Composable
internal fun PhoneSetupPage(
    phoneUrl: String?,
    body: String,
    status: String,
    tone: PhoneSetupTone,
    helpFocus: FocusRequester,
    onSkip: () -> Unit,
    onHelp: () -> Unit
) {
    Row(
        Modifier.fillMaxSize().promoGlowBackground().padding(horizontal = 56.dp, vertical = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Spacer(Modifier.weight(1f))
            LauncherLogo(modifier = Modifier.height(72.dp))
            Spacer(Modifier.height(28.dp))
            Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
                Text(stringResource(R.string.setup_slogan_first), style = MaterialTheme.typography.displayLarge, color = NuvioTheme.colors.TextPrimary)
                Text(stringResource(R.string.setup_slogan_second), style = MaterialTheme.typography.displayLarge.copy(brush = Brush.horizontalGradient(SLOGAN_COLORS)))
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                // Grows less than usual: the longest translations fill the row.
                OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f, fill = false), scale = OutlinedButtonDefaults.scale(focusedScale = 1.04f)) { Text(stringResource(R.string.wizard_skip)) }
                val help = stringResource(R.string.setup_help_title)
                OutlinedIconButton(onClick = onHelp, modifier = Modifier.focusRequester(helpFocus).semantics { contentDescription = help }) {
                    Text("?", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        Column(
            Modifier.width(360.dp).background(CARD_FILL, CARD_SHAPE).border(1.dp, CARD_BORDER, CARD_SHAPE).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                stringResource(R.string.setup_scan_heading), style = MaterialTheme.typography.headlineMedium,
                color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.spokenHeading()
            )
            Spacer(Modifier.height(8.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            val qr = remember(phoneUrl) { phoneUrl?.let { runCatching { QrCodeGenerator.generate(it, 480, margin = 1) }.getOrNull() } }
            if (qr != null) {
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = stringResource(R.string.self_setup_scan_phone),
                    modifier = Modifier.size(200.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp) // theme-check: ok: a QR code's white
                )
                Spacer(Modifier.height(20.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val dot = when (tone) {
                    PhoneSetupTone.BUSY -> NuvioTheme.colors.FocusRing
                    PhoneSetupTone.DONE -> NuvioTheme.colors.Success
                    PhoneSetupTone.FAILED -> NuvioTheme.colors.Error
                }
                Box(Modifier.size(8.dp).background(dot, CircleShape))
                Text(status, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary, modifier = Modifier.weight(1f, fill = false))
            }
        }
    }
}

private val CARD_SHAPE = RoundedCornerShape(24.dp)
private val CARD_FILL = Color(0x0FFFFFFF) // theme-check: ok: the promo art's cards
private val CARD_BORDER = Color(0x1FFFFFFF) // theme-check: ok: the promo art's cards
private val SLOGAN_COLORS = listOf(Color(0xFFB39DFF), Color(0xFF7FB0FF), Color(0xFF5CD0EE)) // theme-check: ok: the promo art's slogan
