package com.nuvio.tv.core.runtime

import com.nuvio.tv.core.diagnostics.AppHealthWatch
import com.nuvio.tv.livetv.data.BackgroundWork
import com.nuvio.tv.livetv.model.LiveTvLoadReport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** How soon someone is likely to need what a background job brings. */
enum class JobNeed {
    /** They are about to look at it (Continue Watching on coming back). Never waits for a job; the others wait for it. */
    NOW,
    /** The next pages they may open. */
    SOON,
    /** Upkeep nobody would miss today. */
    LATER,
}

/**
 * The launcher's background jobs, one at a time and the most needed first, so they never pile up on a slow box.
 *
 * A job starts when no movie plays, no other app is in front, no heavy guide or Sports work runs and the remote is
 * still. One that goes past its time limit isn't stopped, but the others stop waiting for it and the report names it.
 * Never for work someone is waiting on, recordings or reminders: those run straight away, outside this.
 */
object BackgroundJobs {
    private val turns = JobTurns(
        ready = {
            BackgroundWork.awaitIdle()
            BackgroundWork.awaitNoHeavy()
            BackgroundWork.awaitTurnAfterPlayer()
        },
        overdue = ::reportOverdue,
    )

    /** Names a job that takes too long in the report, with what the shared threads are doing. */
    internal fun reportOverdue(name: String, minutes: Long) = LiveTvLoadReport.add("Background job \"$name\" still going after " +
        "$minutes min, the others go on. Threads: ${AppHealthWatch.busiestPlaces(Thread.getAllStackTraces())}")

    /** A job is running. */
    val busy: Boolean get() = turns.busy

    /** The names of the jobs running now, for the report. */
    internal val running: List<String> get() = turns.running

    /** Runs [block] in its turn. A job inside another job is part of it. */
    suspend fun <T> run(name: String, need: JobNeed, limitMs: Long = 3 * 60_000L, block: suspend () -> T): T =
        turns.run(name, need, limitMs, block)
}

/** The turns behind [BackgroundJobs]. [ready] waits for a good moment to start. */
internal class JobTurns(
    private val ready: suspend () -> Unit,
    private val overdue: (name: String, minutes: Long) -> Unit,
    timerThreads: CoroutineDispatcher = Dispatchers.Default,
) {
    private class Job(val name: String, val need: JobNeed) {
        @Volatile var go = CompletableDeferred<Unit>()
    }

    private class InJob(val owner: JobTurns, val outer: InJob?) : AbstractCoroutineContextElement(InJob) {
        companion object Key : CoroutineContext.Key<InJob>
        fun inside(turns: JobTurns): Boolean = owner === turns || outer?.inside(turns) == true
    }

    private val timers = CoroutineScope(SupervisorJob() + timerThreads)
    private val waiting = ArrayList<Job>()
    private val ahead = HashSet<Job>()
    private var current: Job? = null

    val busy: Boolean get() = synchronized(this) { current != null || ahead.isNotEmpty() }

    val running: List<String> get() = synchronized(this) { (listOfNotNull(current) + ahead).map { it.name } }

    suspend fun <T> run(name: String, need: JobNeed, limitMs: Long, block: suspend () -> T): T {
        val outer = currentCoroutineContext()[InJob]
        if (outer?.inside(this) == true) return block()
        val job = Job(name, need)
        try {
            if (need == JobNeed.NOW) synchronized(this) { ahead += job } else takeTurn(job)
            val timer = timers.launch {
                delay(limitMs)
                // A job that paused for a movie isn't stuck: its time starts again afterwards.
                val pausedFrom = System.nanoTime()
                BackgroundWork.awaitIdle()
                if (System.nanoTime() - pausedFrom > PAUSED_NS) delay(limitMs)
                overdue(name, limitMs / 60_000L)
                done(job)
            }
            try {
                return withContext(InJob(this, outer)) { block() }
            } finally {
                timer.cancel()
            }
        } finally {
            done(job)
        }
    }

    private suspend fun takeTurn(job: Job) {
        while (true) {
            synchronized(this) { waiting += job; next() }
            job.go.await()
            ready()
            // Something more needed may have come while this one waited for a movie to end.
            synchronized(this) {
                if (ahead.isEmpty() && waiting.none { it.need < job.need }) return
                current = null
                job.go = CompletableDeferred()
            }
        }
    }

    private fun done(job: Job) = synchronized(this) {
        waiting -= job
        ahead -= job
        if (current === job) current = null
        next()
    }

    /** Call it holding the lock. */
    private fun next() {
        if (current != null || ahead.isNotEmpty()) return
        val job = waiting.minByOrNull { it.need } ?: return // The first to come, among equals
        waiting -= job
        current = job
        job.go.complete(Unit)
    }

    private companion object {
        const val PAUSED_NS = 1_000_000_000L
    }
}
