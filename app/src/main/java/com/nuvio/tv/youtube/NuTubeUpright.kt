package com.nuvio.tv.youtube

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Phone only: nuTube videos play upright, as in the YouTube app: the video at the top, its title and channel under
 * it, and full screen when the phone is turned sideways. Off, they always play full screen in landscape.
 */
object NuTubeUpright {
    private const val PREFS = "nutube_upright"
    private const val KEY = "enabled"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}

/** The setting, shown only on a phone. */
@Composable
fun NuTubeUprightSettingRow() {
    if (!com.nuvio.tv.mobile.rememberIsPhoneDevice()) return
    val context = LocalContext.current
    var on by remember { mutableStateOf(NuTubeUpright.enabled(context)) }
    SettingsToggleRow(
        title = stringResource(R.string.nutube_upright_title),
        subtitle = stringResource(R.string.nutube_upright_sub),
        checked = on,
        onToggle = {
            on = !on
            NuTubeUpright.setEnabled(context, on)
        }
    )
}

/** True inside the upright video: the controls leave out what the details under it already show. */
val LocalNuTubeUpright = androidx.compose.runtime.staticCompositionLocalOf { false }

/** The player: full size, or while [upright] the video at the top (16:9 inside [content]) with [details] under it. */
@Composable
fun NuTubeUprightFrame(upright: Boolean, details: @Composable () -> Unit, content: @Composable () -> Unit) {
    if (!upright) {
        content()
        return
    }
    Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).statusBarsPadding()) {
        androidx.compose.runtime.CompositionLocalProvider(LocalNuTubeUpright provides true) { content() }
        details()
    }
}

/** Under the upright video: its title, and the channel with its subscribers. */
@Composable
fun NuTubeUprightDetails(title: String?, channel: String?, subscribers: String?) {
    Column(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.lg)) {
        title?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        channel?.takeIf { it.isNotBlank() }?.let { name ->
            val line = subscribers?.let { subscriberCountOnly(it) }
                ?.let { stringResource(R.string.nutube_channel_subscribers, name, it) } ?: name
            Text(
                line,
                style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                color = NuvioTheme.colors.TextSecondary,
                modifier = Modifier.padding(top = NuvioTheme.spacing.sm),
            )
        }
    }
}
