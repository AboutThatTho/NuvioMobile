package com.nuvio.tv.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeAudioTracksTest {
    private fun set(id: Int, lang: String) =
        "<AdaptationSet id=\"$id\" mimeType=\"audio/mp4\" lang=\"$lang\"><Role schemeIdUri=\"urn:mpeg:DASH:role:2011\" value=\"main\"/>" +
            "<Representation id=\"140\" codecs=\"mp4a.40.2\" bandwidth=\"128000\"><BaseURL>http://x/$id</BaseURL></Representation></AdaptationSet>"

    private fun mpd(vararg langs: String) =
        ("<?xml version=\"1.0\"?><MPD><Period><AdaptationSet id=\"0\" mimeType=\"video/mp4\"><Representation id=\"137\" codecs=\"avc1\" height=\"1080\"><BaseURL>http://v</BaseURL></Representation></AdaptationSet>" +
            langs.withIndex().joinToString("") { set(it.index + 1, it.value) } + "</Period></MPD>").toByteArray()

    @Test
    fun `reads YouTube's track names`() {
        assertEquals("en-US", YouTubeAudioTracks.parse("en-US (original)").code)
        assertEquals(YouTubeAudioTracks.Kind.ORIGINAL, YouTubeAudioTracks.parse("en-US (original)").kind)
        assertEquals(YouTubeAudioTracks.Kind.AUTO, YouTubeAudioTracks.parse("es-US (dubbed-auto)").kind)
        assertEquals(YouTubeAudioTracks.Kind.DUBBED, YouTubeAudioTracks.parse("de-DE.10").kind)
        assertEquals(YouTubeAudioTracks.Kind.ORIGINAL, YouTubeAudioTracks.parse("ja.4").kind)
        assertEquals("en", YouTubeAudioTracks.parse("en").code)
    }

    @Test
    fun `the original goes first and is the default, with proper names`() {
        val out = String(YouTubeAudioTracks.tidy(mpd("es-US (dubbed-auto)", "fr (dubbed)", "ja (original)")))
        val firstAudio = out.indexOf("audio/mp4")
        assertTrue(out, out.indexOf("lang=\"ja\"") in 0..(firstAudio + 120))
        assertTrue(out, "Japanese \u00B7 original" in out)
        assertTrue(out, "Spanish (United States) \u00B7 auto-dubbed" in out)
        // Only the original is "main".
        assertEquals(1, Regex("value=\"main\"").findAll(out).count())
    }

    @Test
    fun `without an original, English comes first`() {
        val out = String(YouTubeAudioTracks.tidy(mpd("es-US (dubbed-auto)", "en-US (dubbed)")))
        assertTrue(out, out.indexOf("lang=\"en-US\"") < out.indexOf("lang=\"es-US\""))
    }

    @Test
    fun `a manifest with no sound is left alone`() {
        val bare = "<MPD><Period><AdaptationSet mimeType=\"video/mp4\"/></Period></MPD>".toByteArray()
        assertEquals(String(bare), String(YouTubeAudioTracks.tidy(bare)))
    }

    @Test
    fun `adds AudioChannelConfiguration for surround and stereo YouTube itags`() {
        val manifest = ("<?xml version=\"1.0\"?><MPD><Period>" +
            "<AdaptationSet id=\"1\" mimeType=\"audio/mp4\" lang=\"en-US (original)\">" +
            "<Representation id=\"140\" codecs=\"mp4a.40.2\" audioSamplingRate=\"44100\" bandwidth=\"128000\"><BaseURL>http://a/140</BaseURL></Representation>" +
            "<Representation id=\"328\" codecs=\"ec-3\" audioSamplingRate=\"44100\" bandwidth=\"384000\"><BaseURL>http://a/328</BaseURL></Representation>" +
            "<Representation id=\"380-drc\" codecs=\"ac-3\" audioSamplingRate=\"44100\" bandwidth=\"384000\"><BaseURL>http://a/380</BaseURL></Representation>" +
            "<Representation id=\"258\" codecs=\"mp4a.40.2\" audioSamplingRate=\"44100\" bandwidth=\"384000\"><BaseURL>http://a/258</BaseURL></Representation>" +
            "</AdaptationSet></Period></MPD>").toByteArray()

        val out = String(YouTubeAudioTracks.tidy(manifest))
        assertEquals(6, YouTubeAudioTracks.inferredChannelsForRepresentationId("328"))
        assertEquals(6, YouTubeAudioTracks.inferredChannelsForRepresentationId("380-drc"))
        assertEquals(6, YouTubeAudioTracks.inferredChannelsForRepresentationId("258"))
        assertEquals(2, YouTubeAudioTracks.inferredChannelsForRepresentationId("140"))
        assertTrue(out, out.contains("urn:mpeg:dash:23003:3:audio_channel_configuration:2011"))
        assertEquals(3, Regex("value=\"6\"").findAll(out).count())
        assertEquals(1, Regex("value=\"2\"").findAll(out).count())
        assertEquals(3, Regex("audioSamplingRate=\"48000\"").findAll(out).count())
        assertEquals(1, Regex("audioSamplingRate=\"44100\"").findAll(out).count())
    }
}
