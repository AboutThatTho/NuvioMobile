package com.nuvio.tv.ui.screens.player.iec

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.audio.AudioSink
import com.nuvio.tv.ui.screens.player.LosslessAudioTrackDefault
import com.nuvio.tv.ui.screens.player.TrackInfo
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class IecReceiverFormatsTest {

    @Test
    fun theReceiversOwnListDecides() {
        // LPCM, AC-3 and E-AC-3, as a TV or soundbar without lossless formats lists them.
        val soundbar = listOf(byteArrayOf(0x0F, 0x7F, 0x07), byteArrayOf(0x15, 0x07, 0x50), byteArrayOf(0x57, 0x06, 0x01))
            .mapNotNull(IecReceiverFormats::edidFormat).toSet()
        assertEquals(setOf(1, 2, 10), soundbar)
        assertEquals(IecReceiverFormats(trueHd = false, dtsHd = false), IecReceiverFormats.from(soundbar) { true })

        // DTS-HD and MAT (TrueHD), which Android itself may not list on a box that needs IEC for them.
        val receiver = listOf(byteArrayOf(0x5F, 0x7E, 0x01), byteArrayOf(0x67, 0x7E, 0x01))
            .mapNotNull(IecReceiverFormats::edidFormat).toSet()
        assertEquals(IecReceiverFormats(trueHd = true, dtsHd = true), IecReceiverFormats.from(receiver) { false })
        assertNull(IecReceiverFormats.edidFormat(byteArrayOf(1)))
    }

    @Test
    fun withoutThatListAndroidDecides() {
        assertEquals(IecReceiverFormats(trueHd = false, dtsHd = false), IecReceiverFormats.from(emptySet()) { false })
        assertEquals(
            IecReceiverFormats(trueHd = true, dtsHd = false),
            IecReceiverFormats.from(emptySet()) { it == C.ENCODING_DOLBY_TRUEHD }
        )
    }

    @Test
    fun theReceiverIsReadAgainAfterASecond() {
        var at = 5L
        var reads = 0
        val reader = IecReceiverReader({ reads++; IecReceiverFormats(trueHd = reads > 1, dtsHd = false) }, { at })
        assertFalse(reader.takes(MimeTypes.AUDIO_TRUEHD))
        at += 999
        assertFalse(reader.takes(MimeTypes.AUDIO_TRUEHD))
        at += 1
        assertTrue(reader.takes(MimeTypes.AUDIO_TRUEHD))
        assertEquals(2, reads)
    }

    @Test
    fun losslessSoundTheReceiverCantDecodeStaysOffTheIecTrack() {
        for (mime in listOf(MimeTypes.AUDIO_TRUEHD, MimeTypes.AUDIO_DTS_HD)) {
            val format = Format.Builder().setSampleMimeType(mime).setChannelCount(8).setSampleRate(48_000).build()

            val refusing = OpenEverything()
            val refused = IecPassthroughAudioSink(pcmOnlySink(), refusing, receiverTakes = { false })
            assertEquals(AudioSink.SINK_FORMAT_UNSUPPORTED, refused.getFormatSupport(format))
            refused.configure(format, 0, null)
            assertEquals(0, refusing.opened)

            val taking = OpenEverything()
            val taken = IecPassthroughAudioSink(pcmOnlySink(), taking, receiverTakes = { true })
            assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, taken.getFormatSupport(format))
        }
    }

    @Test
    fun theLosslessDefaultSkipsATrackTheDeviceCantPlay() {
        val formats = listOf(MimeTypes.AUDIO_TRUEHD, MimeTypes.AUDIO_AC3)
            .mapIndexed { i, mime -> Format.Builder().setId("$i").setSampleMimeType(mime).build() }
        val infos = listOf(
            TrackInfo(index = 0, name = "English (TrueHD 7.1)", language = "en", codec = "TrueHD"),
            TrackInfo(index = 1, name = "English (AC3 5.1)", language = "en", codec = "AC3", isSelected = true)
        )
        fun pick(trueHdSupport: Int): Int? {
            val support = listOf(trueHdSupport, C.FORMAT_HANDLED)
            val tracks = Tracks(formats.mapIndexed { i, format ->
                Tracks.Group(TrackGroup("$i", format), false, intArrayOf(support[i]), booleanArrayOf(i == 1))
            })
            return LosslessAudioTrackDefault.pickDefaultIndex(
                LosslessAudioTrackDefault.playable(tracks, infos), listOf("en")
            ) { a, b -> a == b }
        }
        assertEquals(0, pick(C.FORMAT_HANDLED))
        assertNull(pick(C.FORMAT_UNSUPPORTED_SUBTYPE))
    }

    /** As a TV whose IEC 61937 track opens whatever the receiver can decode. */
    private class OpenEverything : IecAudioTrackFactory {
        var opened = 0
        override fun iec61937Ready() = true
        override fun canOpen(sampleRate: Int, channelCount: Int) = true
        override fun open(sampleRate: Int, channelCount: Int, bufferSizeBytes: Int, sessionId: Int): IecAudioTrack? {
            opened++
            return null
        }
    }

    private fun pcmOnlySink(): AudioSink = Proxy.newProxyInstance(
        AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java)
    ) { _, method, _ ->
        when (method.returnType) {
            Boolean::class.javaPrimitiveType -> false
            Int::class.javaPrimitiveType -> AudioSink.SINK_FORMAT_UNSUPPORTED
            Long::class.javaPrimitiveType -> 0L
            else -> null
        }
    } as AudioSink
}
