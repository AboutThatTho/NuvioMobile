package com.nuvio.tv.ui.screens.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.LauncherLogo
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.PROMO_TEXT
import com.nuvio.tv.ui.components.promoGlowBackground
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/**
 * One page of the first-run setup on a TV, in the look of its first screen ([PhoneSetupPage]): on the left what it is
 * about ([SetupPageTitle]), on the right the [answers] as `PromoChoice` tiles.
 */
@Composable
internal fun SetupPage(title: String, body: String, step: String? = null, detail: String? = null, answers: @Composable ColumnScope.() -> Unit) {
    Row(
        Modifier.fillMaxSize().promoGlowBackground().padding(horizontal = 56.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        SetupPageTitle(title, body, Modifier.weight(1f), step, detail)
        Column(
            // Room at the ends for the highlighted tile, which grows a little.
            Modifier.width(480.dp).verticalScroll(rememberScrollState()).padding(vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), content = answers
        )
    }
}

/** The left half of a setup page: logo, a small [step] line, the bold title, one or two short sentences and a small [detail]. */
@Composable
internal fun SetupPageTitle(title: String, body: String, modifier: Modifier = Modifier, step: String? = null, detail: String? = null) {
    Column(modifier) {
        LauncherLogo(modifier = Modifier.height(72.dp))
        Spacer(Modifier.height(28.dp))
        if (step != null) {
            Text(step, style = MaterialTheme.typography.titleMedium, color = PROMO_TEXT.first())
            Spacer(Modifier.height(4.dp))
        }
        Text(title, style = MaterialTheme.typography.displayMedium.copy(lineBreak = LineBreak.Heading, brush = Brush.linearGradient(listOf(NuvioTheme.colors.TextPrimary) + PROMO_TEXT)), modifier = Modifier.spokenHeading())
        Spacer(Modifier.height(12.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading), color = NuvioTheme.colors.TextSecondary)
        if (detail != null) {
            Spacer(Modifier.height(16.dp))
            Text(detail, style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading), color = NuvioTheme.colors.TextSecondary)
        }
    }
}

/** Something a setup page is busy with, above its answers. */
@Composable
internal fun SetupPageBusy(status: String) {
    Row(
        Modifier.padding(start = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        LoadingIndicator(modifier = Modifier.size(40.dp))
        Text(status, style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
    }
}
