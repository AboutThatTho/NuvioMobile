package com.nuvio.tv.quest

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.lifecycle.lifecycleScope
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.media.SleepTimer
import kotlinx.coroutines.launch

/**
 * Nuvio in a VR theater. It is the launcher's own activity; its window is shown on a display of our own, whose picture
 * is the theater's screen (see `src/main/cpp/vr`). The controllers' pointer comes back as touch on that window.
 *
 * The trick is [getWindow]: the launcher asks for its window and gets the one on the theater's screen, while Android
 * gets the activity's real, empty one, which it needs to run the activity.
 */
@SuppressLint("NewApi") // A Quest is on Android 10 or later
class QuestVrActivity : MainActivity(), QuestNative.Listener {
    private var display: VirtualDisplay? = null
    private var surface: Surface? = null
    private var screen: Presentation? = null
    private var redirect = false
    private var tablets: QuestTablets? = null
    private var room: QuestRoom? = null
    private var started = false
    private var preview = false

    override fun attachBaseContext(newBase: Context) {
        // A TV's screen: 960 by 540, as the launcher expects of a 1080p TV.
        val config = Configuration(newBase.resources.configuration).apply {
            densityDpi = DPI
            screenWidthDp = WIDTH * 160 / DPI
            screenHeightDp = HEIGHT * 160 / DPI
            smallestScreenWidthDp = screenHeightDp
            orientation = Configuration.ORIENTATION_LANDSCAPE
        }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun getWindow(): Window? = (if (redirect) screen?.window else null) ?: super.getWindow()

    override fun onCreate(savedInstanceState: Bundle?) {
        val vr = QuestNative.load()
        if (vr) openScreen()
        QuestVr.on = screen != null
        if (screen != null) com.nuvio.tv.mobile.QuestDevice.isQuest = true // A preview on another device too
        redirect = screen != null
        // Added first, so everything else comes before it: Back with nowhere to go does nothing, instead of closing the theater.
        if (screen != null) onBackPressedDispatcher.addCallback(object : androidx.activity.OnBackPressedCallback(true) { override fun handleOnBackPressed() = Unit })
        try {
            super.onCreate(savedInstanceState)
        } finally {
            redirect = false
        }
        super.getWindow()?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val shown = screen ?: return
        shown.window?.decorView?.viewTreeObserver?.addOnWindowFocusChangeListener { focused ->
            // Text boxes only take typing in a window with the focus, which Android may keep for the headset's own display.
            if (!focused) shown.window?.decorView?.post { giveFocus() }
        }
        giveFocus()
        QuestNative.listener = this
        // adb shell am start -n com.nuvio.vr/com.nuvio.tv.quest.QuestVrActivity --ez preview true (docs: src/main/cpp/vr/README.md)
        preview = intent?.getBooleanExtra("preview", false) == true
        QuestNative.start(this, if (preview) getExternalFilesDir(null)?.path else null)
        started = true
        val rooms = QuestRoom(this).also { room = it }
        val friends = QuestParty(this, lifecycleScope, rooms, partyRepository)
        rooms.onMoved = friends::moved
        tablets = QuestTablets(this, rooms, friends)
        friends.start(if (preview) intent?.getStringExtra("party") else null)
        lifecycleScope.launch { profileManager.resolvedActiveProfileId.collect { if (it != null) { rooms.profile(it); tablets?.newProfile() } } }
        rooms.load()
        followFile()
    }

    /**
     * A preview is driven from outside, by lines in the file `do.txt` beside its picture: `tap target x y`,
     * `hold target x y`, `move target x y`, `press hand button`, `stick hand x y`, `remote code`, `profile id`, `say who` (a friend of `--es party`),
     * `minute 1` (the sleep timer, with a minute left).
     */
    private fun followFile() {
        if (!preview || isDestroyed) return
        val file = java.io.File(getExternalFilesDir(null), "do.txt")
        val lines = runCatching { if (file.exists()) file.readLines().also { file.delete() } else emptyList() }.getOrDefault(emptyList())
        lines.map { it.trim().split(' ') }.filter { it.size > 1 }.forEach { w ->
            val x = w.getOrNull(2)?.toFloatOrNull() ?: 0f
            val y = w.getOrNull(3)?.toFloatOrNull() ?: 0f
            val on = w[1].toInt()
            when (w[0]) {
                "tap" -> { pointer(on, HOVER, x, y); pointer(on, DOWN, x, y); handler.postDelayed({ pointer(on, UP, x, y) }, 60) }
                "hold" -> { pointer(on, HOVER, x, y); pointer(on, DOWN, x, y); handler.postDelayed({ pointer(on, UP, x, y) }, 900) }
                "move" -> pointer(on, HOVER, x, y)
                "press" -> { button(on, x.toInt(), true); button(on, x.toInt(), false) }
                "stick" -> { stick(on, x, y); handler.postDelayed({ stick(on, 0f, 0f) }, 60) }
                "remote" -> key(on)
                "profile" -> { room?.profile(on); tablets?.newProfile() }
                "say" -> tablets?.heard(on)
                "minute" -> { SleepTimer.set(this, 15); SleepTimer.extend(this, on - 15) }
                "place" -> tablets?.placeNote(on == 1)
            }
        }
        handler.postDelayed(::followFile, 100)
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun openScreen() {
        runCatching {
            val picture = SurfaceTexture(false).apply { setDefaultBufferSize(WIDTH, HEIGHT) }
            picture.setOnFrameAvailableListener { QuestNative.frameArrived() }
            QuestNative.picture = picture
            val out = Surface(picture).also { surface = it }
            val made = getSystemService(DisplayManager::class.java).createVirtualDisplay(
                "Nuvio screen", WIDTH, HEIGHT, DPI, out,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION,
            )
            display = made
            val shown = Presentation(this, made.display, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            shown.setCancelable(false)
            shown.show()
            screen = shown
            QuestVr.windowManager = shown.context.getSystemService(WindowManager::class.java)
            QuestVr.windowType = shown.window?.attributes?.type ?: WindowManager.LayoutParams.TYPE_APPLICATION
        }.onFailure {
            Log.e("NuvioVR", "the theater's screen", it)
            screen = null
        }
    }

    private fun giveFocus() {
        val decor = screen?.window?.decorView ?: return
        decor.dispatchWindowFocusChanged(true)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        redirect = screen != null // Android has put the real window up: from here on, "the window" is the theater's
    }

    override fun onResume() {
        super.onResume()
        giveFocus()
        room?.resume()
        tablets?.resume()
        // Back after a break: the film goes back a few seconds, to pick up the thread. Not in a party, where it would move everyone.
        val away = android.os.SystemClock.elapsedRealtime() - leftAt
        if (leftAt > 0 && away > 60_000 && tablets?.alone == true && (room?.replay ?: 0) > 0) android.os.Handler(mainLooper).postDelayed({
            QuestVr.film?.invoke()?.let { if (it.at > 15_000 && it.id == leftFilm) QuestVr.seekTo?.invoke(it.at - (room?.replay ?: 0) * 1_000L) }
        }, 1_200)
        leftAt = 0
    }

    private var leftAt = 0L
    private var leftFilm: String? = null

    override fun onPause() {
        leftAt = android.os.SystemClock.elapsedRealtime()
        leftFilm = QuestVr.film?.invoke()?.id
        room?.pause()
        tablets?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        if (started) QuestNative.stop()
        QuestNative.listener = null
        tablets?.pause()
        room?.pause()
        QuestVr.on = false
        QuestVr.dialogs.toList().forEach { it.close() }
        super.onDestroy()
        redirect = false
        runCatching { screen?.dismiss() }
        display?.release()
        surface?.release()
        QuestNative.picture?.release()
        QuestNative.picture = null
    }

    private var leaving = false
    private fun leave() { leaving = true; finishAndRemoveTask() }

    /** Back never leaves the theater: the headset's own button does that. */
    override fun finish() { if (leaving || !started) super.finish() else Log.i("NuvioVR", "stayed open") }
    override fun finishAffinity() { if (leaving || !started) super.finishAffinity() else Log.i("NuvioVR", "stayed open") }
    override fun finishAndRemoveTask() { if (leaving || !started) super.finishAndRemoveTask() else Log.i("NuvioVR", "stayed open") }

    /** The launcher reopens itself in places: here that is this activity, not the flat one. */
    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        if (intent.component?.className == MainActivity::class.java.name) intent.setClass(this, QuestVrActivity::class.java)
        super.startActivityForResult(intent, requestCode, options)
    }

    @Deprecated("Deprecated in Java")
    override fun enterPictureInPictureMode() = Unit
    override fun enterPictureInPictureMode(params: android.app.PictureInPictureParams): Boolean = false

    // ---- pointer and keys ----

    /** The window that gets the pointer: the newest dialog, or the launcher. */
    private fun topView(): View? = (QuestVr.dialogs.lastOrNull()?.window ?: screen?.window)?.decorView

    private var pressedView: View? = null
    private var downAt = 0L
    private var hovering: View? = null

    override fun pointer(target: Int, type: Int, x: Float, y: Float) {
        val panels = tablets ?: return
        if (type == DOWN) panels.touched()
        if (target != SCREEN) {
            if (type == DOWN && target < 0) panels.pressedNothing() else if (target >= 0) panels.pointer(target, type, x, y)
            return
        }
        if (type == DOWN && panels.wakeOnly()) return
        val now = SystemClock.uptimeMillis()
        val px = (x * WIDTH).coerceIn(0f, WIDTH - 1f)
        val py = (y * HEIGHT).coerceIn(0f, HEIGHT - 1f)
        when (type) {
            HOVER -> hover(topView(), MotionEvent.ACTION_HOVER_MOVE, px, py, now)
            LEAVE -> {
                // Let go of without pressing: the headset's own menu opened, or the other hand took over
                pressedView?.let { touch(it, MotionEvent.ACTION_CANCEL, px, py, now) }
                pressedView = null
                hover(null, MotionEvent.ACTION_HOVER_EXIT, px, py, now)
            }
            DOWN -> {
                hover(null, MotionEvent.ACTION_HOVER_EXIT, px, py, now)
                downAt = now
                pressedView = topView()?.also { touch(it, MotionEvent.ACTION_DOWN, px, py, now) }
                QuestNative.tick(0)
                onUserInteraction()
            }
            DRAG -> pressedView?.let { touch(it, MotionEvent.ACTION_MOVE, px, py, now) }
            UP -> {
                pressedView?.let { touch(it, MotionEvent.ACTION_UP, px, py, now) }
                pressedView = null
                panels.checkTyping()
            }
        }
    }

    private fun event(action: Int, x: Float, y: Float, now: Long, down: Long, scrollX: Float = 0f, scrollY: Float = 0f, source: Int = InputDevice.SOURCE_TOUCHSCREEN): MotionEvent {
        val pointer = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = if (source == InputDevice.SOURCE_MOUSE) MotionEvent.TOOL_TYPE_MOUSE else MotionEvent.TOOL_TYPE_FINGER })
        val at = arrayOf(MotionEvent.PointerCoords().apply {
            this.x = x; this.y = y; pressure = 1f; size = 1f
            if (scrollX != 0f) setAxisValue(MotionEvent.AXIS_HSCROLL, scrollX)
            if (scrollY != 0f) setAxisValue(MotionEvent.AXIS_VSCROLL, scrollY)
        })
        return MotionEvent.obtain(down, now, action, 1, pointer, at, 0, 0, 1f, 1f, 0, 0, source, 0)
    }

