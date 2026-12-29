package com.nuvio.tv.core.player

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.nuvio.tv.data.local.AudioTranscodeCodec
import com.nuvio.tv.data.local.AudioTranscodingMode
import com.nuvio.tv.data.local.PlayerSettings

/** Resolved runtime policy for selective FFmpeg audio transcoding. */
internal data class AudioTranscodingPlan(
    val mode: AudioTranscodingMode = AudioTranscodingMode.OFF,
    val transcodeMimes: Set<String> = emptySet(),
    val forceAc3Capabilities: Boolean = false,
    val preferEac3: Boolean = false,
    val limitEac3ToFiveOne: Boolean = false
) {
    val isActive: Boolean
        get() = mode != AudioTranscodingMode.OFF && transcodeMimes.isNotEmpty()

    val targetMimeType: String?
        get() = when {
            !isActive -> null
            preferEac3 -> MimeTypes.AUDIO_E_AC3
            else -> MimeTypes.AUDIO_AC3
        }

    companion object {
        val INACTIVE = AudioTranscodingPlan()
    }
}

/** Maps user selective transcoding settings to runtime MIME sets and eligibility checks. */
internal object AudioTranscodingPolicy {

    fun resolve(
        settings: PlayerSettings,
        isBluetooth: Boolean,
        eac3EncoderAvailable: Boolean,
        retryEac3AtFiveOne: Boolean = false
    ): AudioTranscodingPlan {
        if (isBluetooth || settings.decoderPriority == 0) {
            return AudioTranscodingPlan.INACTIVE
        }
        val mode = settings.audioTranscodingMode
        if (mode == AudioTranscodingMode.OFF) {
            return AudioTranscodingPlan.INACTIVE
        }
        if (mode == AudioTranscodingMode.EAC3 && !eac3EncoderAvailable) {
            return AudioTranscodingPlan.INACTIVE
        }
        val selectedCodecs = settings.activeAudioTranscodingCodecs
        val mimes = mimeTypesFor(selectedCodecs, targetMode = mode)
        if (mimes.isEmpty()) {
            return AudioTranscodingPlan.INACTIVE
        }
        val preferEac3 = mode == AudioTranscodingMode.EAC3
        return AudioTranscodingPlan(
            mode = mode,
            transcodeMimes = mimes,
            forceAc3Capabilities = mode == AudioTranscodingMode.AC3,
            preferEac3 = preferEac3,
            limitEac3ToFiveOne = preferEac3 && (settings.limitEac3ToFiveOne || retryEac3AtFiveOne)
        )
    }

    fun mimeTypesFor(
        codecs: Set<AudioTranscodeCodec>,
        targetMode: AudioTranscodingMode
    ): Set<String> {
        if (targetMode == AudioTranscodingMode.OFF || codecs.isEmpty()) return emptySet()
        return buildSet {
            for (codec in codecs) {
                when (codec) {
                    AudioTranscodeCodec.TRUEHD -> add(MimeTypes.AUDIO_TRUEHD)
                    AudioTranscodeCodec.DTS -> {
                        add(MimeTypes.AUDIO_DTS)
                        add(MimeTypes.AUDIO_DTS_EXPRESS)
                    }
                    AudioTranscodeCodec.DTS_HD -> {
                        add(MimeTypes.AUDIO_DTS_HD)
                        add(MimeTypes.AUDIO_DTS_X)
                    }
                    AudioTranscodeCodec.EAC3 -> {
                        // Never re-encode E-AC-3 / E-AC-3 JOC Atmos when targeting E-AC-3.
                        if (targetMode == AudioTranscodingMode.AC3) {
                            add(MimeTypes.AUDIO_E_AC3)
                            add(MimeTypes.AUDIO_E_AC3_JOC)
                        }
                    }
                    AudioTranscodeCodec.OTHER_MULTICHANNEL -> {
                        add(MimeTypes.AUDIO_AAC)
                        add(MimeTypes.AUDIO_FLAC)
                        add(MimeTypes.AUDIO_OPUS)
                        add(MimeTypes.AUDIO_VORBIS)
                    }
                }
            }
        }
    }

    fun shouldTranscodeFormat(plan: AudioTranscodingPlan, format: Format?): Boolean {
        if (!plan.isActive || format == null) return false
        val mime = format.sampleMimeType ?: return false
        if (mime == MimeTypes.AUDIO_AC3) return false
        if (plan.preferEac3 && (mime == MimeTypes.AUDIO_E_AC3 || mime == MimeTypes.AUDIO_E_AC3_JOC)) {
            return false
        }
        if (mime !in plan.transcodeMimes) return false
        val isDtsOrTrueHd = mime == MimeTypes.AUDIO_DTS ||
            mime == MimeTypes.AUDIO_DTS_EXPRESS ||
            mime == MimeTypes.AUDIO_DTS_HD ||
            mime == MimeTypes.AUDIO_DTS_X ||
            mime == MimeTypes.AUDIO_TRUEHD
        return format.channelCount > 2 || format.channelCount <= 0 || isDtsOrTrueHd
    }

    /**
     * Going from [previous] to [next] while [playing] is heard needs the player built again: a decoder keeps the output
     * it was made with, so sound that was being converted, or is about to be, went on as it was.
     */
    fun needsNewPlayer(previous: AudioTranscodingPlan, next: AudioTranscodingPlan, playing: Format?): Boolean =
        previous.forceAc3Capabilities != next.forceAc3Capabilities ||
            previous != next && (shouldTranscodeFormat(previous, playing) || shouldTranscodeFormat(next, playing))

    fun preferredOutputFormats(plan: AudioTranscodingPlan, inputFormat: Format): List<Format> {
        if (!shouldTranscodeFormat(plan, inputFormat)) return emptyList()
        return if (plan.preferEac3) {
            val preferredChannels = if (inputFormat.channelCount == 8 && !plan.limitEac3ToFiveOne) 8 else 6
            buildList {
                add(
                    Format.Builder()
                        .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
                        .setChannelCount(preferredChannels)
                        .setSampleRate(48_000)
                        .build()
                )
                if (preferredChannels == 8) {
                    add(
                        Format.Builder()
                            .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
                            .setChannelCount(6)
                            .setSampleRate(48_000)
                            .build()
                    )
                }
            }
        } else {
            val sampleRate = when (inputFormat.sampleRate) {
                32_000, 44_100, 48_000 -> inputFormat.sampleRate
                else -> 48_000
            }
            listOf(
                Format.Builder()
                    .setSampleMimeType(MimeTypes.AUDIO_AC3)
                    .setChannelCount(6)
                    .setSampleRate(sampleRate)
                    .build()
            )
        }
    }
}
