package com.nuvio.tv.livetv.data

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundWorkPlaybackTest {
    @org.junit.Before fun remoteStill() = BackgroundWork.noteRemoteInput(-60_000L)

    @After fun leavePlayer() {
        BackgroundWork.updatePlaybackRoute("")
        BackgroundWork.appResumed.value = false
        BackgroundWork.liveHold.value = false
    }

    @Test fun `movie and episode routes hold optional work until the player closes`() = runBlocking {
        BackgroundWork.updatePlaybackRoute("player/movie")
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            BackgroundWork.awaitOnDemandIdle()
        }
        assertTrue(BackgroundWork.onDemandPlaying.value)
        assertTrue(BackgroundWork.nuvioPlaying.value)
        assertFalse(waiting.isCompleted)

        BackgroundWork.updatePlaybackRoute("player/next-episode")
        assertFalse(waiting.isCompleted)
        BackgroundWork.updatePlaybackRoute("detail/show")
        withTimeout(1_000) { waiting.await() }
        assertFalse(BackgroundWork.onDemandPlaying.value)
        assertFalse(BackgroundWork.nuvioPlaying.value)
    }

    @Test fun `multiview keeps its guide work without applying the movie cache policy`() = runBlocking {
        BackgroundWork.updatePlaybackRoute("sports_multiview", activeMultiview = true)
        assertFalse(BackgroundWork.onDemandPlaying.value)
        assertTrue(BackgroundWork.nuvioPlaying.value)
        withTimeout(1_000) { BackgroundWork.awaitOnDemandIdle() }

        BackgroundWork.updatePlaybackRoute("sports_multiview", activeMultiview = false)
        assertFalse(BackgroundWork.nuvioPlaying.value)
    }

    @Test fun `ordinary browsing does not hold optional jobs`() = runBlocking {
        BackgroundWork.updatePlaybackRoute("sports")
        withTimeout(1_000) { BackgroundWork.awaitOnDemandIdle() }
        assertFalse(BackgroundWork.onDemandPlaying.value)
    }

    @Test fun `disposing the playback host clears a previous movie hold`() {
        BackgroundWork.updatePlaybackRoute("player/movie")
        BackgroundWork.updatePlaybackRoute("")
        assertFalse(BackgroundWork.onDemandPlaying.value)
        assertFalse(BackgroundWork.nuvioPlaying.value)
    }

    @Test fun `work held back by a film goes on one job at a time once it closes`(): Unit = runBlocking {
        BackgroundWork.updatePlaybackRoute("player/movie")
        val started = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val jobs = List(3) {
            async(start = CoroutineStart.UNDISPATCHED) { BackgroundWork.awaitIdle(); started += System.nanoTime() / 1_000_000L }
        }
        assertTrue(started.isEmpty())
        val closedAt = System.nanoTime() / 1_000_000L
        BackgroundWork.updatePlaybackRoute("home")
        withTimeout(10_000) { jobs.forEach { it.await() } }
        assertTrue("the page comes first", started.first() - closedAt >= 700)
        started.zipWithNext { one, next -> assertTrue("one at a time", next - one >= 700) }
    }

    @Test fun `a full screen channel holds work back, except in standby and for a few minutes every few hours`() =
        kotlinx.coroutines.test.runTest {
            val fullScreen = kotlinx.coroutines.flow.MutableStateFlow(true)
            BackgroundWork.appResumed.value = true
            val watching = backgroundScope.launch { BackgroundWork.holdWhileWatching(fullScreen) }
            testScheduler.runCurrent()
            assertTrue(BackgroundWork.liveHold.value)

            testScheduler.advanceTimeBy(BackgroundWork.LIVE_HOLD_MS + 1)
            assertFalse(BackgroundWork.liveHold.value)
            testScheduler.advanceTimeBy(BackgroundWork.LIVE_BREAK_MS)
            assertTrue(BackgroundWork.liveHold.value)

            BackgroundWork.appResumed.value = false
            testScheduler.runCurrent()
            assertFalse("standby", BackgroundWork.liveHold.value)
            BackgroundWork.appResumed.value = true
            testScheduler.runCurrent()
            assertTrue(BackgroundWork.liveHold.value)
            fullScreen.value = false
            testScheduler.runCurrent()
            assertFalse(BackgroundWork.liveHold.value)
            watching.cancel()
        }

    @Test fun `background jobs wait for a full screen channel`(): Unit = runBlocking {
        BackgroundWork.liveHold.value = true
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { BackgroundWork.awaitIdle() }
        kotlinx.coroutines.delay(100)
        assertFalse(waiting.isCompleted)
        BackgroundWork.liveHold.value = false
        withTimeout(6_000) { waiting.await() }
    }

    @Test fun `a film opened again keeps the work waiting, and an update you start does not wait`(): Unit = runBlocking {
        BackgroundWork.updatePlaybackRoute("player/movie")
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { BackgroundWork.awaitIdle() }
        BackgroundWork.updatePlaybackRoute("home")
        kotlinx.coroutines.delay(100)
        BackgroundWork.updatePlaybackRoute("player/next")
        kotlinx.coroutines.delay(1_200)
        assertFalse(waiting.isCompleted)
        withTimeout(400) { BackgroundWork.awaitTurnAfterPlayer(kotlinx.coroutines.flow.MutableStateFlow(true)) }
        BackgroundWork.updatePlaybackRoute("home")
        withTimeout(5_000) { waiting.await() }
    }

    @Test fun `an interrupted browsing read unwinds before waiting and retries the complete result`() = runBlocking {
        var attempts = 0
        var open = false
        val reading = async(start = CoroutineStart.UNDISPATCHED) {
            BackgroundWork.browsingRead { checkpoint ->
                attempts++
                open = true
                try {
                    if (attempts == 1) BackgroundWork.updatePlaybackRoute("player/movie")
                    checkpoint()
                    listOf("channel-a", "channel-b")
                } finally {
                    open = false
                }
            }
        }
        assertFalse(open)
        assertFalse(reading.isCompleted)
        org.junit.Assert.assertEquals(1, attempts)

        BackgroundWork.updatePlaybackRoute("sports")
        org.junit.Assert.assertEquals(listOf("channel-a", "channel-b"), withTimeout(1_000) { reading.await() })
        org.junit.Assert.assertEquals(2, attempts)
    }

    @Test fun `cancelling a deferred browsing read does not restart it later`() = runBlocking {
        BackgroundWork.updatePlaybackRoute("player/movie")
        var attempted = false
        val reading = async(start = CoroutineStart.UNDISPATCHED) {
            BackgroundWork.browsingRead { attempted = true }
        }
        reading.cancelAndJoin()
        BackgroundWork.updatePlaybackRoute("sports")
        assertTrue(reading.isCancelled)
        assertFalse(attempted)
    }

    @Test fun `artwork prefetch yields to playback and releases its slot on cancellation`() = runBlocking {
        BackgroundWork.updatePlaybackRoute("player/movie")
        var loaded = false
        BackgroundWork.prefetchArtworkWhenIdle { loaded = true }
        assertFalse(loaded)

        BackgroundWork.updatePlaybackRoute("home")
        val active = async(start = CoroutineStart.UNDISPATCHED) {
            BackgroundWork.prefetchArtworkWhenIdle { awaitCancellation() }
        }
        try {
            BackgroundWork.prefetchArtworkWhenIdle { loaded = true }
            assertFalse(loaded)
        } finally {
            active.cancelAndJoin()
        }
        BackgroundWork.prefetchArtworkWhenIdle { loaded = true }
        assertTrue(loaded)
    }
}
