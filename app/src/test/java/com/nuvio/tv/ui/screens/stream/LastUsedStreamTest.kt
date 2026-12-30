package com.nuvio.tv.ui.screens.stream

import com.nuvio.tv.data.local.LastUsedStream
import com.nuvio.tv.data.local.decodeLastUsedStream
import com.nuvio.tv.data.local.encodeLastUsedStream
import com.nuvio.tv.data.local.lastUsedStreamKey
import com.nuvio.tv.data.local.streamUrlFingerprint
import com.nuvio.tv.domain.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class LastUsedStreamTest {
    private fun stream(
        name: String? = "Torrentio 4k",
        description: String? = null,
        url: String? = null,
        infoHash: String? = null,
        fileIdx: Int? = null,
        title: String? = null,
        addonName: String = "Torrentio"
    ) = Stream(
        name = name, title = title, description = description, url = url, ytId = null, infoHash = infoHash,
        fileIdx = fileIdx, externalUrl = null, behaviorHints = null, addonName = addonName, addonLogo = null
    )

    private val used = LastUsedStream(addonName = "Torrentio", name = "Torrentio 4k")

    @Test
    fun `nothing played yet marks nothing`() {
        assertEquals(-1, findLastUsedStreamIndex(listOf(stream()), null))
    }

    @Test
    fun `the same torrent file is marked`() {
        val streams = listOf(
            stream(infoHash = "aaa", fileIdx = 1), stream(infoHash = "bbb", fileIdx = 1), stream(infoHash = "bbb", fileIdx = 2)
        )
        assertEquals(2, findLastUsedStreamIndex(streams, used.copy(infoHash = "BBB", fileIdx = 2)))
    }

    @Test
    fun `the same link is marked among sources with one name`() {
        val streams = listOf(stream(url = "https://a.example/1"), stream(url = "https://a.example/2"))
        assertEquals(
            1, findLastUsedStreamIndex(streams, used.copy(urlFingerprint = streamUrlFingerprint("https://a.example/2")))
        )
    }

    @Test
    fun `a new link for the same release is still marked`() {
        val streams = listOf(
            stream(url = "https://a.example/new1", description = "Release A"),
            stream(url = "https://a.example/new2", description = "Release B")
        )
        val old = used.copy(urlFingerprint = streamUrlFingerprint("https://a.example/old"), description = "Release B")
        assertEquals(1, findLastUsedStreamIndex(streams, old))
    }

    @Test
    fun `sources that can't be told apart are not marked`() {
        val streams = listOf(stream(url = "https://a.example/new1"), stream(url = "https://a.example/new2"))
        assertEquals(-1, findLastUsedStreamIndex(streams, used))
    }

    @Test
    fun `a Usenet release is found by its title`() {
        val streams = listOf(stream(title = "Show.S01E01.A"), stream(title = "Show.S01E01.B"))
        assertEquals(1, findLastUsedStreamIndex(streams, used.copy(title = "Show.S01E01.B")))
    }

    @Test
    fun `it survives being saved and never holds the link`() {
        val full = LastUsedStream(
            addonName = "A", name = "N", description = "D", title = "T", filename = "F", infoHash = "H", fileIdx = 3,
            urlFingerprint = streamUrlFingerprint("https://a.example/?key=secret"), usedAtMs = 5L
        )
        val text = encodeLastUsedStream(full)
        assertEquals(full, decodeLastUsedStream(text))
        assertEquals(used, decodeLastUsedStream(encodeLastUsedStream(used)))
        assertFalse(text.contains("secret"))
        assertNull(decodeLastUsedStream("not json"))
    }

    @Test
    fun `the source page and the player use one key`() {
        assertEquals("series|tt1:1:2", lastUsedStreamKey("Series", "tt1:1:2"))
        assertNull(lastUsedStreamKey(null, "tt1"))
        assertNull(lastUsedStreamKey("movie", ""))
    }
}
