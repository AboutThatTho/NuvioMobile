package com.nuvio.tv.youtube

import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The red LIVE marker shown over a live YouTube broadcast while the controls are up. [besideBack]: a phone has Back in its corner. */
@Composable
fun YouTubeLiveBadge(modifier: Modifier = Modifier, besideBack: Boolean = false) {
    Box(
        modifier = modifier
            .padding(start = if (besideBack) NuvioTheme.spacing.xxxl + 20.dp else 20.dp, top = 20.dp, end = 20.dp, bottom = 20.dp)
            .background(NuTubeColors.Red, RoundedCornerShape(NuvioTheme.radii.xs))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(stringResource(R.string.nutube_live_badge), color = NuTubeColors.OnImage, style = androidx.tv.material3.MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}