    private fun touch(view: View, action: Int, x: Float, y: Float, now: Long) {
        val e = event(action, x, y, now, downAt)
        runCatching { view.dispatchTouchEvent(e) }.onFailure { Log.w("NuvioVR", "touch", it) }
        e.recycle()
    }

    private var lastX = 0f
    private var lastY = 0f

    private fun hover(view: View?, action: Int, x: Float, y: Float, now: Long) {
        lastX = x; lastY = y
        val before = hovering
        if (before != null && before !== view) send(before, MotionEvent.ACTION_HOVER_EXIT, x, y, now)
        if (view != null) {
            if (before !== view) send(view, MotionEvent.ACTION_HOVER_ENTER, x, y, now)
            if (action == MotionEvent.ACTION_HOVER_MOVE) send(view, action, x, y, now)
        }
        hovering = view
    }

    private fun send(view: View, action: Int, x: Float, y: Float, now: Long, sx: Float = 0f, sy: Float = 0f) {
        val e = event(action, x, y, now, now, sx, sy, InputDevice.SOURCE_MOUSE)
        runCatching { view.dispatchGenericMotionEvent(e) }.onFailure { Log.w("NuvioVR", "hover", it) }
        e.recycle()
    }

    /** The thumbstick over the screen scrolls what the pointer is on, like a mouse wheel. */
    fun scroll(x: Float, y: Float) {
        val view = topView() ?: return
        send(view, MotionEvent.ACTION_SCROLL, lastX, lastY, SystemClock.uptimeMillis(), x, y)
    }

