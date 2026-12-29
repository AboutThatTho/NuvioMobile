package com.nuvio.tv.youtube

import io.reactivex.Observable
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * A lookup's place in [LookupLine]. [wanted]: the viewer waits for it, so it goes before the ones made ahead (a highlighted card, the next
 * video). [cancelled]: nobody waits for it any more.
 */
internal class LookupTurn(@Volatile var wanted: Boolean = false, val cancelled: () -> Boolean = { false })

/**
 * One lookup at a time: they all move the engine's shared "current client", and a pile of them starves scrolling. The one the viewer
 * waits for is next, and one made ahead that is running when it comes steps aside, then starts over after it: one that hung held up the
 * video that was opened for its whole time limit.
 */
internal class LookupLine {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val waiting = mutableListOf<LookupTurn>()
    private var busy = false

    /** Runs [lookup] when it's [turn]'s turn. [lookup] calls [check], or waits with [firstUnlessStopped]. */
    fun <T> take(turn: LookupTurn, lookup: () -> T): T {
        while (true) {
            enter(turn)
            try {
                return lookup()
            } catch (ignored: SteppedAside) {
                // Starts over once the one the viewer waits for is done
            } finally {
                lock.withLock {
                    busy = false
                    changed.signalAll()
                }
            }
        }
    }

    /** The viewer now waits for [turn]'s lookup: a card's, started when it was highlighted. */
    fun want(turn: LookupTurn) = lock.withLock {
        turn.wanted = true
        changed.signalAll()
    }

    fun mustStop(turn: LookupTurn): Boolean =
        turn.cancelled() || !turn.wanted && lock.withLock { waiting.any { it.wanted && !it.cancelled() } }

    /** Ends [turn]'s lookup here when nobody waits for it, or while the one the viewer waits for goes first. */
    fun check(turn: LookupTurn) {
        if (turn.cancelled()) throw CancellationException("The lookup is no longer needed")
        if (mustStop(turn)) throw SteppedAside()
    }

    private fun enter(turn: LookupTurn) = lock.withLock {
        waiting += turn
        try {
            while (!turn.cancelled() && (busy || turn !== (waiting.firstOrNull { it.wanted } ?: waiting.first()))) changed.await()
            if (turn.cancelled()) throw CancellationException("The lookup is no longer needed")
            busy = true
        } finally {
            waiting -= turn
            changed.signalAll()
        }
    }

    private class SteppedAside : RuntimeException()
}

/** This answer, or [LookupLine.check]'s error as soon as [turn]'s lookup must stop. A TimeoutException after [limitMs]. */
internal fun <T : Any> Observable<T>.firstUnlessStopped(line: LookupLine, turn: LookupTurn, limitMs: Long): T {
    val stopped = Observable.interval(STOP_CHECK_MS, TimeUnit.MILLISECONDS).filter { line.mustStop(turn) }.map { emptyList<T>() }
    // The time limit comes last: an error after the race is won has nowhere to go, and ends the app
    while (true) {
        map { listOf(it) }.ambWith(stopped).timeout(limitMs, TimeUnit.MILLISECONDS).blockingFirst().firstOrNull()?.let { return it }
        line.check(turn)
    }
}

private const val STOP_CHECK_MS = 100L
