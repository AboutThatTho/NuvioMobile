package com.nuvio.tv.thor.ds

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where a foldable's fold is, in window pixels, and how far open it is. */
internal data class FoldInfo(
    val left: Int, val top: Int, val right: Int, val bottom: Int,
    /** The fold runs top to bottom (book, or a Surface Duo held upright): the halves are side by side. */
    val vertical: Boolean,
    /** Half open (tabletop or book posture). */
    val halfOpened: Boolean,
    /** Two real screens with a hinge between them (Surface Duo), or a fold the system says separates the halves. */
    val separating: Boolean,
)

internal enum class FoldMode { None, Split, Sheet }

/** A rectangle in window pixels. */
internal data class Box4(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

internal data class FoldLayout(val mode: FoldMode, val picture: Box4, val pane: Box4)

/**
 * How a foldable is used, from its fold ([fold]: null when there is none, e.g. a Galaxy Z Fold's cover screen or an
 * ordinary phone) in a [w] x [h] window:
 * - half open, or two screens with a hinge: split like the Thor, the picture on the top (or left) half, the remote on
 *   the other, nothing under the hinge;
 * - open flat: the picture has the whole screen and the remote is a sheet that slides up over its lower part;
 * - no fold: the app as it always was.
 */
internal fun foldLayout(w: Int, h: Int, fold: FoldInfo?): FoldLayout {
    val all = Box4(0, 0, w, h)
    if (fold == null || w <= 0 || h <= 0) return FoldLayout(FoldMode.None, all, all)
    if (fold.halfOpened || fold.separating) {
        return if (fold.vertical) {
            FoldLayout(FoldMode.Split, Box4(0, 0, fold.left.coerceIn(0, w), h), Box4(fold.right.coerceIn(0, w), 0, w, h))
        } else {
            FoldLayout(FoldMode.Split, Box4(0, 0, w, fold.top.coerceIn(0, h)), Box4(0, fold.bottom.coerceIn(0, h), w, h))
        }
    }
    // Flat: a sheet over the bottom (60% of a tall screen; on a wide one, the right 45% so the picture stays in view).
    return if (w > h) FoldLayout(FoldMode.Sheet, all, Box4((w * 0.55f).toInt(), 0, w, h))
    else FoldLayout(FoldMode.Sheet, all, Box4(0, (h * 0.4f).toInt(), w, h))
}

/**
 * The second screen on a foldable (Galaxy Z Fold, Surface Duo and other phones that fold in the middle), in the app's
 * own window, used when there's no second display (the Thor has one, and keeps its Presentation). Split: the app is
 * confined to the picture half and the remote fills the other. Flat: the picture has the screen, a small "Remote" tab
 * along the edge opens the remote as a sheet while something plays (Back, the tab or a swipe down closes it).
 */
internal class FoldPane(private val activity: ComponentActivity, private val cursor: () -> TouchpadCursor) {
    private val mutableFold = MutableStateFlow<FoldInfo?>(null)
    val fold: StateFlow<FoldInfo?> = mutableFold.asStateFlow()
    private val sheetOpen = MutableStateFlow(false)
    private val mode = MutableStateFlow(FoldMode.None)
    private var container: FrameLayout? = null
    private var enabled = false
    private var playing = false
    private val decor get() = activity.window.decorView as? FrameLayout
    private val content get() = activity.findViewById<ViewGroup>(android.R.id.content)
    private val relayout = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or_, ob -> if (r - l != or_ - ol || b - t != ob - ot) apply() }
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { close() }
    }

    private var backAdded = false

    fun start(scope: CoroutineScope) {
        if (!backAdded) { activity.onBackPressedDispatcher.addCallback(activity, back); backAdded = true }
        scope.launch {
            WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
                val f = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
                mutableFold.value = f?.let {
                    FoldInfo(
                        it.bounds.left, it.bounds.top, it.bounds.right, it.bounds.bottom,
                        vertical = it.orientation == FoldingFeature.Orientation.VERTICAL,
                        halfOpened = it.state == FoldingFeature.State.HALF_OPENED,
                        separating = it.isSeparating,
                    )
                }
                apply()
            }
        }
        scope.launch { DualScreenBridge.state.collect { s -> val now = s != null; if (now != playing) { playing = now; if (!now) close(); apply() } } }
        scope.launch { sheetOpen.collect { apply() } }
        decor?.addOnLayoutChangeListener(relayout)
    }

    /** Only when there is no second display (the Thor's bottom screen wins). */
    fun setEnabled(on: Boolean) {
        if (enabled == on) return
        enabled = on
        apply()
    }

    fun stop() {
        decor?.removeOnLayoutChangeListener(relayout)
        remove()
    }

    private fun close() { sheetOpen.value = false }

    private fun apply() {
        val d = decor ?: return
        val layout = foldLayout(d.width, d.height, if (enabled) mutableFold.value else null)
        mode.value = layout.mode
        when (layout.mode) {
            FoldMode.None -> remove()
            FoldMode.Split -> {
                show(layout.pane)
                confine(layout.picture, d)
                DualScreenGamepad.remoteVisible = true
                DualScreenAppBridge.setSecondScreenActive(true)
                back.isEnabled = false
            }
            FoldMode.Sheet -> {
                confine(null, d)
                DualScreenAppBridge.setSecondScreenActive(false)
                if (!playing) { remove(); return }
                val open = sheetOpen.value
                DualScreenGamepad.remoteVisible = open
                back.isEnabled = open
                if (open) show(layout.pane)
                else {
                    // Closed: just the tab, centred on the edge the sheet comes from.
                    val density = activity.resources.displayMetrics.density
                    val tabW = (132 * density).toInt(); val tabH = (30 * density).toInt()
                    show(
                        if (layout.pane.left > 0) Box4(d.width - tabH, (d.height - tabW) / 2, d.width, (d.height + tabW) / 2)
                        else Box4((d.width - tabW) / 2, d.height - tabH, (d.width + tabW) / 2, d.height),
                    )
                }
            }
        }
    }

    /** The app's own screen kept to [picture] (null: all of it), by padding its content. */
    private fun confine(picture: Box4?, d: FrameLayout) {
        val c = content ?: return
        if (picture == null) { c.setPadding(0, 0, 0, 0); return }
        c.setPadding(0, 0, (d.width - picture.right).coerceAtLeast(0), (d.height - picture.bottom).coerceAtLeast(0))
    }

    private fun show(area: Box4) {
        val d = decor ?: return
        val view = container ?: create().also { container = it; d.addView(it) }
        view.layoutParams = FrameLayout.LayoutParams(area.width, area.height).apply {
            leftMargin = area.left; topMargin = area.top; gravity = android.view.Gravity.TOP or android.view.Gravity.START
        }
        view.bringToFront()
    }

    private fun remove() {
        container?.let { decor?.removeView(it) }
        container = null
        content?.setPadding(0, 0, 0, 0)
        back.isEnabled = false
        if (mode.value != FoldMode.Split) {
            DualScreenGamepad.remoteVisible = false
            DualScreenAppBridge.setSecondScreenActive(false)
        }
    }

    private fun create(): FrameLayout {
        val host: DualScreenHost = ActivityDualScreenHost(activity, cursor()) { null }
        val compose = ComposeView(activity).apply {
            id = View.generateViewId()
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val m by mode.collectAsState()
                val open by sheetOpen.collectAsState()
                FoldPaneContent(m, open, host, onOpen = { sheetOpen.value = true }, onClose = { close() })
            }
        }
        // Its own id keeps this ComposeView's saved state apart from the app's (they share a registry).
        return FrameLayout(activity).apply {
            id = View.generateViewId()
            addView(compose, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            setViewTreeLifecycleOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
        }
    }
}

