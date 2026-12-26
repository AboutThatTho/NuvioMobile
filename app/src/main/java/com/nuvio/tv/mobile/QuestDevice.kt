package com.nuvio.tv.mobile

import android.os.Build

/**
 * A Meta/Oculus Quest headset. The app runs there as a flat, TV-shaped window and the controller's pointer arrives as
 * touch: it gets the TV's pages (never the upright phone's) with a phone's touch, and [questPointer] shows what the
 * pointer is on.
 */
object QuestDevice {
    /** This device is a Quest. A test sets it. */
    var isQuest: Boolean = matches(Build.MANUFACTURER, Build.BRAND, Build.MODEL)
        internal set

    internal fun matches(manufacturer: String?, brand: String?, model: String?): Boolean {
        val maker = listOf(manufacturer, brand).any { it.equals("oculus", ignoreCase = true) || it.equals("meta", ignoreCase = true) }
        return maker && model.orEmpty().contains("quest", ignoreCase = true)
    }
}
