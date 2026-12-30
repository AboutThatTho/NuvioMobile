package com.nuvio.tv.thor

import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/** What Nuvio Thor sets up on the app's window when it opens: MainActivity.onCreate calls [onCreate] (one line). */
object ThorDevice {
    fun onCreate(activity: ComponentActivity) {
        com.nuvio.tv.thor.bottom.BottomScreen.attach(activity)
        com.nuvio.tv.thor.bottom.ThorBrightness.restore(activity)
        // Ambilight reads the picture while the app is in front.
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = com.nuvio.tv.thor.effects.Ambilight.attach(activity)
            override fun onStop(owner: LifecycleOwner) = com.nuvio.tv.thor.effects.Ambilight.detach(activity)
        })
    }
}
