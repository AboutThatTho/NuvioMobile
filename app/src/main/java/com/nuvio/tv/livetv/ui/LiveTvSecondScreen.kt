package com.nuvio.tv.livetv.ui

/**
 * A second screen that can show the guide while the picture stays full screen (the AYN Thor's bottom screen). Asked
 * first when full screen would be left for the guide: true means it showed the guide there and nothing else happens.
 */
object LiveTvSecondScreen {
    @Volatile
    var showGuide: (() -> Boolean)? = null

    fun tookGuide(): Boolean = runCatching { showGuide?.invoke() == true }.getOrDefault(false)
}
