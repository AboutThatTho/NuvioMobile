package com.nuvio.tv.thor

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.nuvio.tv.thor.ds.DualScreenGamepad
import com.nuvio.tv.thor.ds.DualScreenPresentationController

/**
 * What Nuvio Thor sets up on the app's window: the second screen (MainActivity.onCreate calls [onCreate], one line)
 * and the Thor's buttons (MainActivity.dispatchKeyEvent calls [key], one line).
 */
object ThorDevice {
    fun onCreate(activity: ComponentActivity) {
        com.nuvio.tv.thor.ds.ThorData.setActivity(activity)
        // Analog L2 / R2 (ThorTriggers): the window's motion events pass by it first.
        val window = activity.window
        val original = window.callback
        window.callback = object : android.view.Window.Callback by original {
            override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean {
                ThorTriggers.motion(event, activity)
                return original.dispatchGenericMotionEvent(event)
            }
        }
        val controller = DualScreenPresentationController(activity)
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = controller.onStart()
            override fun onStop(owner: LifecycleOwner) = controller.onStop()
            override fun onDestroy(owner: LifecycleOwner) = controller.onDestroy()
        })
    }

    /**
     * The Thor's buttons: the remote's controls while something plays (returns [event], handled), otherwise the
     * Thor's face buttons as the remote's (a new event to dispatch), or null to leave the event to the app.
     */
    fun key(event: KeyEvent): KeyEvent? {
        if (!ThorTriggers.digital(event)) return event // the trigger's axis already pressed it
        if (DualScreenGamepad.handle(event)) return event
        return ThorKeys.translate(event)
    }
}
