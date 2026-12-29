package com.nuvio.tv.ui.screens.player

import androidx.media3.common.PlaybackException
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegDecoderException
import com.nuvio.tv.core.player.AudioTranscodingPlan

/** Guards E-AC-3 and selective transcoding APIs on the bundled FFmpeg audio renderer AAR. */
internal object Eac3TranscodingSupport {
    private val setDeniedMimesMethod by lazy {
        runCatching {
            FfmpegAudioRenderer::class.java.getMethod("setDeniedTranscodeMimes", Set::class.java)
        }.getOrNull()
    }

    private val setPreferEac3Method by lazy {
        runCatching {
            FfmpegAudioRenderer::class.java.getMethod(
                "setPreferEac3Transcoding",
                Boolean::class.javaPrimitiveType
            )
        }.getOrNull()
    }

    private val setForceFiveOneMethod by lazy {
        runCatching {
            FfmpegAudioRenderer::class.java.getMethod(
                "setForceEac3FiveOne",
                Boolean::class.javaPrimitiveType
            )
        }.getOrNull()
    }

    private val layoutMismatchMethod by lazy {
        runCatching {
            FfmpegDecoderException::class.java.getMethod("isEac3LayoutMismatch")
        }.getOrNull()
    }

    val available: Boolean by lazy {
        setDeniedMimesMethod != null && setPreferEac3Method != null && setForceFiveOneMethod != null
    }

    fun isLayoutMismatch(error: PlaybackException): Boolean {
        if (error.errorCode != PlaybackException.ERROR_CODE_DECODING_FAILED) return false
        var current: Throwable? = error
        while (current != null) {
            if (current is FfmpegDecoderException) {
                return runCatching { layoutMismatchMethod?.invoke(current) == true }.getOrDefault(false)
            }
            current = current.cause
        }
        return false
    }

    fun applyPlan(renderer: FfmpegAudioRenderer, plan: AudioTranscodingPlan) {
        val hasSelectiveApi = setDeniedMimesMethod != null
        if (hasSelectiveApi) {
            // Selective mode uses deniedTranscodeMimes so unselected codecs keep native passthrough.
            renderer.setForceOpticalPassthrough(false)
            runCatching { setDeniedMimesMethod?.invoke(renderer, plan.transcodeMimes) }
            runCatching { setPreferEac3Method?.invoke(renderer, plan.preferEac3) }
            runCatching { setForceFiveOneMethod?.invoke(renderer, plan.limitEac3ToFiveOne) }
        } else {
            renderer.setForceOpticalPassthrough(plan.isActive && !plan.preferEac3)
        }
    }
}
