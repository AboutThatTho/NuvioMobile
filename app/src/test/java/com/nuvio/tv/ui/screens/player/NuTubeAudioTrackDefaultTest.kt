package com.nuvio.tv.ui.screens.player

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import com.nuvio.tv.youtube.YouTubeSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NuTubeAudioTrackDefaultTest {

    private val fullSurroundCaps = NuTubeAudioTrackDefault.OutputCapabilities(
        maxChannels = 8,
        supportsEac3 = true,
        supportsAc3 = true,
        allowSurround = true
    )

    private val ac3OnlyCaps = NuTubeAudioTrackDefault.OutputCapabilities(
        maxChannels = 6,
        supportsEac3 = false,
        supportsAc3 = true,
        allowSurround = true
    )

    private val pcmSurroundOnlyCaps = NuTubeAudioTrackDefault.OutputCapabilities(
        maxChannels = 6,
        supportsEac3 = false,
        supportsAc3 = false,
        allowSurround = true
    )

    private val stereoOnlyCaps = NuTubeAudioTrackDefault.OutputCapabilities(
        maxChannels = 2,
        supportsEac3 = false,
        supportsAc3 = false,
        allowSurround = false
    )

    private fun track(
        index: Int,
        id: String,
        mime: String,
        codecs: String,
        channels: Int,
        lang: String = "en",
        label: String = "English · original",
        bitrate: Int = 384_000,
        roleFlags: Int = C.ROLE_FLAG_MAIN,
        supported: Boolean = true,
        selected: Boolean = false
    ) = NuTubeAudioTrackDefault.Candidate(
        index = index,
        trackId = id,
        language = lang,
        label = label,
        sampleMimeType = mime,
        codecs = codecs,
        channelCount = channels,
        bitrate = bitrate,
        roleFlags = roleFlags,
        selectionFlags = if (selected) C.SELECTION_FLAG_DEFAULT else 0,
        isSupported = supported,
        isSelected = selected
    )

    @Test
    fun `auto preference leaves player selection unchanged`() {
        val tracks = listOf(
            track(0, "140", MimeTypes.AUDIO_AAC, "mp4a.40.2", 2, bitrate = 128_000, selected = true),
            track(1, "328", MimeTypes.AUDIO_E_AC3, "ec-3", 6)
        )
        assertNull(NuTubeAudioTrackDefault.pickPreferredIndex(tracks, YouTubeSettings.AUDIO_AUTO, fullSurroundCaps))
    }

    @Test
    fun `prefer 5_1 ranks DDP above DD above AAC 5_1`() {
        val tracks = listOf(
            track(0, "140", MimeTypes.AUDIO_AAC, "mp4a.40.2", 2, bitrate = 128_000, selected = true),
            track(1, "258", MimeTypes.AUDIO_AAC, "mp4a.40.2", 6),
            track(2, "380", MimeTypes.AUDIO_AC3, "ac-3", 6),
            track(3, "328", MimeTypes.AUDIO_E_AC3, "ec-3", 6)
        )
        assertEquals(3, NuTubeAudioTrackDefault.pickPreferredIndex(tracks, YouTubeSettings.AUDIO_SURROUND_51, fullSurroundCaps))
        assertEquals(2, NuTubeAudioTrackDefault.pickPreferredIndex(tracks, YouTubeSettings.AUDIO_SURROUND_51, ac3OnlyCaps))
        assertEquals(1, NuTubeAudioTrackDefault.pickPreferredIndex(tracks, YouTubeSettings.AUDIO_SURROUND_51, pcmSurroundOnlyCaps))
        assertNull(NuTubeAudioTrackDefault.pickPreferredIndex(tracks, YouTubeSettings.AUDIO_SURROUND_51, stereoOnlyCaps))
    }

    @Test
    fun `prefer DDP favors E-AC-3 5_1 over E-AC-3 2_0 and falls back to AC-3`() {
        val withEac3StereoAndAc3Surround = listOf(
            track(0, "140", MimeTypes.AUDIO_AAC, "mp4a.40.2", 2, selected = true),
            track(1, "380", MimeTypes.AUDIO_AC3, "ac-3", 6),
            track(2, "328-stereo", MimeTypes.AUDIO_E_AC3, "ec-3", 2)
        )
        assertEquals(2, NuTubeAudioTrackDefault.pickPreferredIndex(withEac3StereoAndAc3Surround, YouTubeSettings.AUDIO_DDP, fullSurroundCaps))
        assertEquals(1, NuTubeAudioTrackDefault.pickPreferredIndex(withEac3StereoAndAc3Surround, YouTubeSettings.AUDIO_DDP, ac3OnlyCaps))
        assertNull(NuTubeAudioTrackDefault.pickPreferredIndex(withEac3StereoAndAc3Surround, YouTubeSettings.AUDIO_DDP, stereoOnlyCaps))
    }

    @Test
    fun `prefer DD favors AC-3 over E-AC-3 and skips unsupported renderers`() {
        val tracks = listOf(
            track(0, "140", MimeTypes.AUDIO_AAC, "mp4a.40.2", 2, selected = true),
            track(1, "380", MimeTypes.AUDIO_AC3, "ac-3", 6, supported = false),
            track(2, "328", MimeTypes.AUDIO_E_AC3, "ec-3", 6, supported = true)
        )
        assertEquals(2, NuTubeAudioTrackDefault.pickPreferredIndex(tracks, YouTubeSettings.AUDIO_DD, fullSurroundCaps))

        val bothSupported = listOf(
            track(0, "140", MimeTypes.AUDIO_AAC, "mp4a.40.2", 2, selected = true),
            track(1, "380", MimeTypes.AUDIO_AC3, "ac-3", 6, supported = true),
            track(2, "328", MimeTypes.AUDIO_E_AC3, "ec-3", 6, supported = true)
        )
        assertEquals(1, NuTubeAudioTrackDefault.pickPreferredIndex(bothSupported, YouTubeSettings.AUDIO_DD, fullSurroundCaps))
    }

    @Test
    fun `never switches away from original language to a dubbed or descriptive 5_1 track`() {
        val tracks = listOf(
            track(0, "140", MimeTypes.AUDIO_AAC, "mp4a.40.2", 2, lang = "pt-BR", label = "Portuguese · original", selected = true),
            track(1, "328", MimeTypes.AUDIO_E_AC3, "ec-3", 6, lang = "en-US", label = "English · dubbed", roleFlags = C.ROLE_FLAG_DUB),
            track(2, "380", MimeTypes.AUDIO_AC3, "ac-3", 6, lang = "pt-BR", label = "Portuguese · audio description", roleFlags = C.ROLE_FLAG_DESCRIBES_VIDEO)
        )
        assertNull(NuTubeAudioTrackDefault.pickPreferredIndex(tracks, YouTubeSettings.AUDIO_SURROUND_51, fullSurroundCaps))
    }

    @Test
    fun `prefers non-DRC over DRC when codec and channel count match`() {
        val tracks = listOf(
            track(0, "140", MimeTypes.AUDIO_AAC, "mp4a.40.2", 2, selected = true),
            track(1, "328-drc", MimeTypes.AUDIO_E_AC3, "ec-3", 6, bitrate = 384_000),
            track(2, "328", MimeTypes.AUDIO_E_AC3, "ec-3", 6, bitrate = 384_000)
        )
        assertEquals(2, NuTubeAudioTrackDefault.pickPreferredIndex(tracks, YouTubeSettings.AUDIO_SURROUND_51, fullSurroundCaps))
    }
}
