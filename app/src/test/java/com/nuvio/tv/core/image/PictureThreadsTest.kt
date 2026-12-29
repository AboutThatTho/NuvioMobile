package com.nuvio.tv.core.image

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.svg.SvgDecoder
import com.nuvio.tv.R
import com.nuvio.tv.core.diagnostics.SharedThreads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class PictureThreadsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun loader(own: Boolean) = ImageLoader.Builder(context)
        .components { add(SvgDecoder.Factory()) }
        .mainCoroutineContext(Dispatchers.Unconfined)
        .apply { if (own) ownPictureThreads(fetches = 6, decodes = 2) }
        .build()

    /** The side menu's Search icon, which is built into the app. Asked for from outside, since a stuck request can't even be cancelled. */
    private suspend fun icon(own: Boolean): ImageResult? {
        val request = CoroutineScope(Dispatchers.Unconfined).async {
            loader(own).execute(ImageRequest.Builder(context).data(R.raw.sidebar_search).size(48).build())
        }
        return withTimeoutOrNull(3_000) { request.await() }
    }

    @Test
    fun `stuck work elsewhere holds up every picture on the shared threads, not on their own`() = runBlocking {
        assertTrue("nothing stuck", icon(own = false) is SuccessResult)
        val watch = SharedThreads("background", Dispatchers.IO)
        assertFalse(watch.stuckSinceLastCheck())
        Thread.sleep(200)
        assertFalse(watch.stuckSinceLastCheck())
        val release = CountDownLatch(1)
        repeat(64) { CoroutineScope(Dispatchers.IO).launch { release.await() } }
        Thread.sleep(500)
        try {
            assertNull("shared threads: the icon never comes", icon(own = false))
            assertTrue("own threads: it does", icon(own = true) is SuccessResult)
            watch.stuckSinceLastCheck()
            assertTrue("and the report hears of it", watch.stuckSinceLastCheck())
        } finally {
            release.countDown()
        }
    }
}
