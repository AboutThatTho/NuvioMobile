package com.nuvio.tv.mobile

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Rational
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Nuvio's own small window ([com.nuvio.tv.launcher.PipWindowHost]) on a phone, once Nuvio is left: it becomes Android's
 * small window and plays on over the other apps, and goes back to its corner when Nuvio is opened again.
 */
object PhoneSmallWindow {
    /** Android's small window shows Nuvio's: it fills it, and the menus stay out of it. */
    var outside by mutableStateOf(false)
        internal set

    private val players = mutableSetOf<Any>()

    /**
     * [player] wants to shrink when Nuvio is left, or no longer does. Each counts for itself: a player's page closes
     * after the small window has taken its video over, and must not take that away.
     */
    internal fun wants(activity: Activity?, player: Any, on: Boolean) {
        if (on) players.add(player) else players.remove(player)
        val ready = players.isNotEmpty()
        MobileMode.pipReady = ready
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching {
            activity.setPictureInPictureParams(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).setAutoEnterEnabled(ready).build())
        }
    }
}

internal fun Context.activity(): Activity? =
    generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()

/** While Nuvio's small window is up. True while it is Android's; never on a TV. */
@Composable
internal fun rememberSmallWindowOutside(playing: Boolean): Boolean {
    if (!rememberIsPhoneDevice()) return false
    val activity = LocalContext.current.activity()
    val outside = rememberMobilePictureInPicture(activity, playing)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, activity) {
        // Android's window is wider than tall: without this the app would turn sideways behind it.
        var held = false
        fun letGo() {
            if (held) MobileMode.heldView = null
            held = false
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && MobileMode.pipReady && activity != null && !MobileMode.hold) {
                MobileMode.heldView = MobileMode.isMobileView(activity)
                held = true
            } else if (event == Lifecycle.Event.ON_RESUME) letGo()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            letGo()
        }
    }
    DisposableEffect(outside) {
        PhoneSmallWindow.outside = outside
        onDispose { PhoneSmallWindow.outside = false }
    }
    // The video ended, or something else took its place, while it was over another app: no window full of Nuvio's pages stays.
    DisposableEffect(activity) {
        onDispose { if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode && !activity.isChangingConfigurations) activity.moveTaskToBack(true) }
    }
    return outside
}
