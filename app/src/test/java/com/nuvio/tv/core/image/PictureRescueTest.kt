package com.nuvio.tv.core.image

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.ColorImage
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.network.HttpException
import coil3.network.NetworkResponse
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.SocketTimeoutException

@OptIn(ExperimentalCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class PictureRescueTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var tries = 0
    private var letGo = 0
    private var onlineChecks = 0
    private val reports = mutableListOf<String>()

    private fun load(offlineChecks: Int, failure: (Int) -> Throwable?) = runBlocking {
        ImageLoader.Builder(context)
            .mainCoroutineContext(Dispatchers.Unconfined)
            .components {
                add(PictureRescue({ ++onlineChecks > offlineChecks }, { letGo++ }, { reports += it }))
                add(Fetcher.Factory<StringBuilder> { _, _, _ ->
                    Fetcher {
                        failure(++tries)?.let { throw it }
                        ImageFetchResult(ColorImage(), false, DataSource.NETWORK)
                    }
                })
            }
            .build()
            .execute(ImageRequest.Builder(context).data(StringBuilder("picture")).build())
    }

    @Test
    fun `out of memory lets go of kept pictures and tries once more`() {
        assertTrue(load(0) { if (it == 1) OutOfMemoryError() else null } is SuccessResult)
        assertEquals(1, letGo)
        assertEquals(1, reports.size)
    }

    @Test
    fun `no connection waits for it to come back`() {
        assertTrue(load(2) { if (it == 1) IOException("offline") else null } is SuccessResult)
        assertEquals(2, tries)
    }

    @Test
    fun `a picture that fails online isn't asked for again`() {
        assertTrue(load(0) { IOException("bad") } is ErrorResult)
        assertEquals(1, tries)
        assertTrue(reports.isEmpty())
    }

    @Test
    fun `only the server saying there is no picture counts as missing`() {
        assertTrue(pictureIsMissing(HttpException(NetworkResponse(code = 404))))
        assertFalse(pictureIsMissing(HttpException(NetworkResponse(code = 504))))
        assertFalse(pictureIsMissing(HttpException(NetworkResponse(code = 429))))
        assertFalse(pictureIsMissing(SocketTimeoutException()))
    }
}
