package com.nuvio.tv.thor.ds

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
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val TAG = "NuvioDualScreen"

/** How long the remote stays up after playback stops, so switching episodes doesn't flicker it. */
private const val DISMISS_GRACE_MS = 2_500L

/**
 * Keeps a second built-in display (such as the AYN Thor's bottom screen) in use while Nuvio is
 * open: a home dashboard when nothing plays, and the player remote during playback.
 */
internal class DualScreenPresentationController(
    private val activity: androidx.activity.ComponentActivity,
) : DisplayManager.DisplayListener {
    private val displayManager = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val handler = Handler(Looper.getMainLooper())
    private var scope: CoroutineScope? = null
    private var presentation: RemotePresentation? = null
    private var started = false
    private var playerActive = false
    /** Set by the Hide button; cleared when a new video starts or Nuvio comes back to the front. */
    private var hiddenForThisVideo = false
    private var reportedThisVideo = false
    private var cursor: TouchpadCursor? = null
    private val dismissRunnable = Runnable { dismissPresentation() }
    /** Foldables (no second display): the remote in the other half of the same window, or as a sheet (FoldPane). */
    private val foldPane = FoldPane(activity) { cursor ?: TouchpadCursor(activity).also { cursor = it } }

    fun onStart() {
        if (started) return
        started = true
        hiddenForThisVideo = false
        DualScreenSettings.initialize(activity)
        Ambilight.initialize(activity)
        RingSetup.initialize(activity)
        WhiteBalance.initialize(activity)
        Ambilight.attach(activity)
        DualScreenFeatures.attach(activity)
        DualScreenKeyboard.hideSystemKeyboard = {
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
        }
        if (cursor == null) cursor = TouchpadCursor(activity)
        cursor?.let { DualScreenInput.attach(activity, it) }
        runCatching { displayManager.registerDisplayListener(this, handler) }
        com.nuvio.tv.livetv.ui.LiveTvSecondScreen.showGuide = ::liveGuideBelow
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = newScope
        foldPane.start(newScope)
        newScope.launch {
            DualScreenBridge.state
                .map { it != null }
                .distinctUntilChanged()
                .collect { active ->
                    if (active && !playerActive) {
                        hiddenForThisVideo = false
                        reportedThisVideo = false
                    }
                    playerActive = active
                    topBars(hidden = active)
                    Ambilight.setVideoActive(active)
                    DualScreenFeatures.refreshAll()
                    refresh()
                }
        }
    }

    /**
     * While something plays, the top screen's back / home bar is hidden too (a swipe from the edge brings it back for a
     * moment), so the picture has the whole screen, in Live TV as well.
     */
    private fun topBars(hidden: Boolean) {
        runCatching {
            val w = activity.window
            androidx.core.view.WindowInsetsControllerCompat(w, w.decorView).apply {
                systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (hidden) hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
                else show(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            }
        }
    }

    /**
     * Live TV: the guide goes to the bottom screen (its Guide tab) and the picture stays full screen on top. Only while
     * a channel plays with the remote showing; already on the Guide tab, Back leaves full screen as before.
     */
    private fun liveGuideBelow(): Boolean {
        val s = DualScreenBridge.state.value ?: return false
        if (s.liveChannelKey == null || presentation == null || !DualScreenGamepad.remoteVisible) return false
        if (DualScreenGamepad.ui.value.tab == RemoteTab.Guide && !CinemaView.on.value) return false
        if (CinemaView.on.value) CinemaView.close()
        DualScreenGamepad.selectTab(RemoteTab.Guide)
        return true
    }

    fun onStop() {
        if (!started) return
        started = false
        scope?.cancel()
        scope = null
        com.nuvio.tv.livetv.ui.LiveTvSecondScreen.showGuide = null
        if (playerActive) topBars(hidden = false)
        runCatching { displayManager.unregisterDisplayListener(this) }
        foldPane.stop()
        handler.removeCallbacks(dismissRunnable)
        dismissPresentation()
        Ambilight.setVideoActive(false)
        DualScreenFeatures.detach(activity)
        DualScreenKeyboard.hideSystemKeyboard = null
        Ambilight.detach(activity)
    }

    fun onDestroy() {
        onStop()
        cursor?.let { DualScreenInput.detach(it) }
        cursor?.release()
        cursor = null
    }

    override fun onDisplayAdded(displayId: Int) = refresh()

    override fun onDisplayRemoved(displayId: Int) {
        if (presentation?.display?.displayId == displayId) dismissPresentation()
        refresh()
    }

    override fun onDisplayChanged(displayId: Int) = refresh()

    private fun refresh() {
        if (!started || activity.isFinishing || activity.isDestroyed) {
            dismissPresentation()
            return
        }
        if (hiddenForThisVideo) {
            dismissPresentation()
            return
        }
        handler.removeCallbacks(dismissRunnable)
        val target = findSecondaryDisplay()
        // No second display: a foldable uses its fold instead (nothing changes on an ordinary phone).
        foldPane.setEnabled(target == null)
        val current = presentation
        if (current != null && (target == null || current.display.displayId != target.displayId)) {
            dismissPresentation()
        }
        if (target == null) {
            Log.i(TAG, "No second screen found. Screens: ${describeDisplays()}")
            return
        }
        if (presentation == null) showOn(target)
    }

    /** Test builds: says once per video, on the top screen, what happened with the second screen. */
    private fun report(message: String) {
        Log.i(TAG, message)
        if (reportedThisVideo) return
        reportedThisVideo = true
        runCatching { Toast.makeText(activity, "Dual screen: $message", Toast.LENGTH_LONG).show() }
    }

    private fun describeDisplays(): String {
        val ownDisplayId = currentDisplayId()
        val displays = runCatching { displayManager.displays.toList() }.getOrDefault(emptyList())
        if (displays.isEmpty()) return "none"
        return displays.joinToString { display ->
            buildString {
                append('#').append(display.displayId).append(' ').append(display.name)
                if (display.displayId == ownDisplayId) append(" (app)")
                if ((display.flags and Display.FLAG_PRIVATE) != 0) append(" (private)")
                if ((display.flags and Display.FLAG_PRESENTATION) != 0) append(" (presentation)")
            }
        }
    }

    private fun findSecondaryDisplay(): Display? {
        val ownDisplayId = currentDisplayId()
        val presentationDisplays = runCatching {
            displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).toList()
        }.getOrDefault(emptyList())
        val allDisplays = runCatching { displayManager.displays.toList() }.getOrDefault(emptyList())
        return (presentationDisplays + allDisplays).firstOrNull { display ->
            display.displayId != ownDisplayId &&
                display.isValid &&
                (display.flags and Display.FLAG_PRIVATE) == 0
        }
    }

    private fun currentDisplayId(): Int {
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { activity.display }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay
        }
        return display?.displayId ?: Display.DEFAULT_DISPLAY
    }

    private fun showOn(display: Display) {
        val touchCursor = cursor ?: TouchpadCursor(activity).also { cursor = it }
        val newPresentation = RemotePresentation(
            activity = activity,
            display = display,
            cursor = touchCursor,
            onHide = {
                hiddenForThisVideo = true
                refresh()
            },
        )
        try {
            newPresentation.show()
            presentation = newPresentation
            DualScreenGamepad.remoteVisible = true
            DualScreenAppBridge.setSecondScreenActive(true)
            Log.i(TAG, "Remote shown on display ${display.displayId} ${display.name}")
        } catch (error: WindowManager.InvalidDisplayException) {
            Log.w(TAG, "Second display ${display.displayId} refused the remote", error)
            report("screen #${display.displayId} ${display.name} refused it (${error.message}). Screens: ${describeDisplays()}")
        } catch (error: RuntimeException) {
            Log.w(TAG, "Could not show remote on display ${display.displayId}", error)
            report("couldn't show on #${display.displayId}: ${error.javaClass.simpleName} ${error.message}")
        }
    }

    private fun dismissPresentation() {
        handler.removeCallbacks(dismissRunnable)
        val current = presentation ?: return
        presentation = null
        DualScreenGamepad.remoteVisible = false
        DualScreenAppBridge.setSecondScreenActive(false)
        runCatching { current.dismiss() }
    }
}

