package com.nuvio.tv.core.image

import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageResult
import kotlinx.coroutines.delay
import java.io.IOException

/**
 * A second try for a picture that failed for a passing reason. Coil never tries again by itself, so the picture stayed
 * blank for as long as its card was on screen.
 * - No room in memory: the pictures kept in memory are let go first.
 * - No connection, as when the TV has just woken: tried again once it is back, within [WAIT_MS].
 */
internal class PictureRescue(
    private val online: () -> Boolean,
    private val letGoOfPictures: () -> Unit,
    private val report: (String) -> Unit
) : Interceptor {
    @Volatile private var notedAt = 0L

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val result = chain.proceed()
        val error = (result as? ErrorResult)?.throwable ?: return result
        if (error is OutOfMemoryError) {
            note("A picture didn't fit in memory: let go of the pictures kept there and tried again")
            letGoOfPictures()
            return chain.proceed()
        }
        if (!online()) {
            var waited = 0L
            while (!online()) {
                if (waited >= WAIT_MS) return result
                delay(STEP_MS)
                waited += STEP_MS
            }
            return chain.proceed()
        }
        if (error !is IOException && error !is HttpException) note("A picture failed: ${error.javaClass.simpleName}")
        return result
    }

    /** Once every ten minutes: a page of failing pictures would push everything else out of the report. */
    private fun note(text: String) {
        val now = System.nanoTime()
        if (notedAt != 0L && now - notedAt < NOTE_EVERY_NS) return
        notedAt = now
        report(text)
    }

    private companion object {
        const val NOTE_EVERY_NS = 600_000_000_000L
        const val WAIT_MS = 10_000L
        const val STEP_MS = 500L
    }
}

/**
 * The server said there is no such picture (404, 410…), so asking again is no use. No connection, a timeout or a busy
 * server doesn't count.
 */
internal fun pictureIsMissing(error: Throwable): Boolean {
    val code = (error as? HttpException)?.response?.code ?: return false
    return code in 400..499 && code != 408 && code != 429
}
