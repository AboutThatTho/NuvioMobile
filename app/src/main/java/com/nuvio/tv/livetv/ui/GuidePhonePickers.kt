package com.nuvio.tv.livetv.ui

import androidx.compose.runtime.Composable
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.mui.MuiChannelVisibility
import com.nuvio.tv.livetv.mui.MuiCopySeveral
import com.nuvio.tv.livetv.mui.MuiPickFavorites

/**
 * What a phone picks channels for. The guide's own picking goes by the remote's keys (OK ticks, Left and Right clear or
 * tick all, Back saves), so by touch a list to tap opens instead.
 */
internal sealed interface GuidePick {
    data class Favorites(val title: String?, val channels: List<LiveChannel>) : GuidePick
    /** [from]: the channel whose menu it was, ticked already; null from a category's menu. */
    data class Copy(val from: LiveChannel?, val channels: List<LiveChannel>) : GuidePick
    data object Visibility : GuidePick
}

@Composable
internal fun GuidePhonePicker(vm: LiveTvViewModel, pick: GuidePick?, onClose: () -> Unit) {
    when (pick) {
        null -> Unit
        is GuidePick.Favorites -> MuiPickFavorites(vm, pick.title, pick.channels, onBack = onClose, onDone = onClose)
        is GuidePick.Copy -> {
            val channel = pick.from ?: pick.channels.firstOrNull() ?: return
            MuiCopySeveral(vm, channel, pick.channels, onBack = onClose, onDone = onClose, ticked = pick.from != null)
        }
        GuidePick.Visibility -> MuiChannelVisibility(vm, onBack = onClose, onDone = onClose)
    }
}
