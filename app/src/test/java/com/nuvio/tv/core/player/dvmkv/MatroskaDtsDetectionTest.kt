package com.nuvio.tv.core.player.dvmkv

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

@UnstableApi
class MatroskaDtsDetectionTest {

    // 1024-byte core followed by a DTS-HD extension, as in a backwards-compatible DTS:X track.
    private val core = "7ffe8001fc3c3ff2".hexToByteArray().copyOf(1024)
    private val extension = "64582025".hexToByteArray().copyOf(68)
    private val hd = core + extension

    @Test
    fun `DTS-HD and core DTS are told apart before the tracks are published`() {
        assertEquals(MimeTypes.AUDIO_DTS_HD, mimeAtEndTracks("A_DTS", hd))
        assertEquals(MimeTypes.AUDIO_DTS, mimeAtEndTracks("A_DTS", core))
    }

    @Test
    fun `a cut or empty first frame does not hide DTS-HD in the next one`() {
        assertEquals(MimeTypes.AUDIO_DTS_HD, mimeAtEndTracks("A_DTS", hd.copyOf(8), hd))
        assertEquals(MimeTypes.AUDIO_DTS_HD, mimeAtEndTracks("A_DTS", ByteArray(32), hd.copyOf(512), hd))
    }

    @Test
    fun `a track that never says keeps plain DTS`() {
        assertEquals(MimeTypes.AUDIO_DTS, mimeAtEndTracks("A_DTS", *Array(12) { ByteArray(32) }))
    }

    @Test
    fun `DTS Express tracks are read too`() {
        assertEquals(MimeTypes.AUDIO_DTS_HD, mimeAtEndTracks("A_DTS/EXPRESS", extension))
    }

    @Test
    fun `DTS-HD accepts only zero padding up to the next 32-bit boundary`() {
        for (padding in 1..3) {
            val shorter = core.copyOf(core.size - padding)
            // The low four frame-size bits are in the high nibble of byte 7.
            shorter[7] = (shorter[7] - (padding shl 4)).toByte()
            val padded = shorter + ByteArray(padding) + extension
            assertEquals(MimeTypes.AUDIO_DTS_HD, DtsUtil.sniffDtsAudioMimeType(shorter + extension))
            assertEquals(MimeTypes.AUDIO_DTS_HD, DtsUtil.sniffDtsAudioMimeType(padded))
            padded[shorter.size] = 1
            assertEquals(MimeTypes.AUDIO_DTS, DtsUtil.sniffDtsAudioMimeType(padded))
        }
    }

    @Test
    fun `DTS UHD frames are DTS X, and a missing sync or cut core says nothing`() {
        for (sync in listOf("40411bf2", "71c442e8")) {
            assertEquals(MimeTypes.AUDIO_DTS_X, DtsUtil.sniffDtsAudioMimeType(sync.hexToByteArray().copyOf(64)))
        }
        assertNull(DtsUtil.sniffDtsAudioMimeType(ByteArray(32)))
        assertNull(DtsUtil.sniffDtsAudioMimeType(core.copyOf(4)))
        assertNull(DtsUtil.sniffDtsAudioMimeType(core.copyOf(512)))
    }

    private fun mimeAtEndTracks(codecId: String, vararg frames: ByteArray): String? {
        val track = element(
            0xAE,
            element(0xD7, byteArrayOf(1)) + element(0x83, byteArrayOf(2)) + element(0x86, codecId.toByteArray())
        )
        val blocks = frames.fold(element(0xE7, byteArrayOf(0))) { out, frame ->
            out + element(0xA3, byteArrayOf(0x81.toByte(), 0, 0, 0x80.toByte()) + frame)
        }
        val mkv = element(0x1A45DFA3, element(0x4282, "matroska".toByteArray())) + element(
            0x18538067,
            element(0x1549A966, element(0x2AD7B1, byteArrayOf(0x0F, 0x42, 0x40))) +
                element(0x1654AE6B, track) + element(0x1F43B675, blocks)
        )
        var mime: String? = null
        val output = FormatOutput()
        val extractor = MatroskaExtractor(DefaultSubtitleParserFactory(), 0)
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = output
            override fun endTracks() { mime = output.format?.sampleMimeType }
            override fun seekMap(seekMap: SeekMap) = Unit
        })
        var position = 0
        val reader = DataReader { buffer, offset, length ->
            if (position >= mkv.size) C.RESULT_END_OF_INPUT
            else minOf(length, mkv.size - position).also { mkv.copyInto(buffer, offset, position, position + it); position += it }
        }
        val input = DefaultExtractorInput(reader, 0L, mkv.size.toLong())
        val holder = PositionHolder()
        while (extractor.read(input, holder) != Extractor.RESULT_END_OF_INPUT) Unit
        return mime
    }

    private fun element(id: Int, payload: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        (3 downTo 0).map { id ushr (it * 8) and 0xFF }.dropWhile { it == 0 }.forEach(::write)
        // Always a four-byte size.
        write(0x10 or (payload.size ushr 24)); write(payload.size ushr 16); write(payload.size ushr 8); write(payload.size)
        write(payload)
    }.toByteArray()

    private class FormatOutput : TrackOutput {
        var format: Format? = null
        override fun format(format: Format) { this.format = format }
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
            input.read(ByteArray(length), 0, length)
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) = data.skipBytes(length)
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) = Unit
    }
}
