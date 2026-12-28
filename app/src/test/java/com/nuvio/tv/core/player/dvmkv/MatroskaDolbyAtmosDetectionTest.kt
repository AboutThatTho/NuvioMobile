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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

@UnstableApi
class MatroskaDolbyAtmosDetectionTest {

    @Test
    fun `detects E-AC-3 JOC Atmos early in MKV after leading video block`() {
        val jocFrame = buildEac3Frame(hasJoc = true)
        val mkv = buildMkvWithVideoAndAudio(
            audioCodecId = "A_EAC3",
            videoSamples = listOf(ByteArray(512) { 0x42 }),
            audioBlocks = listOf(simpleBlock(trackNumber = 2, lacing = 0, payload = jocFrame))
        )

        val result = extractAudioTrack(mkv, maxChunkBytes = 37)

        assertEquals(MimeTypes.AUDIO_E_AC3_JOC, result.formatAtEndTracks?.sampleMimeType)
        assertTrue(DolbyAtmosMetadata.isAtmos(result.formatAtEndTracks))
    }

    @Test
    fun `keeps plain E-AC-3 as AUDIO_E_AC3`() {
        val plainFrame = buildEac3Frame(hasJoc = false)
        val mkv = buildMkvWithVideoAndAudio(
            audioCodecId = "A_EAC3",
            videoSamples = listOf(ByteArray(256) { 0x11 }),
            audioBlocks = listOf(simpleBlock(trackNumber = 2, lacing = 0, payload = plainFrame))
        )

        val result = extractAudioTrack(mkv)

        assertEquals(MimeTypes.AUDIO_E_AC3, result.formatAtEndTracks?.sampleMimeType)
        assertFalse(DolbyAtmosMetadata.isAtmos(result.formatAtEndTracks))
    }

    @Test
    fun `detects E-AC-3 JOC with extended addbsil greater than 1`() {
        val frame = buildEac3Frame(hasJoc = true, addbsil = 2, complexityIndex = 12)
        assertTrue(DolbyAudioUtil.isEac3JocSample(frame, 0, frame.size))
    }

    @Test
    fun `detects E-AC-3 JOC in concatenated dependent substream`() {
        val independentPlain = buildEac3Frame(hasJoc = false, strmtyp = 0)
        val dependentJoc = buildEac3Frame(hasJoc = true, strmtyp = 1)
        val combined = independentPlain + dependentJoc
        assertTrue(DolbyAudioUtil.isEac3JocSample(combined, 0, combined.size))
    }

    @Test
    fun `detects E-AC-3 JOC when MKV strips AC-3 syncword header bytes`() {
        val fullFrame = buildEac3Frame(hasJoc = true)
        val strippedPrefix = fullFrame.copyOfRange(0, 2) // 0x0B, 0x77
        val strippedPayload = fullFrame.copyOfRange(2, fullFrame.size)
        val mkv = buildMkvWithVideoAndAudio(
            audioCodecId = "A_EAC3",
            videoSamples = listOf(ByteArray(128) { 0x07 }),
            audioBlocks = listOf(simpleBlock(trackNumber = 2, lacing = 0, payload = strippedPayload)),
            strippedHeaderBytes = strippedPrefix
        )

        val result = extractAudioTrack(mkv)

        assertEquals(MimeTypes.AUDIO_E_AC3_JOC, result.formatAtEndTracks?.sampleMimeType)
    }

    @Test
    fun `detects E-AC-3 JOC with EBML lacing and fixed-size lacing`() {
        val frame = buildEac3Frame(hasJoc = true)

        // LACING_EBML = 3, 3 laced frames (laceCountMinusOne = 2, two VINT sizes before frame 0)
        val ebmlLacedPayload = ByteArrayOutputStream().apply {
            write(2) // 3 frames
            write(ebmlVintSize(frame.size.toLong())) // first frame size
            write(0xBF) // signed delta 0 as 1-byte EBML signed vint (0 + 63 = 63 -> 0x80 | 63)
            write(frame)
            write(frame)
            write(frame)
        }.toByteArray()
        val ebmlMkv = buildMkvWithVideoAndAudio(
            audioCodecId = "A_EAC3",
            videoSamples = listOf(ByteArray(128) { 0x01 }),
            audioBlocks = listOf(simpleBlock(trackNumber = 2, lacing = 3, payload = ebmlLacedPayload))
        )
        assertEquals(MimeTypes.AUDIO_E_AC3_JOC, extractAudioTrack(ebmlMkv).formatAtEndTracks?.sampleMimeType)

        // LACING_FIXED_SIZE = 2, 2 equal-sized frames (laceCountMinusOne = 1, no per-frame sizes)
        val fixedLacedPayload = ByteArrayOutputStream().apply {
            write(1) // 2 frames
            write(frame)
            write(frame)
        }.toByteArray()
        val fixedMkv = buildMkvWithVideoAndAudio(
            audioCodecId = "A_EAC3",
            videoSamples = listOf(ByteArray(128) { 0x01 }),
            audioBlocks = listOf(simpleBlock(trackNumber = 2, lacing = 2, payload = fixedLacedPayload))
        )
        assertEquals(MimeTypes.AUDIO_E_AC3_JOC, extractAudioTrack(fixedMkv).formatAtEndTracks?.sampleMimeType)
    }

