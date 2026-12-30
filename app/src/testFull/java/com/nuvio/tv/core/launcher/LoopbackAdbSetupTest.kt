package com.nuvio.tv.core.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild

/** What the setup does when the TV drops its debugging connection. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LoopbackAdbSetupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** A TV whose debugging takes every connection and closes it once greeted. Null when port 5555 is taken here. */
    private fun droppingTv(greeted: AtomicInteger): ServerSocket? {
        val server = runCatching { ServerSocket(DebuggingStatus.NETWORK_DEBUGGING_PORT, 5, InetAddress.getByName("127.0.0.1")) }.getOrNull()
        if (server != null) thread(isDaemon = true) {
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                // The check that the port is open connects without saying anything.
                socket.use { if (it.getInputStream().read(ByteArray(24)) > 0) greeted.incrementAndGet() }
            }
        }
        return server
    }

    @Test
    fun `a dropped connection is tried once more, then says what to do`() {
        ShadowBuild.setManufacturer("NVIDIA")
        val greeted = AtomicInteger()
        val tv = droppingTv(greeted)
        assumeNotNull(tv)
        tv!!.use {
            val message = runBlocking { LoopbackAdbSetup(context).run(DeviceAction.CHECK_HOME, null) }.exceptionOrNull()?.message.orEmpty()
            assertEquals(2, greeted.get())
            assertTrue(message, message.startsWith("The TV closed the connection. Turn Network debugging off and on"))
            assertEquals(message, friendlyError(context, IllegalStateException(message)))
        }
    }
}
