package com.nuvio.tv.core.diagnostics

import android.os.Debug
import com.nuvio.tv.livetv.model.LiveTvLoadReport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

/**
 * Writes two slow troubles into the report people send us: memory that keeps growing (a line every three hours), and the
 * app's shared threads all being stuck, with what they are stuck on. It has a thread of its own, or it would be stuck too.
 */
internal object AppHealthWatch {
    private const val CHECK_MS = 60_000L
    private const val MEMORY_EVERY = 180 // checks
    private const val STUCK_EVERY = 30 // checks

    fun start() {
        thread(name = "app-health", isDaemon = true, priority = Thread.MIN_PRIORITY) {
            val pools = listOf(SharedThreads("background", Dispatchers.IO), SharedThreads("processing", Dispatchers.Default))
            var check = 0
            var reportedAt = -STUCK_EVERY
            while (true) {
                if (check % MEMORY_EVERY == 0) LiveTvLoadReport.add(memoryLine())
                val stuck = pools.filter { it.stuckSinceLastCheck() }
                if (stuck.isNotEmpty() && check - reportedAt >= STUCK_EVERY) {
                    reportedAt = check
                    LiveTvLoadReport.add("All ${stuck.joinToString(" and ") { it.name }} threads are busy: ${busiestPlaces(Thread.getAllStackTraces())}")
                }
                check++
                Thread.sleep(CHECK_MS)
            }
        }
    }

    private fun memoryLine(): String {
        val app = Runtime.getRuntime()
        return "Memory: app ${(app.totalMemory() - app.freeMemory()) shr 20} of ${app.maxMemory() shr 20} MB, " +
            "pictures and video ${Debug.getNativeHeapAllocatedSize() shr 20} MB, ${Thread.activeCount()} threads"
    }

    /** Where the shared threads are, most common first: our own code where there is any, else the call they are in. */
    internal fun busiestPlaces(threads: Map<Thread, Array<StackTraceElement>>): String = threads.entries
        .filter { (thread, stack) -> thread.name.startsWith("DefaultDispatcher") && stack.none { it.methodName == "tryPark" || it.methodName == "park" && it.className.contains("CoroutineScheduler") } }
        .mapNotNull { (_, stack) -> stack.firstOrNull { it.className.startsWith("com.nuvio.") } ?: stack.firstOrNull() }
        .groupingBy { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
        .eachCount().entries.sortedByDescending { it.value }.take(4)
        .joinToString { "${it.value}× ${it.key}" }
}

/** Hands the shared threads a tiny job at each check, and sees at the next one whether any thread got to it. */
internal class SharedThreads(val name: String, threads: CoroutineDispatcher) {
    private val scope = CoroutineScope(SupervisorJob() + threads)
    @Volatile private var answered = true

    fun stuckSinceLastCheck(): Boolean {
        if (!answered) return true
        answered = false
        scope.launch { answered = true }
        return false
    }
}
