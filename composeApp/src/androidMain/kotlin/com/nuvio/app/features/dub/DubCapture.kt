package com.nuvio.app.features.dub

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val TAG = "NuvioDubCapture"

/**
 * Reads the video's sound ahead of where you're watching: a second, silent ExoPlayer that only
 * decodes audio, as fast as it can, and hands it over as 16 kHz mono with its media time. It
 * holds back (and stops downloading) whenever [wantMore] says it's far enough ahead.
 */
internal class DubCapture(
    private val context: Context,
    private val url: String,
    private val headers: Map<String, String>,
    private val audioLanguage: String?,
    private val wantMore: () -> Boolean,
    private val onAudio: (startUs: Long, samples: FloatArray) -> Unit,
    private val onEnded: () -> Unit,
    private val onFailed: (String) -> Unit,
    /** English subtitle lines as the reader reaches them: media time (µs) and text (null = none showing). */
    private val onSubtitle: (Long, String?) -> Unit = { _, _ -> },
) {
    private val thread = HandlerThread("NuvioDubCapture").apply { start() }
    private val handler = Handler(thread.looper)
    private var player: ExoPlayer? = null
    @Volatile private var released = false
    /** The file has an English subtitle track, used as the script. */
    @Volatile var hasEnglishSubtitles = false
        private set

    fun start(positionMs: Long) = handler.post {
        if (released) return@post
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setDefaultRequestProperties(headers)
        headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.let { http.setUserAgent(it.value) }
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                CaptureSink(DefaultAudioSink.Builder(context).build())
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        val selector = DefaultTrackSelector(context)
        // English subtitles in the file make a better script than translating by ear.
        val builder = selector.buildUponParameters()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .setPreferredTextLanguage("en")
            .setIgnoredTextSelectionFlags(C.SELECTION_FLAG_FORCED)
        audioLanguage?.takeIf { it.isNotBlank() }?.let { builder.setPreferredAudioLanguage(it) }
        selector.setParameters(builder.build())
        val exo = ExoPlayer.Builder(context, renderers)
            .setLooper(thread.looper)
            .setTrackSelector(selector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
            .build()
        exo.volume = 0f
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                Log.i(TAG, "Reader state $state")
                if (state == Player.STATE_ENDED) onEnded()
            }

            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                val text = cueGroup.cues
                    // Positioned cues are mostly signs and titles, not dialogue.
                    .filter { cue -> cue.text != null && !(cue.position != androidx.media3.common.text.Cue.DIMEN_UNSET && cue.line != androidx.media3.common.text.Cue.DIMEN_UNSET && cue.line < 0.6f) }
                    .joinToString(" ") { it.text.toString() }
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .ifBlank { null }
                onSubtitle(cueGroup.presentationTimeUs, text)
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                val english = tracks.groups.any { group ->
                    group.type == C.TRACK_TYPE_TEXT && group.isSelected &&
                        (0 until group.length).any { i -> group.getTrackFormat(i).language?.lowercase()?.startsWith("en") == true }
                }
                hasEnglishSubtitles = english
                Log.i(TAG, "Tracks: english subtitles=$english, audio=" + tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }.joinToString { g -> g.getTrackFormat(0).let { f -> "${f.language}/${f.sampleMimeType}/${f.channelCount}ch" } })
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "Capture failed: ${error.errorCodeName}", error)
                onFailed(error.errorCodeName)
            }
        })
        val item = MediaItem.Builder().setUri(url).apply {
            if (url.substringBefore('?').endsWith(".m3u8", true)) setMimeType(MimeTypes.APPLICATION_M3U8)
        }.build()
        Log.i(TAG, "Reading ahead from ${positionMs / 1000}s (audio=${audioLanguage ?: "default"})")
        exo.setMediaItem(item, positionMs.coerceAtLeast(0L))
        exo.prepare()
        exo.playWhenReady = true
        player = exo
    }

    /** Starts reading again from [positionMs] (after a seek). */
    fun seek(positionMs: Long) = handler.post {
        player?.seekTo(positionMs.coerceAtLeast(0L))
        player?.playWhenReady = true
    }

    fun release() {
        released = true
        handler.post {
            runCatching { player?.release() }
            player = null
            thread.quitSafely()
        }
    }

    /**
     * Takes the decoded sound instead of playing it. Its clock is simply how far it has read, so
     * the player runs at decoding speed; refusing a buffer holds everything back.
     */
    private inner class CaptureSink(sink: AudioSink) : ForwardingAudioSink(sink) {
        private var channels = 2
        private var rate = 48_000
        private var float = false
        private var offsetUs = 0L
        private var endUs = AudioSink.CURRENT_POSITION_NOT_SET
        private var ended = false
        private var chunk = FloatArray(0)
        private var chunkFrames = 0
        private var chunkStartUs = Long.MIN_VALUE
        private val clock = com.nuvio.app.features.audiosync.PcmTimestampTracker()

        override fun supportsFormat(format: Format): Boolean = isPcm(format)

        override fun getFormatSupport(format: Format): Int =
            if (isPcm(format)) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED

        private fun isPcm(format: Format) = format.sampleMimeType == MimeTypes.AUDIO_RAW &&
            (format.pcmEncoding == C.ENCODING_PCM_16BIT || format.pcmEncoding == C.ENCODING_PCM_FLOAT)

        override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
            channels = inputFormat.channelCount.coerceAtLeast(1)
            rate = inputFormat.sampleRate.coerceAtLeast(8_000)
            float = inputFormat.pcmEncoding == C.ENCODING_PCM_FLOAT
            chunk = FloatArray(rate) // one second at a time
            chunkFrames = 0
            chunkStartUs = Long.MIN_VALUE
        }

        override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
            offsetUs = outputStreamOffsetUs
            clock.reset()
        }

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            if (!wantMore()) return false
            val data = buffer.duplicate().order(ByteOrder.nativeOrder())
            val bytesPerFrame = channels * (if (float) 4 else 2)
            val frames = data.remaining() / bytesPerFrame
            if (frames <= 0) {
                buffer.position(buffer.limit())
                return true
            }
            val startUs = clock.resolve(presentationTimeUs - offsetUs, frames, rate)
            if (chunkFrames > 0 && kotlin.math.abs(startUs - expectedUs()) > 60_000L) flushChunk()
            for (i in 0 until frames) {
                var sum = 0f
                for (c in 0 until channels) sum += if (float) data.float else data.short / 32768f
                // Mostly the centre, where the voices are: the plain mix of all channels.
                if (chunkFrames == 0) chunkStartUs = startUs + i * 1_000_000L / rate
                chunk[chunkFrames++] = sum / channels
                if (chunkFrames == chunk.size) flushChunk()
            }
            buffer.position(buffer.limit())
            endUs = presentationTimeUs + frames * 1_000_000L / rate
            return true
        }

        private fun expectedUs() = chunkStartUs + chunkFrames * 1_000_000L / rate

        private fun flushChunk() {
            if (chunkFrames == 0) return
            val mono = chunk.copyOf(chunkFrames)
            val start = chunkStartUs
            chunkFrames = 0
            onAudio(start, DubDsp.resample(mono, rate, DubEngine.RATE))
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long = endUs

        override fun hasPendingData(): Boolean = false
        override fun isEnded(): Boolean = ended

        override fun playToEndOfStream() {
            flushChunk()
            ended = true
        }

        override fun play() = Unit
        override fun pause() = Unit
        override fun handleDiscontinuity() = Unit

        override fun flush() {
            clock.reset()
            chunkFrames = 0
            chunkStartUs = Long.MIN_VALUE
            endUs = AudioSink.CURRENT_POSITION_NOT_SET
            ended = false
        }

        override fun reset() {
            flush()
        }
    }
}
