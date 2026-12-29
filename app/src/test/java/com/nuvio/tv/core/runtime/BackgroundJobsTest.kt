package com.nuvio.tv.core.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundJobsTest {
    private val late = mutableListOf<String>()
    private val ran = mutableListOf<String>()

    private fun TestScope.turns(ready: suspend () -> Unit = {}) =
        JobTurns(ready, { name, _ -> late += name }, StandardTestDispatcher(testScheduler))

    private fun TestScope.job(turns: JobTurns, name: String, need: JobNeed, takesMs: Long = 1_000) = launch {
        turns.run(name, need, LIMIT) {
            ran += "$name starts"
            delay(takesMs)
            ran += "$name ends"
        }
    }

    @Test fun `one at a time, the most needed first`() = runTest {
        val turns = turns()
        job(turns, "first", JobNeed.LATER)
        runCurrent()
        job(turns, "upkeep", JobNeed.LATER)
        job(turns, "calendar", JobNeed.SOON)
        advanceTimeBy(10_000)
        assertEquals(listOf("first", "calendar", "upkeep").flatMap { listOf("$it starts", "$it ends") }, ran)
    }

    @Test fun `what someone is about to look at starts at once and the others wait for it`() = runTest {
        val turns = turns()
        job(turns, "upkeep", JobNeed.LATER)
        runCurrent()
        job(turns, "next", JobNeed.SOON)
        job(turns, "continue watching", JobNeed.NOW, takesMs = 5_000)
        runCurrent()
        assertEquals(listOf("upkeep starts", "continue watching starts"), ran)
        assertEquals(listOf("upkeep", "continue watching"), turns.running)
        advanceTimeBy(4_000)
        assertTrue("next starts" !in ran)
        advanceTimeBy(5_000)
        assertEquals("next ends", ran.last())
    }

    @Test fun `a stuck job is named and the others go on`() = runTest {
        val turns = turns()
        val stuck = launch { turns.run("stuck", JobNeed.SOON, LIMIT) { awaitCancellation() } }
        runCurrent()
        job(turns, "next", JobNeed.LATER)
        advanceTimeBy(LIMIT - 1)
        assertTrue(ran.isEmpty())
        advanceTimeBy(5_000)
        assertEquals(listOf("stuck"), late)
        assertEquals(listOf("next starts", "next ends"), ran)
        stuck.cancelAndJoin()
    }

    @Test fun `after a movie the most needed goes first, whoever came first`() = runTest {
        val movieOver = CompletableDeferred<Unit>()
        val turns = turns(ready = { movieOver.await() })
        job(turns, "upkeep", JobNeed.LATER)
        runCurrent()
        job(turns, "calendar", JobNeed.SOON)
        advanceTimeBy(LIMIT * 3)
        assertTrue(ran.isEmpty() && late.isEmpty())
        movieOver.complete(Unit)
        advanceTimeBy(10_000)
        assertEquals(listOf("calendar starts", "calendar ends", "upkeep starts", "upkeep ends"), ran)
    }

    @Test fun `a job that fails or is cancelled gives its turn away, and a job in a job doesn't wait for itself`() = runTest {
        val turns = turns()
        launch { runCatching { turns.run("fails", JobNeed.SOON, LIMIT) { error("no internet") } } }
        val cancelled = job(turns, "cancelled", JobNeed.SOON)
        runCurrent()
        cancelled.cancelAndJoin()
        launch { turns.run("outer", JobNeed.SOON, LIMIT) { turns.run("inner", JobNeed.LATER, LIMIT) { ran += "inner" } } }
        runCurrent()
        assertEquals("inner", ran.last())
    }

    private companion object {
        const val LIMIT = 60_000L
    }
}
