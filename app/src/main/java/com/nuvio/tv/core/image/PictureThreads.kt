package com.nuvio.tv.core.image

import coil3.ImageLoader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import okhttp3.Dispatcher
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Gives pictures threads of their own. On the threads the whole app shares, work that got stuck there held up every
 * picture, the side menu's built-in icons too, until the app was restarted.
 */
internal fun ImageLoader.Builder.ownPictureThreads(fetches: Int, decodes: Int): ImageLoader.Builder =
    fetcherCoroutineContext(pictureThreads("picture-fetch", fetches))
        .decoderCoroutineContext(pictureThreads("picture-decode", decodes))

private fun pictureThreads(name: String, most: Int): CoroutineDispatcher {
    val count = AtomicInteger()
    return ThreadPoolExecutor(most, most, 30, TimeUnit.SECONDS, LinkedBlockingQueue()) { work ->
        Thread(work, "$name-${count.incrementAndGet()}").apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }.asCoroutineDispatcher()
}

/**
 * How many pictures download at once. A small box takes two from one site, but more in all: with two in all, two
 * channel logos from a site that doesn't answer kept every other picture in the app waiting.
 */
internal fun pictureQueue(lowRam: Boolean): Dispatcher = Dispatcher().apply {
    maxRequests = if (lowRam) 8 else 32
    maxRequestsPerHost = if (lowRam) 2 else 16
}
