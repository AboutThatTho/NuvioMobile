package com.nuvio.tv.livetv.record

import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Ends what these recorders still do, before a test takes its stand-ins away: it would fail the next test instead. */
internal fun endRecorders(recorders: List<LiveTvRecorder>) = runBlocking {
    recorders.forEach { recorder ->
        withTimeoutOrNull(10_000L) { recorder.scope.coroutineContext[Job]?.cancelAndJoin() }
    }
}