private class RemotePresentation(
    private val activity: androidx.activity.ComponentActivity,
    display: Display,
    cursor: TouchpadCursor,
    private val onHide: () -> Unit,
) : Presentation(activity, display, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {
    private val host: DualScreenHost = ActivityDualScreenHost(activity, cursor) { window }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setCancelable(false)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val composeView = ComposeView(context).apply {
            id = View.generateViewId()
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                // One size on any screen: the bottom screen's width is set in dp (the size setting), so text and buttons
                // are as big as chosen whatever the display's own density.
                val scale by DualScreenSettings.uiScale.collectAsStateWithLifecycle()
                val metrics = context.resources.displayMetrics
                val density = remember(scale, metrics.widthPixels) {
                    androidx.compose.ui.unit.Density(metrics.widthPixels / DualScreenSettings.uiWidthDp(), 1f)
                }
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides density) {
                    SecondScreenContent(host, onHide)
                }
            }
        }
        // A container with its own id keeps this ComposeView's saved state apart from the
        // activity's main content, which shares the same SavedStateRegistry.
        val container = FrameLayout(context).apply {
            id = View.generateViewId()
            addView(
                composeView,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
        }
        container.setViewTreeLifecycleOwner(activity)
        container.setViewTreeViewModelStoreOwner(activity)
        container.setViewTreeSavedStateRegistryOwner(activity)
        setContentView(container)
        window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(activity)
            decor.setViewTreeViewModelStoreOwner(activity)
            decor.setViewTreeSavedStateRegistryOwner(activity)
        }
        hideSystemBars()
    }

    /** The bottom screen's own back / home bar hidden (a swipe from the edge brings it back for a moment): the whole screen is ours. */
    private fun hideSystemBars() {
        val w = window ?: return
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
        androidx.core.view.WindowInsetsControllerCompat(w, w.decorView).apply {
            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!com.nuvio.tv.thor.ThorTriggers.digital(event)) return true // the trigger's axis already pressed it
        if (DualScreenGamepad.handle(event)) return true
        // Back pressed while this screen has focus acts on the app, not on this window.
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                activity.onBackPressedDispatcher.onBackPressed()
            }
            return true
        }
        // Touching this screen gives it the buttons; the D-pad and A still drive the main screen.
        if (DualScreenInput.isNavigationKey(event.keyCode)) {
            DualScreenAppBridge.markMainInteraction(android.os.SystemClock.uptimeMillis())
            activity.window.superDispatchKeyEvent(DualScreenInput.translateForApp(event) ?: event)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        com.nuvio.tv.thor.ThorTriggers.motion(event, activity)
        if (DualScreenInput.onGenericMotion(event)) return true
        return super.dispatchGenericMotionEvent(event)
    }
}

