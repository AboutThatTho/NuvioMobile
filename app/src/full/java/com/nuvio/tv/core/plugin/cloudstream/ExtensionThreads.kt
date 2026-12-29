package com.nuvio.tv.core.plugin.cloudstream

import android.os.Process
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private const val THREADS = 24

/** Where scraper add-ons (.cs3) run: low priority, and gone again when idle. */
private val extensionThreads by lazy {
    val count = AtomicInteger()
    ThreadPoolExecutor(THREADS, THREADS, 30, TimeUnit.SECONDS, LinkedBlockingQueue()) { work ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            work.run()
        }, "extension-${count.incrementAndGet()}").apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }.asCoroutineDispatcher()
}

/**
 * Runs an add-on's own code on [extensionThreads]. The big add-ons ask dozens of sites at once and wait for each on a
 * thread of its own: on the app's shared threads that stopped pictures, settings and everything else until the last
 * site answered. When the caller gives up, this returns at once and leaves a hanging add-on behind.
 */
internal suspend fun <T> onExtensionThreads(block: suspend () -> T): T {
    val work = CoroutineScope(SupervisorJob() + extensionThreads).async { block() }
    try {
        return work.await()
    } finally {
        work.cancel()
    }
}