/**
 * The density the second screen's content uses in a [wPx] x [hPx] pane: the chosen size (Normal, Large…) across the
 * width, as on the Thor, but never so big that a short, wide half (a Fold in tabletop) can't fit the controls.
 */
internal fun foldDensity(wPx: Int, hPx: Int): Density {
    val wide = DualScreenSettings.uiWidthDp()
    val byWidth = wPx / wide
    // A short half (tabletop) shows the player's controls and hides the lists (the slim bar takes over if needed).
    val byHeight = hPx / (wide * 0.62f)
    return Density(minOf(byWidth, byHeight).coerceAtLeast(1f), 1f)
}

@Composable
internal fun FoldPaneContent(mode: FoldMode, open: Boolean, host: DualScreenHost, onOpen: () -> Unit, onClose: () -> Unit) {
    if (mode == FoldMode.Sheet && !open) {
        // The tab that opens the remote (tap, or swipe it up).
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(Color(0xCC15181B))
                .pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy < -8f) onOpen() } }
                .clickable(onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) { Text("Remote", color = Color(0xFFF6F8FB), fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val density = foldDensity(constraints.maxWidth, constraints.maxHeight)
        Column(Modifier.fillMaxSize()) {
            if (mode == FoldMode.Sheet) {
                // A grab bar: tap or swipe it down to close the sheet.
                Box(
                    Modifier.fillMaxWidth().height(28.dp).background(Color.Black)
                        .pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy > 8f) onClose() } }
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.width(44.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF6A7380))) }
            }
            CompositionLocalProvider(LocalDensity provides density) {
                Box(Modifier.fillMaxSize()) { SecondScreenContent(host, onHide = { if (mode == FoldMode.Sheet) onClose() }) }
            }
        }
    }
}

/** A game controller is attached (the Thor's own, or one paired to a phone): only then show button hints. */
internal object Gamepads {
    fun present(): Boolean = android.os.Build.FINGERPRINT == "robolectric" || runCatching {
        android.view.InputDevice.getDeviceIds().any { id ->
            val d = android.view.InputDevice.getDevice(id) ?: return@any false
            !d.isVirtual && (d.sources and android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD
        }
    }.getOrDefault(false)
}
