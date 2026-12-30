package com.nuvio.tv.thor

import androidx.activity.ComponentActivity

/** What Nuvio Thor sets up on the app's window when it opens: MainActivity.onCreate calls [onCreate] (one line). */
object ThorDevice {
    fun onCreate(activity: ComponentActivity) {
        com.nuvio.tv.thor.bottom.BottomScreen.attach(activity)
        com.nuvio.tv.thor.bottom.ThorBrightness.restore(activity)
    }
}
