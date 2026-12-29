package com.nuvio.tv.mobile

import android.content.Context
import android.util.Base64
import android.view.KeyEvent
import androidx.annotation.VisibleForTesting
import com.nuvio.tv.core.tvlink.KeyPhase
import com.nuvio.tv.core.tvlink.TvKey
import com.nuvio.tv.core.tvlink.deviceName
import java.io.Closeable
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Whether the phone can press buttons in another app that is open on the TV. */
internal enum class BoxControl {
    /** It can't: Nuvio is open, or the TV has no such remote (Fire TV). */
    NONE,
    /** It could, once the code is typed. */
    OFFERED,
    /** The TV is being asked to show its code. */
    ASKING,
    /** The TV shows its code, to be typed here. */
    CODE,
    WRONG_CODE,
    READY,
}

/**
 * The remote for the apps that aren't Nuvio: while one is in front on the connected TV, presses go to the TV's own remote
 * ([BoxRemote]) instead of Nuvio. Its code is asked for once per TV, when the person first wants it.
 */
internal object PhoneBoxLink {
    private const val PREFS = "phone_tv_link"
    private const val PAIRED = "box_paired"

    private val _control = MutableStateFlow(BoxControl.NONE)
    val control: StateFlow<BoxControl> = _control.asStateFlow()

