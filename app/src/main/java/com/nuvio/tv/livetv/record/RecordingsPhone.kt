package com.nuvio.tv.livetv.record

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.LiveType
import com.nuvio.tv.ui.theme.NuvioTheme

/** Recordings on a phone: the free space and New Recording on their own line; beside the title they left it no room. */
@Composable
internal fun RecordingsPhoneBar(freeBytes: Long, onNew: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        LiveText(
            if (freeBytes != Long.MAX_VALUE) stringResource(R.string.iptv_recui_free, sizeLabel(freeBytes)) else "",
            size = LiveType.Body, color = NuvioTheme.colors.TextSecondary
        )
        PillButton(stringResource(R.string.iptv_recui_add_recording), primary = false, onFocus = {}, onClick = onNew, onMenu = onNew)
    }
}
