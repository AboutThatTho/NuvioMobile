package com.nuvio.tv.livetv.player

import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.nuvio.tv.livetv.model.LiveChannel
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.LinkedBlockingQueue

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class ChannelAheadTest {
    private val url = "https://example.invalid/next.ts"

    /** Packet [n] of stream [pid]; [start] with a key picture's first bytes. */
    private fun packet(pid: Int, n: Int, key: Boolean = false) = ByteArray(188) { n.toByte() }.also { p ->
        p[0] = 0x47; p[1] = ((if (key) 0x40 else 0) or (pid shr 8)).toByte(); p[2] = pid.toByte(); p[3] = 0x10
        if (key) { byteArrayOf(0, 0, 1, 0xE0.toByte(), 0, 0, 0x80.toByte(), 0, 0, 0, 0, 1, 0x67).copyInto(p, 4) }
    }

    private val pat = ByteArray(188) { 0xFF.toByte() }.also { p ->
        byteArrayOf(0x47, 0x40, 0, 0x10, 0, 0, 0xB0.toByte(), 13, 0, 1, 0xC1.toByte(), 0, 0, 0, 1, 0xE1.toByte(), 0).copyInto(p)
    }
    private val pmt = packet(0x100, 0).also { it[1] = 0x41 }

    private fun join(vararg parts: ByteArray) = parts.fold(ByteArray(0)) { all, p -> all + p }

    @Test fun `the window starts at the last but one key picture, with the tables in front`() {
        val window = TsAheadWindow(1024 * 1024)
        val old = join(packet(0x101, 1), packet(0x101, 2, key = true), packet(0x101, 3))
        val kept = join(packet(0x101, 4, key = true), packet(0x101, 5), packet(0x101, 6, key = true), packet(0x101, 7))
        val all = join(pat, pmt, old, kept, packet(0x101, 8).copyOf(50))
        assertFalse(window.ready)
        // In pieces that don't match the packets, as they come from the network.
        all.toList().chunked(77).forEach { window.add(it.toByteArray(), it.size) }
        assertTrue(window.ready)
        assertArrayEquals(join(pat, pmt, kept, packet(0x101, 8).copyOf(50)), window.take())
    }

    @Test fun `the window never holds more than it may`() {
        val window = TsAheadWindow(188 * 10)
        window.add(join(pat, pmt, packet(0x101, 1, key = true)), 188 * 3)
        repeat(30) { window.add(packet(0x101, it), 188) }
        assertFalse(window.ready) // Nothing to start from any more: from the next key picture on
        window.add(packet(0x101, 9, key = true), 188)
        assertArrayEquals(join(pat, pmt, packet(0x101, 9, key = true)), window.take())
    }

    /** A connection that gives what is put in [feed]. */
    private class Wire(rest: HttpDataSource = mockk(relaxed = true)) : HttpDataSource by rest {
        val feed = LinkedBlockingQueue<ByteArray>()
        @Volatile var opened = 0
        @Volatile var closed = 0
        override fun open(dataSpec: DataSpec): Long { opened++; return -1 }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = feed.take().let { it.copyInto(buffer, offset); it.size }
        override fun close() { closed++ }
        val factory = mockk<HttpDataSource.Factory> { every { createDataSource() } returns this@Wire }
    }

    private fun until(what: () -> Boolean) { repeat(300) { if (what()) return; Thread.sleep(10) }; fail("Waited too long") }

    @After fun close() { ChannelAhead.letGo(); ChannelAhead.recordingEnded() }

    @Test fun `the player goes on with the connection opened ahead`() {
        val wire = Wire()
        ChannelAhead.open(url, wire.factory)
        val begin = join(pat, pmt, packet(0x101, 1, key = true))
        wire.feed += begin
        // Asking for its next bytes: the first ones are in.
        until { wire.feed.isEmpty() }
        Thread.sleep(200)
        assertTrue(ChannelAhead.tuned(url))
        val network = mockk<HttpDataSource>(relaxed = true)
        val source = ChannelAhead.over(mockk { every { createDataSource() } returns network }).createDataSource()
        source.open(DataSpec(Uri.parse(url)))
        wire.feed += packet(0x101, 2)
        wire.feed += packet(0x101, 3)
        val got = ByteArray(188 * 5)
        var n = 0
        while (n < got.size) n += source.read(got, n, got.size - n)
        assertArrayEquals(join(begin, packet(0x101, 2), packet(0x101, 3)), got)
        source.close()
        verify(exactly = 0) { network.open(any()) }
        assertEquals(1 to 1, wire.opened to wire.closed)
    }

    @Test fun `a stream with no picture yet is waited for, one that fails is not`() {
        val wire = Wire()
        ChannelAhead.open(url, wire.factory)
        assertTrue(ChannelAhead.tuned(url))
        val network = mockk<HttpDataSource>(relaxed = true)
        val source = ChannelAhead.over(mockk { every { createDataSource() } returns network }).createDataSource()
        Thread { Thread.sleep(300); wire.feed += join(pat, pmt, packet(0x101, 1, key = true)) }.start()
        source.open(DataSpec(Uri.parse(url)))
        verify(exactly = 0) { network.open(any()) }
        assertEquals(188, source.read(ByteArray(188), 0, 188))
        source.close()

        val refused = mockk<HttpDataSource>(relaxed = true) { every { open(any()) } answers { Thread.sleep(200); throw java.io.IOException("403") } }
        ChannelAhead.open(url, mockk { every { createDataSource() } returns refused })
        ChannelAhead.tuned(url)
        source.open(DataSpec(Uri.parse(url)))
        verify(exactly = 1) { network.open(any()) }
    }

    @Test fun `another channel or a recording closes what was opened ahead`() = runTest {
        val wire = Wire()
        ChannelAhead.open(url, wire.factory)
        until { wire.opened == 1 }
        assertFalse(ChannelAhead.tuned("https://example.invalid/other.ts"))
        // It closes at the next bytes that come in.
        until { wire.feed += packet(0x101, 1); wire.closed == 1 }
        ChannelAhead.recordingStarts()
        val second = Wire()
        ChannelAhead.open(url, second.factory)
        Thread.sleep(50)
        assertEquals(0, second.opened)
    }

    @Test fun `only streams the plan has free are used`() = runTest {
        val up = LiveChannel("up", "p", "Up", "A", null, null, null, "test", "Test", 1, url)
        val down = up.copy(key = "down")
        suspend fun chosen(free: Int?) = ChannelAhead.choose(listOf(up, down), { true }) { free?.let { ChannelAhead.Room("account", it) } }.map { it.key }
        assertEquals(emptyList<String>(), chosen(null))
        assertEquals(emptyList<String>(), chosen(0))
        assertEquals(listOf("up"), chosen(1))
        assertEquals(listOf("up", "down"), chosen(2))
    }
}
