package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.livetv.sync.SyncAnswer
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.screens.setup.promoCard
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/** Setup Sync's page on a phone or tablet, in [MobileWelcome]'s look; SetupSyncPage decides what it says. [status] while it's busy. */
@Composable
internal fun MobileSetupSync(title: String, body: String, status: String?, answers: List<SyncAnswer>) = MobilePromoPage {
    Column(Modifier.promoCard(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (status != null) LoadingIndicator(Modifier.size(56.dp))
        Text(
            title, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center,
            modifier = Modifier.spokenHeading()
        )
        Text(status ?: body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = NuvioTheme.colors.TextSecondary)
    }
    (if (status == null) answers else answers.takeLast(1)).forEach { it.Tile() }
}