    @Test
    fun `detects TrueHD Atmos early while preserving AUDIO_TRUEHD mime`() {
        val trueHdAtmos = buildTrueHdMajorSyncUnit(numSubstreams = 4, substreamInfo = 0x80)
        val mkv = buildMkvWithVideoAndAudio(
            audioCodecId = "A_TRUEHD",
            videoSamples = listOf(ByteArray(128) { 0x22 }),
            audioBlocks = listOf(simpleBlock(trackNumber = 2, lacing = 0, payload = trueHdAtmos))
        )

        val result = extractAudioTrack(mkv)

        assertEquals(MimeTypes.AUDIO_TRUEHD, result.formatAtEndTracks?.sampleMimeType)
        assertTrue(DolbyAtmosMetadata.isAtmos(result.formatAtEndTracks))
    }

    @Test
    fun `keeps plain TrueHD without Atmos metadata`() {
        val trueHdPlain = buildTrueHdMajorSyncUnit(numSubstreams = 3, substreamInfo = 0x00)
        val mkv = buildMkvWithVideoAndAudio(
            audioCodecId = "A_TRUEHD",
            videoSamples = listOf(ByteArray(128) { 0x22 }),
            audioBlocks = listOf(simpleBlock(trackNumber = 2, lacing = 0, payload = trueHdPlain))
        )

        val result = extractAudioTrack(mkv)

        assertEquals(MimeTypes.AUDIO_TRUEHD, result.formatAtEndTracks?.sampleMimeType)
        assertFalse(DolbyAtmosMetadata.isAtmos(result.formatAtEndTracks))
    }

    @Test
    fun `detects TrueHD Atmos when first audio block has no major sync`() {
        val nonMajorUnit = ByteArray(16).apply {
            // Length = 8 words (16 bytes), no F8 72 6F BA sync word
            this[0] = 0x00
            this[1] = 0x08
        }
        val majorSyncAtmos = buildTrueHdMajorSyncUnit(numSubstreams = 4, substreamInfo = 0x80)
        val mkv = buildMkvWithVideoAndAudio(
            audioCodecId = "A_TRUEHD",
            videoSamples = listOf(ByteArray(64) { 0x05 }),
            audioBlocks = listOf(
                simpleBlock(trackNumber = 2, lacing = 0, payload = nonMajorUnit, timecodeMs = 0),
                simpleBlock(trackNumber = 2, lacing = 0, payload = majorSyncAtmos, timecodeMs = 1)
            )
        )

        val result = extractAudioTrack(mkv)

        assertEquals(MimeTypes.AUDIO_TRUEHD, result.formatAtEndTracks?.sampleMimeType)
        assertTrue(DolbyAtmosMetadata.isAtmos(result.formatAtEndTracks))
    }

    /**
     * Builds a minimal valid E-AC-3 syncframe (48 kHz, 5.1, 6 blocks) with configurable {@code addbsi}.
     */
    private fun buildEac3Frame(
        hasJoc: Boolean,
        strmtyp: Int = 0,
        addbsil: Int = 1,
        complexityIndex: Int = 16,
        frameSizeBytes: Int = 64
    ): ByteArray {
        require(frameSizeBytes % 2 == 0 && frameSizeBytes >= 32)
        val bits = BitWriter(frameSizeBytes)
        bits.write(0x0B77, 16) // syncword
        bits.write(strmtyp, 2) // strmtyp: 0=independent, 1=dependent
        bits.write(0, 3) // substreamid
        bits.write(frameSizeBytes / 2 - 1, 11) // frmsiz
        bits.write(0, 2) // fscod = 0 (48 kHz)
        bits.write(3, 2) // numblkscod = 3 (6 blocks)
        bits.write(7, 3) // acmod = 7 (3/2 = 5 channels)
        bits.write(1, 1) // lfeon = 1 (+LFE = 5.1)
        bits.write(16, 5) // bsid = 16 (E-AC-3)
        bits.write(16, 5) // dialnorm
        bits.write(0, 1) // compre = 0
        if (strmtyp == 1) {
            bits.write(0, 1) // chanmape = 0
        }
        bits.write(0, 1) // mixmdate = 0
        bits.write(0, 1) // infomdate = 0
        if (hasJoc) {
            bits.write(1, 1) // addbsie = 1
            bits.write(addbsil, 6) // addbsil
            bits.write(0x01, 8) // flag_ec3_extension_type_a = 1
            bits.write(complexityIndex, 8) // complexity_index_type_a
            repeat(addbsil - 1) { bits.write(0x00, 8) }
        } else {
            bits.write(0, 1) // addbsie = 0
        }
        return bits.toByteArray()
    }

