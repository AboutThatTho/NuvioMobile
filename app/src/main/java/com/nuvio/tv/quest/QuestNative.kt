package com.nuvio.tv.quest

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * The door to the headset code (`src/main/cpp/vr`): what the app tells it, and what it calls back. The callbacks come
 * on the drawing thread; all but [nextFrame] and [onTexture] are passed on to the main thread.
 */
object QuestNative {
    private val main = Handler(Looper.getMainLooper())

    /** The screen's picture, filled by Android from the launcher's window. */
    @Volatile var picture: SurfaceTexture? = null
    private val waiting = java.util.concurrent.atomic.AtomicInteger()
    private var quiet = 0
    @Volatile private var attached = false
    var listener: Listener? = null

    interface Listener {
        fun pointer(target: Int, type: Int, x: Float, y: Float)
        fun button(hand: Int, button: Int, down: Boolean)
        fun stick(hand: Int, x: Float, y: Float)
        fun state(code: Int, text: String)
    }

    fun load(): Boolean = runCatching { System.loadLibrary("nuviovr") }.onFailure { Log.e("NuvioVR", "no VR library", it) }.isSuccess

    fun frameArrived() { waiting.incrementAndGet() }

    /** [preview]: a folder to draw into when there is no headset (see `preview` in xr.cpp); null: a headset is needed. */
    @JvmStatic external fun start(activity: Activity, preview: String?)
    @JvmStatic external fun stop()
    @JvmStatic external fun texture(which: Int, layers: Int, size: Int, rgba: ByteArray)
    @JvmStatic external fun seats(data: ByteArray)
    @JvmStatic external fun room(data: ByteArray, seat: Int)
    @JvmStatic external fun seat(index: Int)
    @JvmStatic external fun tablet(index: Int, picture: Bitmap, widthMeters: Float)
    @JvmStatic external fun showTablet(index: Int, on: Boolean)
    @JvmStatic external fun options(size: Int, mode: Int, sides: Int, rumble: Int, autoLights: Boolean, dim: Float, room: Float, warm: Float, sharp: Boolean)
    @JvmStatic external fun playing(on: Boolean, film: Boolean)
    @JvmStatic external fun sleepFade(v: Float)
    @JvmStatic external fun bass(l: Float, r: Float)
    @JvmStatic external fun recenter(lying: Boolean)
    @JvmStatic external fun tick(strong: Int)
    /** Somebody from the party in a seat: [seat] -1 is a spot that isn't one; [pose] -1 lets the seat decide, 1 is on the floor. */
    @JvmStatic external fun guest(slot: Int, on: Boolean, seat: Int, x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, style: Int, pose: Int)
    @JvmStatic external fun guestTag(slot: Int, picture: Bitmap)
    @JvmStatic external fun guestSays(slot: Int, wave: Boolean, seconds: Float)
    @JvmStatic external fun guestBusy(slot: Int, on: Boolean)
    @JvmStatic external fun names(mode: Int)
    /** Starts the 60-second check number [id], or takes it back. Its news comes as state 7. */
    @JvmStatic external fun trial(id: Int, on: Boolean)
    /** The short note below the screen can be pressed: it offers Undo. */
    @JvmStatic external fun noteButton(on: Boolean)
    /** Puts tablets that were moved back in front of the viewer. */
    @JvmStatic external fun tabletsHome()
    @JvmStatic external fun people(data: ByteArray)
    /** Strangers in the other seats: 0 nobody, 1 a few, 2 many. */
    @JvmStatic external fun crowd(amount: Int)
    /** Where the viewer's eyes are, in metres above and behind those of somebody sitting upright. */
    @JvmStatic external fun posture(up: Float, back: Float)
    /** [curve]: 0 as the place has it, 1 flat, 2 gentle, 3 deep; [lift] raises the screen where it hangs freely. */
    @JvmStatic external fun look(contrast: Float, colour: Float, curve: Int, lift: Float)
    @JvmStatic external fun hoverSeat(index: Int)
    /** The gentler way to keep the film smooth (cpp/vr/quality.h); only the original Quest takes it. */
    @JvmStatic external fun steady(on: Boolean)
    /** The [hand] that points (-1: as it is); [panel]: a list is open over the film, so A picks from it; [ticks]: small taps in the hand for every press. */
    @JvmStatic external fun pointing(hand: Int, panel: Boolean, ticks: Boolean)

    @SuppressLint("NewApi") // A Quest is on Android 10 or later
    @JvmStatic fun onTexture(texture: Int, width: Int, height: Int) {
        runCatching { picture?.attachToGLContext(texture); attached = true }.onFailure { Log.e("NuvioVR", "picture", it) }
    }

    /** Called before every frame: true when the launcher drew something new, with how to read it in [matrix]. */
    @JvmStatic fun nextFrame(matrix: FloatArray): Boolean {
        QuestBass.publish()
        if (!attached) return false
        val p = picture ?: return false
        // Every picture has to be collected: Android stops sending them once two are left waiting. Now and then it looks
        // without being told, so a missed call can't freeze the screen either.
        val n = waiting.getAndSet(0)
        if (n == 0 && ++quiet < 20) return false
        quiet = 0
        val before = p.timestamp
        repeat(n.coerceIn(1, 4)) { p.updateTexImage() }
        if (p.timestamp == before) return false
        p.getTransformMatrix(matrix)
        return true
    }

    @JvmStatic fun onPointer(target: Int, type: Int, x: Float, y: Float) { main.post { listener?.pointer(target, type, x, y) } }
    @JvmStatic fun onButton(hand: Int, button: Int, down: Boolean) { main.post { listener?.button(hand, button, down) } }
    @JvmStatic fun onStick(hand: Int, x: Float, y: Float) { main.post { listener?.stick(hand, x, y) } }
    @JvmStatic fun onState(code: Int, text: String) { main.post { listener?.state(code, text) } }
}