    val pointsAtScreen: Boolean get() = hovering != null

    /** A key as if from the TV's remote. */
    fun key(code: Int, repeat: Int = 0) {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, repeat)
        val up = KeyEvent(now, now + 40, KeyEvent.ACTION_UP, code, 0)
        if (code == KeyEvent.KEYCODE_BACK && QuestVr.backFromSearch()) return
        QuestVr.playerKeys?.let { if (it(down)) { it(up); return } }
        val dialog = QuestVr.dialogs.lastOrNull()
        runCatching {
            if (dialog != null) { dialog.dispatchKeyEvent(down); dialog.dispatchKeyEvent(up) }
            else { dispatchKeyEvent(down); dispatchKeyEvent(up) }
        }.onFailure { Log.w("NuvioVR", "key $code", it) }
    }

    /** The text box being typed in, in whichever window is on top. */
    fun editor(): View? = topView()?.findFocus()?.takeIf { it.onCheckIsTextEditor() }

    override fun button(hand: Int, button: Int, down: Boolean) { tablets?.controls?.button(hand, button, down) }
    override fun stick(hand: Int, x: Float, y: Float) { tablets?.controls?.stick(hand, x, y) }

    override fun state(code: Int, text: String) {
        when (code) {
            EXITED -> leave()
            READY -> room?.push()
            REPORT -> tablets?.check = QuestCheck(text)
            TRIAL -> tablets?.trialNews(text)
            PLACE -> tablets?.placeNote(text == "moved")
            FAILED -> {
                Log.e("NuvioVR", text)
                room?.keepStop(text)
                android.widget.Toast.makeText(applicationContext, text, android.widget.Toast.LENGTH_LONG).show()
                leave()
            }
        }
    }

    companion object {
        const val WIDTH = 1920
        const val HEIGHT = 1080
        const val DPI = 320
        const val SCREEN = 10
        const val SEATS = 11
        const val HOVER = 0
        const val DOWN = 1
        const val DRAG = 2
        const val UP = 3
        const val LEAVE = 4
        private const val FAILED = -1
        private const val EXITED = 2
        private const val READY = 4
        private const val REPORT = 5
        private const val PLACE = 6
        private const val TRIAL = 7
    }
}