    private fun buildTrueHdMajorSyncUnit(
        numSubstreams: Int,
        substreamInfo: Int,
        unitLengthBytes: Int = 32
    ): ByteArray {
        val data = ByteArray(unitLengthBytes)
        val words = unitLengthBytes / 2
        data[0] = ((words ushr 8) and 0x0F).toByte()
        data[1] = (words and 0xFF).toByte()
        data[4] = 0xF8.toByte()
        data[5] = 0x72
        data[6] = 0x6F
        data[7] = 0xBA.toByte()
        // 48 kHz (ratebits=0), 8-channel arrangement present
        data[11] = 0x1F
        data[20] = ((numSubstreams and 0x0F) shl 4).toByte()
        data[21] = (substreamInfo and 0xFF).toByte()
        return data
    }

    private data class AudioExtractionResult(
        val formatAtEndTracks: Format?,
        val latestFormat: Format?
    )

    private fun extractAudioTrack(mkvBytes: ByteArray, maxChunkBytes: Int = mkvBytes.size): AudioExtractionResult {
        val extractor = MatroskaExtractor(
            DefaultSubtitleParserFactory(),
            MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES
        )
        var audioTrackOutput: CapturingTrackOutput? = null
        var formatAtEndTracks: Format? = null
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput {
                val out = CapturingTrackOutput()
                if (type == C.TRACK_TYPE_AUDIO) {
                    audioTrackOutput = out
                }
                return out
            }

            override fun endTracks() {
                formatAtEndTracks = audioTrackOutput?.latestFormat
            }

            override fun seekMap(seekMap: SeekMap) = Unit
        })

        val reader = ChunkedDataReader(mkvBytes, maxChunkBytes = maxChunkBytes)
        val input = DefaultExtractorInput(reader, 0L, mkvBytes.size.toLong())
        val positionHolder = PositionHolder()
        while (extractor.read(input, positionHolder) != Extractor.RESULT_END_OF_INPUT) {
            // Drain stream.
        }
        assertNotNull("Expected an audio track to be registered", audioTrackOutput)
        return AudioExtractionResult(formatAtEndTracks, audioTrackOutput?.latestFormat)
    }

    private fun buildMkvWithVideoAndAudio(
        audioCodecId: String,
        videoSamples: List<ByteArray>,
        audioBlocks: List<ByteArray>,
        strippedHeaderBytes: ByteArray? = null
    ): ByteArray {
        val ebmlHeader = ebmlElement(0x1A45DFA3, ebmlString(0x4282, "matroska"))
        val info = ebmlElement(0x1549A966, ebmlUInt(0x2AD7B1, 1_000_000L))

        val videoEntry = ebmlElement(
            0xAE,
            ebmlUInt(0xD7, 1) +
                ebmlUInt(0x83, 1) +
                ebmlString(0x86, "V_VP9") +
                ebmlElement(0xE0, ebmlUInt(0xB0, 1920) + ebmlUInt(0xBA, 1080))
        )

        val audioEntryBody = ByteArrayOutputStream().apply {
            write(ebmlUInt(0xD7, 2)) // TrackNumber = 2
            write(ebmlUInt(0x83, 2)) // TrackType = audio
            write(ebmlString(0x86, audioCodecId))
            write(ebmlElement(0xE1, ebmlUInt(0x9F, 6) + ebmlFloat64(0xB5, 48000.0)))
            if (strippedHeaderBytes != null) {
                val compression = ebmlElement(
                    0x5034,
                    ebmlUInt(0x4254, 3) + // Header stripping
                        ebmlBinary(0x4255, strippedHeaderBytes)
                )
                val encoding = ebmlElement(0x6240, compression)
                write(ebmlElement(0x6D80, encoding))
            }
        }.toByteArray()
        val audioEntry = ebmlElement(0xAE, audioEntryBody)
        val tracks = ebmlElement(0x1654AE6B, videoEntry + audioEntry)

        val clusterPayload = ByteArrayOutputStream().apply {
            write(ebmlUInt(0xE7, 0)) // Cluster Timecode = 0
            videoSamples.forEachIndexed { idx, sample ->
                write(simpleBlock(trackNumber = 1, lacing = 0, payload = sample, timecodeMs = idx))
            }
            audioBlocks.forEach { block -> write(block) }
        }.toByteArray()
        val cluster = ebmlElement(0x1F43B675, clusterPayload)
        val segment = ebmlElement(0x18538067, info + tracks + cluster)
        return ebmlHeader + segment
    }

    private fun simpleBlock(
        trackNumber: Int,
        lacing: Int,
        payload: ByteArray,
        timecodeMs: Int = 0
    ): ByteArray {
        val block = ByteArrayOutputStream().apply {
            write(0x80 or trackNumber) // 1-byte track number VINT
            write((timecodeMs ushr 8) and 0xFF)
            write(timecodeMs and 0xFF)
            write(0x80 or ((lacing and 0x03) shl 1)) // keyframe + lacing bits
            write(payload)
        }.toByteArray()
        return ebmlElement(0xA3, block)
    }

    private fun ebmlElement(id: Int, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        writeEbmlId(out, id)
        out.write(ebmlVintSize(payload.size.toLong()))
        out.write(payload)
        return out.toByteArray()
    }

    private fun ebmlString(id: Int, value: String): ByteArray =
        ebmlElement(id, value.toByteArray(Charsets.US_ASCII))

    private fun ebmlBinary(id: Int, value: ByteArray): ByteArray = ebmlElement(id, value)

    private fun ebmlUInt(id: Int, value: Long): ByteArray {
        val bytes = when {
            value <= 0xFFL -> byteArrayOf(value.toByte())
            value <= 0xFFFFL -> byteArrayOf((value ushr 8).toByte(), value.toByte())
            value <= 0xFFFFFFL -> byteArrayOf((value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())
            else -> byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())
        }
        return ebmlElement(id, bytes)
    }

    private fun ebmlFloat64(id: Int, value: Double): ByteArray {
        val bits = java.lang.Double.doubleToRawLongBits(value)
        val bytes = ByteArray(8) { i -> ((bits ushr ((7 - i) * 8)) and 0xFFL).toByte() }
        return ebmlElement(id, bytes)
    }

    private fun writeEbmlId(out: ByteArrayOutputStream, id: Int) {
        when {
            id <= 0xFF -> out.write(id)
            id <= 0xFFFF -> {
                out.write((id ushr 8) and 0xFF)
                out.write(id and 0xFF)
            }
            id <= 0xFFFFFF -> {
                out.write((id ushr 16) and 0xFF)
                out.write((id ushr 8) and 0xFF)
                out.write(id and 0xFF)
            }
            else -> {
                out.write((id ushr 24) and 0xFF)
                out.write((id ushr 16) and 0xFF)
                out.write((id ushr 8) and 0xFF)
                out.write(id and 0xFF)
            }
        }
    }

    private fun ebmlVintSize(size: Long): ByteArray = when {
        size < 0x7F -> byteArrayOf((0x80L or size).toByte())
        size < 0x3FFF -> byteArrayOf((0x40L or (size ushr 8)).toByte(), (size and 0xFF).toByte())
        else -> byteArrayOf(
            (0x20L or (size ushr 16)).toByte(),
            ((size ushr 8) and 0xFF).toByte(),
            (size and 0xFF).toByte()
        )
    }

    private class BitWriter(sizeBytes: Int) {
        private val data = ByteArray(sizeBytes)
        private var bitPos = 0

        fun write(value: Int, numBits: Int) {
            for (i in numBits - 1 downTo 0) {
                val bit = (value ushr i) and 1
                if (bit == 1) {
                    val byteIdx = bitPos / 8
                    val bitOffset = 7 - (bitPos % 8)
                    data[byteIdx] = (data[byteIdx].toInt() or (1 shl bitOffset)).toByte()
                }
                bitPos++
            }
        }

        fun toByteArray(): ByteArray = data
    }

    private class ChunkedDataReader(
        private val bytes: ByteArray,
        private val maxChunkBytes: Int
    ) : DataReader {
        private var pos = 0

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (pos >= bytes.size) return C.RESULT_END_OF_INPUT
            val toRead = minOf(length, maxChunkBytes, bytes.size - pos)
            System.arraycopy(bytes, pos, buffer, offset, toRead)
            pos += toRead
            return toRead
        }
    }

    private class CapturingTrackOutput : TrackOutput {
        var latestFormat: Format? = null

        override fun format(format: Format) {
            latestFormat = format
        }

        override fun sampleData(
            input: DataReader,
            length: Int,
            allowEndOfInput: Boolean,
            sampleDataPart: Int
        ): Int {
            val sink = ByteArray(length)
            return input.read(sink, 0, length)
        }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            data.skipBytes(length)
        }

        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?
        ) = Unit
    }
}
