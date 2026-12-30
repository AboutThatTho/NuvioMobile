package com.nuvio.tv.youtube

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.test.core.app.ApplicationProvider
import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.mediaserviceinterfaces.data.MediaSubtitle
import com.nuvio.sabr.SabrMediaSource
import com.nuvio.sabr.manifest.SabrManifestParser
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Videos YouTube streams by SABR: what is played by it, and what isn't. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class NuTubeSabrTest {
    private val http = DefaultDataSource.Factory(ApplicationProvider.getApplicationContext())
    private val captions = mockk<MediaSource>(relaxed = true)

    @Before fun reset() { NuTubeSabr.resetForTest(); NuTubeStreamRefresh.resetForTest() }
    @After fun cleanUp() = reset()

    private fun format(itag: String, mime: String, lang: String? = null, bitrate: Int = 128_000): MediaFormat = mockk(relaxed = true) {
        every { iTag } returns itag
        every { mimeType } returns mime
        every { language } returns lang
        every { this@mockk.bitrate } returns bitrate.toString()
        every { approxDurationMs } returns 60_000
        every { isDrc } returns false
        every { isVb } returns false
        every { globalSegmentList } returns null
        every { segmentUrlList } returns null
        every { url } returns null
    }

    private fun info(live: Boolean = false, subtitles: List<MediaSubtitle>? = null, vararg formats: MediaFormat): MediaItemFormatInfo =
        mockk(relaxed = true) {
            every { videoId } returns "abc"
            every { isLive } returns live
            every { isUnplayable } returns false
            every { lengthSeconds } returns "60"
            every { serverAbrStreamingUrl } returns "https://rr1---sn-x.googlevideo.com/videoplayback?expire=1"
            every { videoPlaybackUstreamerConfig } returns "AAAA"
            every { poToken } returns null
            every { adaptiveFormats } returns formats.toList()
            every { this@mockk.subtitles } returns subtitles
            every { clientInfo } returns mockk(relaxed = true) {
                every { clientName } returns "TVHTML5"
                every { clientVersion } returns "7"
            }
        }

    private val video get() = format("137", "video/mp4; codecs=\"avc1.640028\"")
    private val sound get() = format("140", "audio/mp4; codecs=\"mp4a.40.2\"", "en-US (original)")

    private fun source(url: String, added: Boolean = false) =
        NuTubeSabr.source(url, MediaItem.fromUri(url), http, added) { captions }

    @Test fun `a video YouTube answers by SABR plays by its own source`() {
        val info = info(formats = arrayOf(video, sound))
        assertTrue(NuTubeSabr.supports(info))
        val url = NuTubeSabr.publish("abc", info, emptySet()) { mockk() }

        assertEquals("abc", NuTubeSabr.videoIdOf(url))
        assertTrue(source(url) is SabrMediaSource)
        // An added subtitle plays beside it.
        assertTrue(source(url, added = true) is MergingMediaSource)
    }

    @Test fun `a live stream is left to HLS or DASH`() = assertFalse(NuTubeSabr.supports(info(live = true, formats = arrayOf(video, sound))))

    @Test fun `any other address is played as before`() {
        assertNull(NuTubeSabr.videoIdOf("http://127.0.0.1:4000/yt/abc.mpd"))
        assertNull(NuTubeSabr.videoIdOf("https://example.com/yt/abc.sabr.mpd"))
        assertSame(captions, source("http://127.0.0.1:4000/yt/abc.mpd"))
        // One no longer kept fails there, and is looked up again.
        assertSame(captions, source("http://127.0.0.1:4000/yt/gone.sabr.mpd"))
    }

    @Test fun `after a failure every video is asked for as plain streams for a while`() = runBlocking {
        assertFalse(NuTubeSabr.isOff())
        NuTubeStreamRefresh.leaveSabr("abc")
        assertTrue(NuTubeSabr.isOff())
        // Its client isn't refused: only its SABR stream was.
        assertFalse(NuTubeStreamRefresh.isRefused("TVHTML5"))
        NuTubeSabr.turnOffForAWhile(nowMs = 0L)
        assertTrue(NuTubeSabr.isOff(nowMs = NuTubeSabr.OFF_MS - 1))
        assertFalse(NuTubeSabr.isOff(nowMs = NuTubeSabr.OFF_MS))
    }

    @Test fun `a refused SABR stream has its plain streams looked up at once, and used when it is left`() = runBlocking {
        val calls = mutableListOf<String>()
        val found = YtPlayable(url = "http://127.0.0.1/yt/abc.mpd", title = "", poster = null, videoId = "abc", lookedUpAt = 0L)
        NuTubeStreamRefresh.register(object : NuTubeStreamRefresh.Source {
            override fun forget(videoId: String) { calls += "forget" }
            override fun forgetSabr(videoId: String) { calls += "forgetSabr" }
            override fun prepare(videoId: String) { calls += "prepare" }
            override suspend fun refresh(videoId: String): YtPlayable? = null
            override suspend fun lookup(videoId: String, plain: Boolean) = Result.success(found).also { calls += "lookup plain=$plain" }
        })
        val policy = SabrErrorPolicy("abc")
        fun failed(count: Int, error: IOException = IOException("reset")) =
            LoadErrorHandlingPolicy.LoadErrorInfo(mockk(relaxed = true), mockk(relaxed = true), error, count)

        assertTrue(policy.getRetryDelayMsFor(failed(1)) >= 0)
        assertEquals(emptyList<String>(), calls)
        assertTrue(policy.getRetryDelayMsFor(failed(2)) >= 0)
        assertEquals(listOf("prepare"), calls)
        val refused = HttpDataSource.InvalidResponseCodeException(403, null, null, emptyMap(), DataSpec(Uri.EMPTY), ByteArray(0))
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(failed(1, refused)))
        assertEquals(listOf("prepare", "prepare"), calls)

        calls.clear()
        assertEquals(found, NuTubeStreamRefresh.leaveSabr("abc"))
        assertEquals(listOf("forgetSabr", "lookup plain=true"), calls)
    }

    @Test fun `a video doesn't wait for the TV client to get ready, unless its sound is wanted`() {
        assertTrue(startsWithoutTv(plain = false, tvSound = false, warmedUp = false))
        assertFalse(startsWithoutTv(plain = false, tvSound = false, warmedUp = true))
        assertFalse(startsWithoutTv(plain = false, tvSound = true, warmedUp = false))
        assertFalse(startsWithoutTv(plain = true, tvSound = false, warmedUp = false))
    }

    @Test fun `links found before the TV client was ready are looked up again ahead, once it is`() {
        val found = YtPlayable("https://example.com/v", "Video", null, "abc")
        assertTrue(isGoodAhead(found) { true })
        assertTrue(isGoodAhead(found.copy(stopgap = true)) { false })
        assertFalse(isGoodAhead(found.copy(stopgap = true)) { true })
        assertFalse(isGoodAhead(found.copy(lookedUpAt = android.os.SystemClock.elapsedRealtime() - 21 * 60_000L)) { false })
    }

    @Test fun `its sound tracks are named and ordered as a DASH manifest's`() {
        val surround = format("328", "audio/mp4; codecs=\"ec-3\"", "ja (original)", bitrate = 384_000)
        val info = info(formats = arrayOf(video, format("140", "audio/mp4; codecs=\"mp4a.40.2\"", "es-US (dubbed-auto)"), surround))
        val sets = YouTubeAudioTracks.tidy(requireNotNull(SabrManifestParser.parse(info))).adaptationSets

        assertEquals(C.TRACK_TYPE_VIDEO, sets[0].type)
        val first = sets[1].representations.single().format
        assertEquals("ja", first.language)
        assertEquals("Japanese \u00B7 original", first.label)
        assertEquals(C.ROLE_FLAG_MAIN, first.roleFlags)
        assertEquals(6, first.channelCount)
        assertEquals(48_000, first.sampleRate)
        val second = sets[2].representations.single().format
        assertEquals("Spanish (United States) \u00B7 auto-dubbed", second.label)
        assertEquals(C.ROLE_FLAG_DUB, second.roleFlags)
    }

    @Test fun `HDR formats are told by their codecs`() {
        assertTrue(NuTubeSabr.isHdr("video/webm; codecs=\"vp9.2\""))
        assertTrue(NuTubeSabr.isHdr("video/webm; codecs=\"vp09.02.51.10.01.09.16.09.00\""))
        assertTrue(NuTubeSabr.isHdr("video/mp4; codecs=\"av01.0.12M.10.0.110.09.16.09.0\""))
        assertFalse(NuTubeSabr.isHdr("video/webm; codecs=\"vp9\""))
        assertFalse(NuTubeSabr.isHdr("video/webm; codecs=\"vp09.00.51.08\""))
        assertFalse(NuTubeSabr.isHdr("video/mp4; codecs=\"av01.0.08M.08\""))
    }
}
