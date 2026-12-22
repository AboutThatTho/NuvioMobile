package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** While [active] on a phone: landscape, no status or navigation bar. Puts the orientation back when it ends. */
@Composable
fun MobileFullscreenLandscape(active: Boolean = true) {
    val activity = LocalContext.current as? android.app.Activity
    val phone = rememberIsPhoneDevice()
    DisposableEffect(activity, phone, active) {
        if (activity == null || !phone || !active) return@DisposableEffect onDispose {}
        val previous = activity.requestedOrientation
        MobileMode.hold = true
        activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            MobileMode.releaseHold(activity)
            activity.requestedOrientation = previous
        }
    }
}

/**
 * While [active] on a phone: the screen turns as the phone is held, and the phone view stays (even sideways); the
 * status and navigation bars hide while [fullScreen]. Puts the orientation back when it ends.
 */
@Composable
fun MobileFullscreenFollowRotation(active: Boolean, fullScreen: Boolean) {
    val activity = LocalContext.current as? android.app.Activity
    val phone = rememberIsPhoneDevice()
    DisposableEffect(activity, phone, active) {
        if (activity == null || !phone || !active) return@DisposableEffect onDispose {}
        val previous = activity.requestedOrientation
        MobileMode.hold = true
        activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        onDispose {
            WindowCompat.getInsetsController(activity.window, activity.window.decorView).show(WindowInsetsCompat.Type.systemBars())
            MobileMode.releaseHold(activity)
            activity.requestedOrientation = previous
        }
    }
    DisposableEffect(activity, phone, active, fullScreen) {
        if (activity != null && phone && active) {
            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullScreen) controller.hide(WindowInsetsCompat.Type.systemBars()) else controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {}
    }
}

/** A swipe up (or down) with a finger on a phone: [onUp] / [onDown], e.g. next and previous channel. */
@Composable
fun Modifier.mobileSwipeVertical(onUp: () -> Unit, onDown: () -> Unit): Modifier {
    if (!rememberIsPhoneDevice()) return this
    val up = rememberUpdatedState(onUp)
    val down = rememberUpdatedState(onDown)
    return pointerInput(Unit) {
        var total = 0f
        detectVerticalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
                if (total <= -140f) up.value() else if (total >= 140f) down.value()
                total = 0f
            },
            onDragCancel = { total = 0f },
            onVerticalDrag = { _, delta -> total += delta },
        )
    }
}

/**
 * Covers the phone while it turns back upright after a full-screen player ([MobileMode.turningBack]), then lets
 * the layout follow the screen again. Gives up after a moment in case the phone stays sideways.
 */
@Composable
fun MobileRotationCover(leaving: Boolean = false) {
    val upright = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
    val turning = MobileMode.turningBack || (leaving && !upright)
    androidx.compose.runtime.LaunchedEffect(MobileMode.turningBack, upright) {
        if (!MobileMode.turningBack) return@LaunchedEffect
        if (upright) androidx.compose.runtime.withFrameNanos { } else kotlinx.coroutines.delay(1_500)
        MobileMode.hold = false
        MobileMode.turningBack = false
    }
    if (turning) {
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize().background(com.nuvio.tv.ui.theme.NuvioTheme.colors.Background)
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
        )
    }
}