/**
 * What the second screen shows, wherever it is: the Thor's bottom screen, or the other half of a foldable (FoldPane).
 * The theater, a keyboard, a title's details, the remote while something plays, else Home.
 */
@androidx.compose.runtime.Composable
internal fun SecondScreenContent(host: DualScreenHost, onHide: () -> Unit) {
    ThorDsTheme {
        val state by DualScreenBridge.state.collectAsStateWithLifecycle()
        val detail by DualScreenDetailBridge.state.collectAsStateWithLifecycle()
        val searchQuery by DualScreenSearchBridge.query.collectAsStateWithLifecycle()
        val current = state
        val currentDetail = detail
        val currentQuery = searchQuery
        val editing by DualScreenKeyboard.editing.collectAsStateWithLifecycle()
        val cinema by CinemaView.on.collectAsStateWithLifecycle()
        val currentEditing = editing
        val docked by CinemaView.docked.collectAsStateWithLifecycle()
        if (cinema) {
            com.nuvio.tv.thor.theater.TheaterTab(cinema = !docked)
        } else if (currentEditing != null) {
            DualScreenSearchKeyboard(
                query = currentEditing.text,
                placeholder = currentEditing.request.placeholder,
                doneLabel = currentEditing.request.doneLabel,
                showRecent = false,
                onCancel = { DualScreenKeyboard.cancelEditing() },
            )
        } else if (currentQuery != null && current == null) {
            DualScreenSearchKeyboard(query = currentQuery)
        } else if (currentDetail != null && current == null) {
            DualScreenDetailCard(state = currentDetail, actions = DualScreenDetailBridge.actions)
        } else if (current != null) {
            DualScreenRemote(
                state = current,
                actions = DualScreenBridge.actions,
                host = host,
                onHide = onHide,
            )
        } else {
            DualScreenHome(
                host = host,
                onHide = onHide,
                onBrowse = null,
            )
        }
    }
}
