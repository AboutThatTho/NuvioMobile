package com.nuvio.tv.core.network

import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SharedHttpTest {
    private val server = MockWebServer()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                if (request.path == "/silent") MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE) else MockResponse().setBody("ok")
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun ask(path: String) = Request.Builder().url(server.url(path)).build()

    @Test fun `a second feature uses the connection the first one opened, with its own time limits`() {
        val one = SharedHttp.builder().dns(IPv4FirstDns()).readTimeout(5, TimeUnit.SECONDS).build()
        val two = SharedHttp.builder().dns(IPv4FirstDns()).readTimeout(9, TimeUnit.SECONDS).build()
        one.newCall(ask("/a")).execute().use { it.body!!.string() }
        two.newCall(ask("/b")).execute().use { it.body!!.string() }
        server.takeRequest()
        assertEquals("the second request on the same connection", 1, server.takeRequest().sequenceNumber)
        assertEquals(5_000, one.readTimeoutMillis)
        assertEquals(9_000, two.readTimeoutMillis)
    }

    @Test fun `a service that never answers doesn't hold up another feature`() {
        val stuck = SharedHttp.builder().build()
        val other = SharedHttp.builder().build()
        val answered = CountDownLatch(1)
        fun callback(done: () -> Unit) = object : Callback {
            override fun onFailure(call: Call, e: IOException) = Unit
            override fun onResponse(call: Call, response: Response) = response.close().also { done() }
        }
        repeat(20) { stuck.newCall(ask("/silent")).enqueue(callback {}) }
        other.newCall(ask("/a")).enqueue(callback { answered.countDown() })
        assertTrue(answered.await(3, TimeUnit.SECONDS))
        stuck.dispatcher.cancelAll()
    }
}
