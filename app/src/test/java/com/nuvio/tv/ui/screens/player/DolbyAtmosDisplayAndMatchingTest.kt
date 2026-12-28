package com.nuvio.tv.ui.screens.player

import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.nuvio.tv.core.player.dvmkv.DolbyAtmosMetadata
import com.nuvio.tv.core.player.dvmkv.DtsStreamType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class DolbyAtmosDisplayAndMatchingTest {

    @Test
    fun `formatAudioCodecName labels E-AC-3 JOC and TrueHD Atmos distinctly`() {
        val eac3Joc = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC).build()
        val eac3Plain = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3).build()
        val trueHdAtmos = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_TRUEHD)
            .setMetadata(Metadata(DolbyAtmosMetadata.INSTANCE))
            .build()
        val trueHdPlain = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_TRUEHD).build()
        val dtsHdMa = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_DTS_HD)
            .setMetadata(Metadata(DtsStreamType.MASTER_AUDIO))
            .build()

        assertEquals("E-AC-3 · Dolby Atmos", CustomDefaultTrackNameProvider.formatAudioCodecName(eac3Joc))
        assertEquals("E-AC-3", CustomDefaultTrackNameProvider.formatAudioCodecName(eac3Plain))
        assertEquals("TrueHD · Dolby Atmos", CustomDefaultTrackNameProvider.formatAudioCodecName(trueHdAtmos))
        assertEquals("TrueHD", CustomDefaultTrackNameProvider.formatAudioCodecName(trueHdPlain))
        assertEquals("DTS-HD MA", CustomDefaultTrackNameProvider.formatAudioCodecName(dtsHdMa))
    }

    @Test
    fun `exoAudioProfiles detects Atmos from E-AC-3 JOC and TrueHD metadata without title hints`() {
        val eac3Joc = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC)
            .setLabel("Portuguese 5.1")
            .build()
        val trueHdAtmos = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_TRUEHD)
            .setMetadata(Metadata(DolbyAtmosMetadata.INSTANCE))
            .setLabel("English 7.1")
            .build()
        val plainEac3 = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
            .setLabel("Portuguese 5.1")
            .build()

        assertTrue("Atmos" in exoAudioProfiles(eac3Joc))
        assertTrue("Atmos" in exoAudioProfiles(trueHdAtmos))
        assertFalse("Atmos" in exoAudioProfiles(plainEac3))
    }

    @Test
    fun `playbackMatchText emits Atmos and base codec tokens for Atmos display labels`() {
        val eac3AtmosText = playbackMatchText(
            PlayerMediaInfo(audioCodec = "E-AC-3 · Dolby Atmos", audioChannels = 6),
            emptyList()
        )
        assertTrue(eac3AtmosText.contains("DD+"))
        assertTrue(eac3AtmosText.contains("EAC3"))
        assertTrue(eac3AtmosText.contains("Atmos"))

        val trueHdAtmosText = playbackMatchText(
            PlayerMediaInfo(audioCodec = "TrueHD · Dolby Atmos", audioChannels = 8),
            emptyList()
        )
        assertTrue(trueHdAtmosText.contains("TrueHD"))
        assertTrue(trueHdAtmosText.contains("Atmos"))
    }

    @Test
    fun `lossless default keeps TrueHD Atmos in TIER_TRUEHD`() {
        assertEquals(
            LosslessAudioTrackDefault.TIER_TRUEHD,
            LosslessAudioTrackDefault.losslessTier("TrueHD · Dolby Atmos", "English")
        )
    }

    @Test
    fun `mpv audio codec formatter surfaces Atmos from codec profile`() {
        assertEquals(
            "E-AC-3 · Dolby Atmos",
            formatMpvAudioCodec("eac3", "Dolby Digital Plus + Dolby Atmos")
        )
        assertEquals(
            "TrueHD · Dolby Atmos",
            formatMpvAudioCodec("truehd", "Dolby TrueHD + Dolby Atmos")
        )
        assertEquals("eac3", formatMpvAudioCodec("eac3", null))
    }
}
