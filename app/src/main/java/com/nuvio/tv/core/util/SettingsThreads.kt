package com.nuvio.tv.core.util

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Threads kept apart for reading and saving settings. On the threads the whole app shares, work that got stuck there
 * held up every setting too, and with them opening a page or starting a video.
 */
internal val settingsThreads: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(4)
