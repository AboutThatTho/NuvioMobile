package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.screens.setup.promoCard
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/** Setup Sync's page on a phone or tablet, in [MobileWelcome]'s look; SetupSyncPage decides what it says. [status] while it's busy. */
@Composable
internal fun MobileSetupSync(title: String, body: String, status: String?, buttons: List<Pair<Int, () -> Unit>>) = MobilePromoPage {
    Column(Modifier.promoCard(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (status != null) LoadingIndicator(Modifier.size(56.dp))
        Text(
            title, style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center,
            modifier = Modifier.spokenHeading()
        )
        Text(status ?: body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = NuvioTheme.colors.TextSecondary)
        if (status == null) buttons.dropLast(1).forEachIndexed { i, (label, press) -> WideTouchButton(stringResource(label), primary = i == 0, onClick = press) }
    }
    buttons.last().let { (label, press) -> WideTouchButton(stringResource(label), onClick = press) }
}
