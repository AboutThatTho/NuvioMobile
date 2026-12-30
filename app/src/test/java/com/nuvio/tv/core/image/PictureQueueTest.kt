package com.nuvio.tv.core.image

import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PictureQueueTest {
    @Test
    fun `on a small box a site that doesn't answer leaves room for pictures from others`() {
        val release = CountDownLatch(1)
        val arrived = CountDownLatch(1)
        val client = OkHttpClient.Builder().dispatcher(pictureQueue(lowRam = true)).addInterceptor { chain ->
            if (chain.request().url.host == "dead.invalid") release.await()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body("".toResponseBody()).build()
        }.build()
        fun ask(url: String, done: () -> Unit = {}) = client.newCall(Request.Builder().url(url).build()).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = Unit
            override fun onResponse(call: Call, response: Response) = response.close().also { done() }
        })
        try {
            repeat(40) { ask("https://dead.invalid/logo$it") }
            ask("https://covers.invalid/1") { arrived.countDown() }
            assertTrue("the cover never came", arrived.await(3, TimeUnit.SECONDS))
        } finally {
            release.countDown()
            client.dispatcher.executorService.shutdown()
        }
    }
}
