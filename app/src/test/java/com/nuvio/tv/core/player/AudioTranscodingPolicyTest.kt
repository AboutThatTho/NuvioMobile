package com.nuvio.tv.core.player

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.nuvio.tv.data.local.AudioTranscodeCodec
import com.nuvio.tv.data.local.AudioTranscodingMode
import com.nuvio.tv.data.local.PlayerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioTranscodingPolicyTest {

    @Test
    fun `default codec set enables only Dolby TrueHD`() {
        assertEquals(setOf(AudioTranscodeCodec.TRUEHD), AudioTranscodeCodec.DEFAULT_SET)
        assertEquals(AudioTranscodeCodec.entries.toSet(), AudioTranscodeCodec.LEGACY_OPTICAL_AC3_SET)
    }

    @Test
    fun `resolve returns inactive when off bluetooth device-only missing eac3 encoder or empty codecs`() {
        val baseEac3 = PlayerSettings(audioTranscodingMode = AudioTranscodingMode.EAC3)
        assertFalse(
            AudioTranscodingPolicy.resolve(
                settings = PlayerSettings(audioTranscodingMode = AudioTranscodingMode.OFF),
                isBluetooth = false,
                eac3EncoderAvailable = true
            ).isActive
        )
        assertFalse(
            AudioTranscodingPolicy.resolve(
                settings = baseEac3,
                isBluetooth = true,
                eac3EncoderAvailable = true
            ).isActive
        )
        assertFalse(
            AudioTranscodingPolicy.resolve(
                settings = baseEac3.copy(decoderPriority = 0),
                isBluetooth = false,
                eac3EncoderAvailable = true
            ).isActive
        )
        assertFalse(
            AudioTranscodingPolicy.resolve(
                settings = baseEac3,
                isBluetooth = false,
                eac3EncoderAvailable = false
            ).isActive
        )
        assertFalse(
            AudioTranscodingPolicy.resolve(
                settings = baseEac3.copy(audioTranscodingEac3Codecs = emptySet()),
                isBluetooth = false,
                eac3EncoderAvailable = true
            ).isActive
        )
    }

    @Test
    fun `default selective eac3 plan transcodes TrueHD only and leaves DTS-HD and E-AC-3 Atmos untouched`() {
        val plan = AudioTranscodingPolicy.resolve(
            settings = PlayerSettings(audioTranscodingMode = AudioTranscodingMode.EAC3),
            isBluetooth = false,
            eac3EncoderAvailable = true
        )

        assertTrue(plan.isActive)
        assertTrue(plan.preferEac3)
        assertFalse(plan.forceAc3Capabilities)
        assertEquals(setOf(MimeTypes.AUDIO_TRUEHD), plan.transcodeMimes)

        val truehd71 = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_TRUEHD)
            .setChannelCount(8)
            .setSampleRate(48_000)
            .build()
        val dtsHd = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_DTS_HD)
            .setChannelCount(8)
            .setSampleRate(48_000)
            .build()
        val eac3Atmos = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC)
            .setChannelCount(6)
            .setSampleRate(48_000)
            .build()

        assertTrue(AudioTranscodingPolicy.shouldTranscodeFormat(plan, truehd71))
        assertFalse(AudioTranscodingPolicy.shouldTranscodeFormat(plan, dtsHd))
        assertFalse(AudioTranscodingPolicy.shouldTranscodeFormat(plan, eac3Atmos))
    }

    @Test
    fun `eac3 target never re-encodes E-AC-3 or E-AC-3 JOC even if codec enum contains EAC3`() {
        val mimes = AudioTranscodingPolicy.mimeTypesFor(
            codecs = AudioTranscodeCodec.entries.toSet(),
            targetMode = AudioTranscodingMode.EAC3
        )
        assertFalse(MimeTypes.AUDIO_E_AC3 in mimes)
        assertFalse(MimeTypes.AUDIO_E_AC3_JOC in mimes)
        assertTrue(MimeTypes.AUDIO_TRUEHD in mimes)
        assertTrue(MimeTypes.AUDIO_DTS_HD in mimes)
    }

    @Test
    fun `ac3 target enables forceAc3Capabilities and includes E-AC-3 when selected`() {
        val plan = AudioTranscodingPolicy.resolve(
            settings = PlayerSettings(
                audioTranscodingMode = AudioTranscodingMode.AC3,
                audioTranscodingAc3Codecs = AudioTranscodeCodec.LEGACY_OPTICAL_AC3_SET
            ),
            isBluetooth = false,
            eac3EncoderAvailable = true
        )

        assertTrue(plan.isActive)
        assertFalse(plan.preferEac3)
        assertTrue(plan.forceAc3Capabilities)

        val eac3Atmos = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC)
            .setChannelCount(6)
            .setSampleRate(48_000)
            .build()
        val ac3 = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AC3)
            .setChannelCount(6)
            .setSampleRate(48_000)
            .build()
        val aacStereo = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .setSampleRate(48_000)
            .build()
        val aac51 = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(6)
            .setSampleRate(48_000)
            .build()

        assertTrue(AudioTranscodingPolicy.shouldTranscodeFormat(plan, eac3Atmos))
        assertFalse(AudioTranscodingPolicy.shouldTranscodeFormat(plan, ac3))
        assertFalse(AudioTranscodingPolicy.shouldTranscodeFormat(plan, aacStereo))
        assertTrue(AudioTranscodingPolicy.shouldTranscodeFormat(plan, aac51))
    }

    @Test
    fun `preferredOutputFormats offers 8ch then 6ch for 7_1 E-AC-3 unless limited or retried at 5_1`() {
        val truehd71 = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_TRUEHD)
            .setChannelCount(8)
            .setSampleRate(48_000)
            .build()

        val unrestricted = AudioTranscodingPolicy.resolve(
            settings = PlayerSettings(audioTranscodingMode = AudioTranscodingMode.EAC3),
            isBluetooth = false,
            eac3EncoderAvailable = true
        )
        val unrestrictedOutputs = AudioTranscodingPolicy.preferredOutputFormats(unrestricted, truehd71)
        assertEquals(listOf(8, 6), unrestrictedOutputs.map { it.channelCount })
        assertTrue(unrestrictedOutputs.all { it.sampleMimeType == MimeTypes.AUDIO_E_AC3 })

        val limitedByUser = AudioTranscodingPolicy.resolve(
            settings = PlayerSettings(
                audioTranscodingMode = AudioTranscodingMode.EAC3,
                limitEac3ToFiveOne = true
            ),
            isBluetooth = false,
            eac3EncoderAvailable = true
        )
        assertEquals(
            listOf(6),
            AudioTranscodingPolicy.preferredOutputFormats(limitedByUser, truehd71).map { it.channelCount }
        )

        val limitedByRetry = AudioTranscodingPolicy.resolve(
            settings = PlayerSettings(audioTranscodingMode = AudioTranscodingMode.EAC3),
            isBluetooth = false,
            eac3EncoderAvailable = true,
            retryEac3AtFiveOne = true
        )
        assertEquals(
            listOf(6),
            AudioTranscodingPolicy.preferredOutputFormats(limitedByRetry, truehd71).map { it.channelCount }
        )
    }

    @Test
    fun `preferredOutputFormats normalizes AC-3 sample rate`() {
        val truehd96k = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_TRUEHD)
            .setChannelCount(8)
            .setSampleRate(96_000)
            .build()
        val plan = AudioTranscodingPolicy.resolve(
            settings = PlayerSettings(audioTranscodingMode = AudioTranscodingMode.AC3),
            isBluetooth = false,
            eac3EncoderAvailable = true
        )

        val outputs = AudioTranscodingPolicy.preferredOutputFormats(plan, truehd96k)
        assertEquals(1, outputs.size)
        assertEquals(MimeTypes.AUDIO_AC3, outputs[0].sampleMimeType)
        assertEquals(6, outputs[0].channelCount)
        assertEquals(48_000, outputs[0].sampleRate)
    }

    @Test
    fun `a new player only when the sound being played is converted before or after`() {
        fun plan(mode: AudioTranscodingMode) = AudioTranscodingPolicy.resolve(
            PlayerSettings(audioTranscodingMode = mode), // Only TrueHD, unless chosen otherwise
            isBluetooth = false, eac3EncoderAvailable = true
        )
        fun sound(mime: String) = Format.Builder().setSampleMimeType(mime).setChannelCount(6).build()
        val off = plan(AudioTranscodingMode.OFF)
        val eac3 = plan(AudioTranscodingMode.EAC3)
        val trueHd = sound(MimeTypes.AUDIO_TRUEHD)
        assertTrue(AudioTranscodingPolicy.needsNewPlayer(eac3, off, trueHd))
        assertTrue(AudioTranscodingPolicy.needsNewPlayer(off, eac3, trueHd))
        assertTrue(AudioTranscodingPolicy.needsNewPlayer(off, plan(AudioTranscodingMode.AC3), sound(MimeTypes.AUDIO_AAC)))
        assertFalse(AudioTranscodingPolicy.needsNewPlayer(eac3, off, sound(MimeTypes.AUDIO_AC3)))
        assertFalse(AudioTranscodingPolicy.needsNewPlayer(off, eac3, null))
        assertFalse(AudioTranscodingPolicy.needsNewPlayer(eac3, eac3, trueHd))
    }
}
