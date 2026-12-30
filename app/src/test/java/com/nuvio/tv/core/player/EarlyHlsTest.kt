package com.nuvio.tv.core.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EarlyHlsTest {
    private val site = "https://cdn.example/film/"
    private val opened = ArrayList<String>()
    private val files = HashMap<String, ByteArray>()

    private inner class Server : DataSource {
        private var body = ByteArray(0)
        private var at = 0
        private var end = 0
        private var from: Uri? = null
        override fun open(dataSpec: DataSpec): Long {
            from = dataSpec.uri
            val name = dataSpec.uri.toString().removePrefix(site)
            opened += name
            body = files[name] ?: throw IOException("no $name")
            at = dataSpec.position.toInt()
            end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) body.size else at + dataSpec.length.toInt()
            return (end - at).toLong()
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (at >= end) return C.RESULT_END_OF_INPUT
            val n = minOf(length, end - at, 3_001)
            body.copyInto(buffer, offset, at, at + n)
            at += n
            return n
        }
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun getUri(): Uri? = from
        override fun close() = Unit
    }

    private fun piece(seed: Int, size: Int = 50_000) = ByteArray(size) { (it * 7 + seed).toByte() }

    private fun list(name: String, count: Int = 10, ended: Boolean = true) = buildString {
        append("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:0\n")
        repeat(count) { append("#EXTINF:4.0,\n$name$it.ts\n") }
        if (ended) append("#EXT-X-ENDLIST\n")
    }.toByteArray()

    private fun film() {
        files["master.m3u8"] = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1000000,RESOLUTION=640x360,CODECS="avc1.64001f,mp4a.40.2"
            low.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=6000000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2"
            high.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=16000000,RESOLUTION=3840x2160,CODECS="avc1.640033,mp4a.40.2"
            uhd.m3u8
        """.trimIndent().toByteArray()
        for (name in listOf("low", "high", "uhd")) {
            files["$name.m3u8"] = list(name)
            repeat(10) { files["$name$it.ts"] = piece(it) }
        }
    }

    private fun read(startMs: Long, ms: Long = 5_000, lines: Int = 1080, room: Long = 1L shl 20): Pair<EarlyHlsBytes, Long> {
        val bytes = EarlyHlsBytes(room)
        return bytes to EarlyHlsReader({ Server() }, bytes).read(site + "master.m3u8", startMs, ms, lines)
    }

    private fun DataSource.all(name: String): ByteArray {
        open(DataSpec(Uri.parse(site + name)))
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(9_999)
        while (true) {
            val n = read(buffer, 0, buffer.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buffer, 0, n)
        }
        close()
        return out.toByteArray()
    }

    @Test
    fun thePlayerFindsItsPlaylistsAndFirstPiecesInMemory() {
        film()
        val (bytes, loaded) = read(startMs = 0)
        assertEquals(8_000L, loaded)
        assertEquals(listOf("master.m3u8", "low.m3u8", "high.m3u8", "high0.ts", "high1.ts"), opened)
        opened.clear()
        val player = EarlyHlsSource(Server(), bytes)
        for (name in listOf("master.m3u8", "low.m3u8", "high.m3u8", "high0.ts", "high1.ts")) assertArrayEquals(files[name], player.all(name))
        assertTrue(opened.isEmpty())
        assertArrayEquals(files["high2.ts"], player.all("high2.ts"))
        assertEquals(listOf("high2.ts"), opened)
    }

    @Test
    fun itStartsWhereYouLeftOff() {
        film()
        // Halfway the third piece: two seconds of it count, so one more is needed.
        val (_, loaded) = read(startMs = 10_000)
        assertEquals(listOf("high2.ts", "high3.ts"), opened.filter { it.endsWith(".ts") })
        assertEquals(6_000L, loaded)
    }

    @Test
    fun theSharpestPictureThisDeviceShowsIsChosen() {
        film()
        read(startMs = 0, lines = 2160)
        assertTrue("uhd0.ts" in opened)
        assertFalse("high0.ts" in opened)
    }

    @Test
    fun soundOfItsOwnComesAlong() {
        film()
        files["master.m3u8"] = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="German",LANGUAGE="de",URI="de.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=6000000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2",AUDIO="a"
            high.m3u8
        """.trimIndent().toByteArray()
        files["en.m3u8"] = list("en")
        repeat(10) { files["en$it.ts"] = piece(it, 5_000) }
        read(startMs = 0)
        assertEquals(listOf("en0.ts", "en1.ts", "high0.ts", "high1.ts"), opened.filter { it.endsWith(".ts") })
    }

    @Test
    fun keysAndHeadersOfThePiecesAreReadOnce() {
        files["master.m3u8"] = ("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-TARGETDURATION:4\n#EXT-X-KEY:METHOD=AES-128,URI=\"key\",IV=0x1\n" +
            "#EXT-X-MAP:URI=\"all.mp4\",BYTERANGE=\"1000@0\"\n#EXTINF:4,\n#EXT-X-BYTERANGE:20000@1000\nall.mp4\n" +
            "#EXTINF:4,\n#EXT-X-BYTERANGE:20000@21000\nall.mp4\n#EXT-X-ENDLIST\n").toByteArray()
        files["key"] = ByteArray(16) { 5 }
        files["all.mp4"] = piece(1, 60_000)
        val (bytes, loaded) = read(startMs = 0)
        assertEquals(8_000L, loaded)
        assertEquals(listOf("master.m3u8", "key", "all.mp4", "all.mp4", "all.mp4"), opened)
        opened.clear()
        val player = EarlyHlsSource(Server(), bytes)
        player.open(DataSpec(Uri.parse(site + "all.mp4"), 21_000, 20_000))
        val got = ByteArray(20_000)
        var n = 0
        while (n < got.size) n += player.read(got, n, got.size - n)
        assertArrayEquals(files.getValue("all.mp4").copyOfRange(21_000, 41_000), got)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun aLiveStreamIsLeftAlone() {
        files["master.m3u8"] = list("live", ended = false)
        val (bytes, loaded) = read(startMs = 0)
        assertEquals(0L, loaded)
        assertEquals(listOf("master.m3u8"), opened)
        // The player asks for the list again and again, and gets the new one each time.
        val player = EarlyHlsSource(Server(), bytes)
        for (count in 11..12) {
            files["master.m3u8"] = list("live", count, ended = false)
            assertArrayEquals(files["master.m3u8"], player.all("master.m3u8"))
        }
    }

    @Test
    fun itStaysWithinItsRoomAndThePlayerGoesOnFromThere() {
        film()
        val (bytes, _) = read(startMs = 0, room = 60_000)
        assertTrue(bytes.size() <= 60_000)
        assertFalse("high2.ts" in opened)
        val player = EarlyHlsSource(Server(), bytes)
        assertArrayEquals(files["high0.ts"], player.all("high0.ts"))
        assertArrayEquals(files["high1.ts"], player.all("high1.ts"))
    }

    @Test
    fun aMissingPieceDoesNotLoseTheRest() {
        film()
        files.remove("high1.ts")
        val (bytes, loaded) = read(startMs = 0)
        assertEquals(4_000L, loaded)
        assertNull(bytes.of(site + "high1.ts")?.at(0))
    }

    @Test
    fun onlyPlaylistsOnTheInternet() {
        assertTrue(EarlyVideo.isHls("https://tv.example/film/index.m3u8?x=1", null))
        assertFalse(EarlyVideo.isHls("https://tv.example/film.mkv", null))
        assertFalse(EarlyVideo.isHls("http://127.0.0.1:8090/index.m3u8", null))
    }
}
