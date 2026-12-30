package com.nuvio.tv.thor.bottom

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * The AYN Thor's second screen: Nuvio Thor draws its own pages there (see [BottomUi]) while the app runs on the top
 * screen. Shown while the app is in front, taken away when it isn't, and found again when the screen comes and goes.
 * On a device with one screen this does nothing.
 *
 * MainActivity calls [attach] once (one line).
 */
object BottomScreen {
    private const val TAG = "NuvioThorBottom"

    fun attach(activity: ComponentActivity) {
        val host = Host(activity)
        activity.lifecycle.addObserver(host)
    }

    private class Host(private val activity: ComponentActivity) : DefaultLifecycleObserver, DisplayManager.DisplayListener {
        private val displays = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        private val main = Handler(Looper.getMainLooper())
        private var shown: Screen? = null
        private var started = false

        override fun onStart(owner: LifecycleOwner) {
            started = true
            displays.registerDisplayListener(this, main)
            refresh()
        }

        override fun onStop(owner: LifecycleOwner) {
            started = false
            displays.unregisterDisplayListener(this)
            dismiss()
        }

        override fun onDisplayAdded(displayId: Int) = refresh()
        override fun onDisplayChanged(displayId: Int) = refresh()
        override fun onDisplayRemoved(displayId: Int) {
            if (shown?.display?.displayId == displayId) dismiss()
            refresh()
        }

        private fun refresh() {
            if (!started) return
            val target = secondDisplay()
            if (target == null) { dismiss(); return }
            if (shown?.display?.displayId == target.displayId) return
            dismiss()
            val screen = Screen(activity, target)
            try {
                screen.show()
                shown = screen
                BottomState.active.value = true
            } catch (error: WindowManager.InvalidDisplayException) {
                Log.w(TAG, "The second screen refused the window", error)
            } catch (error: RuntimeException) {
                Log.w(TAG, "Could not show on the second screen", error)
            }
        }

        private fun dismiss() {
            val current = shown ?: return
            shown = null
            BottomState.active.value = false
            runCatching { current.dismiss() }
        }

        private fun ownDisplayId(): Int {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching { activity.display }.getOrNull()
            else @Suppress("DEPRECATION") activity.windowManager.defaultDisplay
            return display?.displayId ?: Display.DEFAULT_DISPLAY
        }

        /** The device's other screen. */
        private fun secondDisplay(): Display? {
            val own = ownDisplayId()
            val presentation = runCatching { displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).toList() }.getOrDefault(emptyList())
            val all = runCatching { displays.displays.toList() }.getOrDefault(emptyList())
            // As the old Thor app found it: the first other screen that is there and not private.
            return (presentation + all).firstOrNull { it.displayId != own && it.isValid && (it.flags and Display.FLAG_PRIVATE) == 0 }
        }
    }

    /** One window on the second screen, holding [BottomUi]. */
    private class Screen(private val activity: ComponentActivity, display: Display) :
        Presentation(activity, display, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setCancelable(false)
            val compose = ComposeView(context).apply {
                id = View.generateViewId()
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent { BottomUi(activity) }
            }
            // Its own container id keeps this view's saved state apart from the top screen's, which shares the registry.
            val container = FrameLayout(context).apply {
                id = View.generateViewId()
                addView(compose, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            listOf<View>(container).plus(listOfNotNull(window?.decorView)).forEach {
                it.setViewTreeLifecycleOwner(activity)
                it.setViewTreeViewModelStoreOwner(activity)
                it.setViewTreeSavedStateRegistryOwner(activity)
            }
            setContentView(container)
        }

        /** The buttons stay the top screen's: touching this screen mustn't take them away from the app. */
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) activity.onBackPressedDispatcher.onBackPressed()
                return true
            }
            return activity.dispatchKeyEvent(event)
        }
    }
}
