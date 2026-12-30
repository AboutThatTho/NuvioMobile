package com.nuvio.tv.music

import android.util.Log
import java.util.concurrent.Executors

/** Saves Music's big lists off the main thread, one after another. Of several saves under one key only the last is written. */
internal object MusicSaver {
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "music-saver").apply { isDaemon = true } }
    private val waiting = HashMap<String, () -> Unit>()

    fun save(key: String, write: () -> Unit) {
        val planned = synchronized(waiting) { waiting.put(key, write) != null }
        if (planned) return
        thread.execute {
            val latest = synchronized(waiting) { waiting.remove(key) }
            runCatching { latest?.invoke() }.onFailure { Log.w("MusicSaver", "couldn't save", it) }
        }
    }

    /** Waits until everything handed in so far is written. */
    fun finish() {
        thread.submit {}.get()
    }
}
