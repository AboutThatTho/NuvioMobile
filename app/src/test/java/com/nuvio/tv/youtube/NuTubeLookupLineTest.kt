package com.nuvio.tv.youtube

import io.reactivex.Observable
import java.util.concurrent.CancellationException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whose lookup goes first, and when one ends early. */
class NuTubeLookupLineTest {
    private val line = LookupLine()
    private val done = CopyOnWriteArrayList<String>()
    private val hung = Observable.never<String>()

    private fun Thread.finished() {
        join(10_000)
        assertTrue("still running", !isAlive)
    }

    @Test fun `a hung lookup made ahead steps aside for the opened video, then starts over`() {
        val started = CountDownLatch(1)
        var tries = 0
        val ahead = LookupTurn()
        val background = thread {
            line.take(ahead) {
                started.countDown()
                val answer = if (tries++ == 0) hung else Observable.just("ahead")
                done += answer.firstUnlessStopped(line, ahead, limitMs = 60_000)
            }
        }
        started.await(5, TimeUnit.SECONDS)

        line.take(LookupTurn(wanted = true)) { done += "opened" }
        background.finished()

        assertEquals(listOf("opened", "ahead"), done.toList())
        assertEquals(2, tries)
    }

    @Test fun `the opened video goes before lookups that came earlier`() {
        val running = CountDownLatch(1)
        val release = CountDownLatch(1)
        val first = thread { line.take(LookupTurn(wanted = true)) { running.countDown(); release.await(5, TimeUnit.SECONDS) } }
        running.await(5, TimeUnit.SECONDS)
        val ahead = thread { line.take(LookupTurn()) { done += "ahead" } }.also { it.untilWaiting() }
        val opened = thread { line.take(LookupTurn(wanted = true)) { done += "opened" } }.also { it.untilWaiting() }
        release.countDown()
        listOf(first, ahead, opened).forEach { it.finished() }

        assertEquals(listOf("opened", "ahead"), done.toList())
    }

    @Test fun `a card's lookup that is opened goes on`() {
        val turn = LookupTurn()
        val running = CountDownLatch(1)
        val opened = thread {
            line.take(turn) {
                running.countDown()
                done += Observable.just("opened").delay(500, TimeUnit.MILLISECONDS).firstUnlessStopped(line, turn, limitMs = 60_000)
            }
        }
        running.await(5, TimeUnit.SECONDS)
        line.want(turn)
        line.take(LookupTurn(wanted = true)) { done += "other" }
        opened.finished()

        assertEquals(listOf("opened", "other"), done.toList())
    }

    @Test fun `a lookup nobody waits for ends at once`() {
        val nobodyWaits = AtomicBoolean(false)
        val turn = LookupTurn(wanted = true) { nobodyWaits.get() }
        val running = CountDownLatch(1)
        val abandoned = thread {
            runCatching { line.take(turn) { running.countDown(); hung.firstUnlessStopped(line, turn, limitMs = 60_000) } }
                .onFailure { if (it is CancellationException) done += "ended" }
        }
        running.await(5, TimeUnit.SECONDS)
        nobodyWaits.set(true)
        abandoned.finished()

        line.take(LookupTurn()) { done += "next" }
        assertEquals(listOf("ended", "next"), done.toList())
    }

    @Test fun `a hung lookup the viewer waits for ends at its time limit`() {
        val turn = LookupTurn(wanted = true)
        val error = runCatching { line.take(turn) { hung.firstUnlessStopped(line, turn, limitMs = 200) } }.exceptionOrNull()
        assertTrue("$error", error?.cause is TimeoutException)
    }

    private fun Thread.untilWaiting() {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (state != Thread.State.WAITING && System.nanoTime() < end) Thread.sleep(5)
    }
}