    private lateinit var context: Context
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) } // sync-check: ok: each TV lets in this very phone
    private val sender by lazy { Executors.newSingleThreadExecutor() }
    private var following: Job? = null
    private var pairing: Job? = null
    private var remote: BoxRemote? = null
    private val wanted = Channel<Unit>(Channel.CONFLATED)
    private val codes = Channel<String>(Channel.CONFLATED)
    private var down: TvKey? = null
    private var held: TvKey? = null

    fun follow(appContext: Context, scope: CoroutineScope) {
        if (following != null) return
        context = appContext
        following = scope.launch {
            PhoneTvLink.state.map { s -> s.tv?.takeIf { s.connected && s.now.awake && !s.now.inFront } }.distinctUntilChanged { a, b -> a?.id == b?.id && a?.address == b?.address }
                .collectLatest { tv ->
                    _control.value = BoxControl.NONE
                    if (tv != null) try { reach(tv) } finally { _control.value = BoxControl.NONE }
                }
        }
    }

    /** The person wants to control the app that is open: the TV shows its code. */
    fun start() { wanted.trySend(Unit) }

    /** What the TV shows, typed here. */
    fun code(typed: String) { codes.trySend(typed) }

    /** Not now after all. */
    fun cancel() { pairing?.cancel() }

    @VisibleForTesting
    fun pretend(control: BoxControl) { _control.value = control }

    private suspend fun reach(tv: NearbyTv) {
        var refused = 0
        while (true) {
            if (tv.id !in paired()) {
                if (!answers(tv)) return
                _control.value = BoxControl.OFFERED
                wanted.tryReceive()
                wanted.receive()
                _control.value = BoxControl.ASKING
                if (!pair(tv)) continue
                paired(tv, true)
                refused = 0
            }
            val key = key()
            var ready = false
            blocking({ key.connect(InetSocketAddress(tv.address, BoxRemote.PORT)).let(::BoxRemote) }) { box ->
                try {
                    box.listen { ready = true; remote = box; _control.value = BoxControl.READY }
                } finally { if (remote === box) remote = null }
            }
            _control.value = BoxControl.NONE
            // A TV that forgot this phone hangs up before it is ready. Once can be the Wi-Fi.
            if (ready) refused = 0 else if (answers(tv) && ++refused >= 3) paired(tv, false)
            delay(1_000L)
        }
    }

    private suspend fun pair(tv: NearbyTv): Boolean = coroutineScope {
        val key = key()
        val work = async {
            val box = blocking({ key.connect(InetSocketAddress(tv.address, BoxPairing.PORT)).let { BoxPairing(it, key.certificate.publicKey) } }, keep = true) { it.apply { ask(deviceName(context)) } } ?: return@async false
            box.use {
                codes.tryReceive()
                _control.value = BoxControl.CODE
                val yes = async { blocking({ box }) { it.waitForYes(); true } ?: false }
                while (true) {
                    val typed = select<String?> {
                        yes.onAwait { null }
                        codes.onReceive { it }
                    } ?: break
                    if (!withContext(Dispatchers.IO) { runCatching { box.answer(typed) }.getOrDefault(false) }) _control.value = BoxControl.WRONG_CODE
                }
                yes.await()
            }
        }
        pairing = work
        work.join()
        pairing = null
        !work.isCancelled && work.await()
    }

    /** [what] with the connection [open] makes, off this thread; null when it broke. Stopped halfway, the connection is closed, which ends the wait. */
    private suspend fun <C : Closeable, T : Any> blocking(open: () -> C, keep: Boolean = false, what: (C) -> T?): T? = suspendCancellableCoroutine { done ->
        Thread({
            val result = runCatching {
                val line = open()
                done.invokeOnCancellation { Thread { runCatching { line.close() } }.start() }
                var kept = false
                try { what(line).also { kept = keep && it != null && done.isActive } } finally { if (!kept) runCatching { line.close() } }
            }.getOrNull()
            if (done.isActive) done.resume(result)
        }, "tv-box").start()
    }

    private suspend fun answers(tv: NearbyTv) = withContext(Dispatchers.IO) {
        runCatching { Socket().use { it.connect(InetSocketAddress(tv.address, BoxRemote.PORT), 2_000) } }.isSuccess
    }

    private fun paired(): Set<String> = prefs.getStringSet(PAIRED, null).orEmpty()
    private fun paired(tv: NearbyTv, yes: Boolean) = prefs.edit().putStringSet(PAIRED, if (yes) paired() + tv.id else paired() - tv.id).apply()

    private suspend fun key(): BoxKey = withContext(Dispatchers.IO) {
        fun saved(name: String) = prefs.getString(name, null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        runCatching { BoxKey.read(saved("box_certificate")!!, saved("box_key")!!) }.getOrNull() ?: BoxKey.make().also {
            prefs.edit().putString("box_certificate", Base64.encodeToString(it.certificate.encoded, Base64.NO_WRAP)).putString("box_key", Base64.encodeToString(it.key.encoded, Base64.NO_WRAP)).apply()
        }
    }

    /** Takes a press for the app that is in front. False when it is Nuvio's to handle: Home always is, as the way back. */
    fun press(key: TvKey, phase: KeyPhase): Boolean {
        val box = remote ?: return false
        val code = when (key) {
            TvKey.UP -> KeyEvent.KEYCODE_DPAD_UP
            TvKey.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            TvKey.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
            TvKey.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            TvKey.SELECT -> KeyEvent.KEYCODE_DPAD_CENTER
            TvKey.BACK -> KeyEvent.KEYCODE_BACK
            TvKey.HOME -> return false
        }
        // A press that began in Nuvio and opened the app ends in Nuvio.
        if (phase == KeyPhase.DOWN) down = key else if (down != key) return false
        how(key, phase)?.let { press -> sender.execute { runCatching { box.press(code, press) }.onFailure { box.close() } } }
        return true
    }

    /** Arrows move at once and go on while held; OK and Back wait to see whether they are held, which apps answer differently. */
    @VisibleForTesting
    fun how(key: TvKey, phase: KeyPhase): BoxRemote.Press? {
        if (key != TvKey.SELECT && key != TvKey.BACK) return BoxRemote.Press.SHORT.takeIf { phase == KeyPhase.DOWN || phase == KeyPhase.REPEAT }
        return when (phase) {
            KeyPhase.DOWN -> { held = null; null }
            KeyPhase.REPEAT -> if (held == key) null else { held = key; BoxRemote.Press.HOLD }
            KeyPhase.UP -> if (held == key) { held = null; BoxRemote.Press.LET_GO } else BoxRemote.Press.SHORT
            KeyPhase.CANCEL -> if (held == key) { held = null; BoxRemote.Press.LET_GO } else null
        }
    }
}
