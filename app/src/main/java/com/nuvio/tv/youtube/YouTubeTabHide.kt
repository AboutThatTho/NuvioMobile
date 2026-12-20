package com.nuvio.tv.youtube

import android.content.Context
import android.widget.Toast
import com.nuvio.tv.R

/**
 * Holding OK on a tab hides it from the strip, and a toast says where it comes back: Settings › nuTube ›
 * Visible Tabs (the same switch, [YouTubeSettings.setTabVisible]). The last tab showing can't be hidden.
 *
 * Returns the tabs now showing, or null when nothing was hidden.
 */
internal fun hideTabFromStrip(context: Context, tab: YtTab, showing: List<YtTab>): List<YtTab>? {
    if (showing.size <= 1) {
        Toast.makeText(context, R.string.onetube_tab_last_one, Toast.LENGTH_SHORT).show()
        return null
    }
    YouTubeSettings.setTabVisible(context, tab, false)
    Toast.makeText(context, context.getString(R.string.onetube_tab_hidden_toast, context.getString(tab.titleRes)), Toast.LENGTH_LONG).show()
    return YouTubeSettings.visibleTabs(context)
}
