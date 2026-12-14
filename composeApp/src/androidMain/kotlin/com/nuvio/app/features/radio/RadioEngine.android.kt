package com.nuvio.app.features.radio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.extractor.metadata.icy.IcyHeaders
import androidx.media3.extractor.metadata.icy.IcyInfo
import com.nuvio.app.features.player.AndroidPlayerNowPlayingController
import com.nuvio.app.features.player.PlayerNowPlayingInfo
import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "NuvioRadio"

/**
 * The radio player on Android: ExoPlayer for the stream (Icecast / Shoutcast / HLS), the
 * song titles stations send (ICY), a lock-screen / notification control, and a tap on the
 * decoded sound that measures the music for the animations and the lights. The tap reads the
 * app's own audio, so it needs no microphone permission.
 */
internal object AndroidRadio : RadioEngine {
    private val main = Handler(Looper.getMainLooper())
    private val artwork = Executors.newSingleThreadExecutor { Thread(it, "NuvioRadioArt").apply { isDaemon = true } }
    private lateinit var appContext: Context
    private var player: ExoPlayer? = null
    private var session: AndroidPlayerNowPlayingController? = null
    private var station: RadioStation? = null
    private var retried = false
    private val analyzer = RadioAnalyzer()

    fun initialize(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        Radio.homeCountry = Locale.getDefault().country.orEmpty()
        Radio.install(this)
    }

    override fun play(station: RadioStation) = onMain {
        this.station = station
        retried = false
        val exo = player ?: build().also { player = it }
        exo.setMediaItem(mediaItem(station))
        exo.prepare()
        exo.playWhenReady = true
        controls().updateMetadata(PlayerNowPlayingInfo(title = station.title, subtitle = "Live radio", artworkUrl = station.favicon.takeIf { it.startsWith("http") }))
        loadPalette(station)
    }

    override fun pause() = onMain { player?.pause() }

    override fun resume() = onMain {
        val exo = player ?: return@onMain
        // Live radio: pick up where the broadcast is now, not where it was paused.
        if (exo.playbackState == Player.STATE_IDLE || exo.playbackState == Player.STATE_ENDED) exo.prepare()
        if (exo.isCurrentMediaItemLive) exo.seekToDefaultPosition()
        exo.play()
    }

    override fun stop() = onMain {
        station = null
        player?.release()
        player = null
        session?.release()
        session = null
        analyzer.reset()
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    private fun mediaItem(station: RadioStation): MediaItem {
        val url = station.url.trim()
        val builder = MediaItem.Builder().setUri(url)
        if (station.hls == 1 || url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        return builder.build()
    }

    private fun build(): ExoPlayer {
        val renderers = object : DefaultRenderersFactory(appContext) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setAudioProcessors(arrayOf(TeeAudioProcessor(analyzer)))
                    .build()
        }
        return ExoPlayer.Builder(appContext, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .also { it.addListener(listener) }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            Radio.report { it.copy(playing = isPlaying, buffering = !isPlaying && player?.playbackState == Player.STATE_BUFFERING, error = if (isPlaying) null else it.error) }
            if (!isPlaying) analyzer.quiet()
            sync()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            Radio.report { it.copy(buffering = playbackState == Player.STATE_BUFFERING && player?.playWhenReady == true) }
            sync()
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Station failed: ${error.errorCodeName}", error)
            val current = station
            // One quiet retry: many stations drop a connection now and then.
            if (current != null && !retried) {
                retried = true
                main.postDelayed({ if (station === current) player?.let { it.setMediaItem(mediaItem(current)); it.prepare(); it.play() } }, 1_500L)
                return
            }
            Radio.report { it.copy(playing = false, buffering = false, error = "This station isn't responding · try another") }
            sync()
        }

        override fun onMetadata(metadata: Metadata) {
            for (i in 0 until metadata.length()) {
                when (val entry = metadata.get(i)) {
                    is IcyInfo -> entry.title?.trim()?.takeIf { it.isNotBlank() && it != "-" }?.let { song ->
                        Radio.report { it.copy(song = song) }
                        station?.let { s -> controls().updateMetadata(PlayerNowPlayingInfo(title = s.title, subtitle = song, artworkUrl = s.favicon.takeIf { u -> u.startsWith("http") })) }
                    }
                    is IcyHeaders -> Unit
                }
            }
        }
    }

    private fun controls(): AndroidPlayerNowPlayingController =
        session ?: AndroidPlayerNowPlayingController(
            appContext,
            AndroidPlayerNowPlayingController.PlaybackControls(
                play = { Radio.now.value?.let { if (!it.playing) Radio.togglePause() } },
                pause = { Radio.now.value?.let { if (it.playing) Radio.togglePause() } },
                seekTo = {},
                seekBy = {},
            ),
        ).also { session = it }

    private fun sync() {
        val exo = player ?: return
        session?.syncPlayback(
            PlayerPlaybackSnapshot(
                isLoading = exo.playbackState == Player.STATE_BUFFERING,
                isPlaying = exo.isPlaying,
                isSeekable = false,
            ),
        )
    }

    // ------------------------------------------------------------------ colours from the logo

    private fun loadPalette(station: RadioStation) {
        val url = station.favicon.takeIf { it.startsWith("http") } ?: return
        artwork.execute {
            val colors = runCatching { download(url)?.let(::paletteOf) }.getOrNull().orEmpty()
            if (colors.isNotEmpty()) main.post { if (this.station?.id == station.id) Radio.report { it.copy(palette = colors) } }
        }
    }

    private fun download(url: String): Bitmap? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "NuvioThor/1.0")
        }
        return try {
            if (connection.responseCode !in 200..299) return null
            val bytes = connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8_192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > 1_500_000) return null
                }
                out.toByteArray()
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > 128) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } finally {
            connection.disconnect()
        }
    }

    /** Up to three vivid, different colours from the logo, most present first. */
    private fun paletteOf(bitmap: Bitmap): List<Int> {
        val small = Bitmap.createScaledBitmap(bitmap, 48, 48, true)
        val bins = 18
        val weight = FloatArray(bins)
        val sat = FloatArray(bins)
        val hsv = FloatArray(3)
        for (y in 0 until small.height) for (x in 0 until small.width) {
            val p = small.getPixel(x, y)
            if ((p ushr 24) < 160) continue
            android.graphics.Color.colorToHSV(p, hsv)
            if (hsv[1] < 0.25f || hsv[2] < 0.2f) continue
            val bin = ((hsv[0] / 360f) * bins).toInt().coerceIn(0, bins - 1)
            val w = hsv[1] * hsv[2]
            weight[bin] += w
            sat[bin] += hsv[1] * w
        }
        val picked = ArrayList<Int>()
        val order = weight.indices.sortedByDescending { weight[it] }
        val total = weight.sum().coerceAtLeast(1f)
        for (bin in order) {
            if (weight[bin] / total < 0.04f || picked.size == 3) break
            if (picked.any { other -> minOf((bin - other + bins) % bins, (other - bin + bins) % bins) < 2 }) continue
            picked += bin
        }
        if (picked.isEmpty()) return emptyList()
        val colors = picked.map { bin ->
            val s = (sat[bin] / weight[bin]).coerceIn(0.65f, 0.95f)
            RadioLook.hsv((bin + 0.5f) * 360f / bins, s, 1f)
        }
        // Fewer than three: fill with neighbours of the main colour, so animations still have range.
        val main = (picked[0] + 0.5f) * 360f / bins
        return (colors + listOf(RadioLook.hsv((main + 35f) % 360f, 0.8f, 1f), RadioLook.hsv((main + 320f) % 360f, 0.7f, 1f))).take(3)
    }
}

/**
 * Measures the music as it's decoded: 32 bands across the spectrum, loudness, and beats.
 * Published a moment later, matching when the sound actually leaves the speakers.
 */
private class RadioAnalyzer : TeeAudioProcessor.AudioBufferSink {
    private val size = 1024
    private val window = FloatArray(size) { (0.5 - 0.5 * cos(2 * PI * it / (size - 1))).toFloat() }
    private val samples = FloatArray(size)
    private var filled = 0
    private var sinceLast = 0
    private var sampleRate = 44_100
    private var channels = 2
    private var encoding = C.ENCODING_PCM_16BIT
    private val re = FloatArray(size)
    private val im = FloatArray(size)
    private val smooth = FloatArray(RadioSpectrum.BANDS)
    private val peak = FloatArray(RadioSpectrum.BANDS) { 1e-3f }
    private var loudPeak = 1e-3f
    private val bassHistory = ArrayDeque<Float>()
    private var lastBeatAt = 0L
    private var beats = 0L
    private var beat = 0f
    private val publisher = Handler(Looper.getMainLooper())
    @Volatile private var generation = 0

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        sampleRate = sampleRateHz.coerceAtLeast(8_000)
        channels = channelCount.coerceAtLeast(1)
        this.encoding = encoding
        filled = 0
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        val data = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val bytesPer = when (encoding) {
            C.ENCODING_PCM_FLOAT -> 4
            C.ENCODING_PCM_16BIT -> 2
            else -> return
        }
        val frame = bytesPer * channels
        val hop = size / 2
        while (data.remaining() >= frame) {
            var sum = 0f
            for (c in 0 until channels) {
                sum += if (bytesPer == 2) data.short / 32768f else data.float
            }
            samples[filled % size] = sum / channels
            filled++
            sinceLast++
            if (filled >= size && sinceLast >= hop) {
                sinceLast = 0
                analyze()
            }
        }
    }

    fun reset() {
        generation++
        filled = 0
        bassHistory.clear()
        smooth.fill(0f)
        Radio.reportSpectrum(RadioSpectrum())
    }

    fun quiet() {
        generation++
        publisher.postDelayed({ Radio.reportSpectrum(RadioSpectrum(beats = beats)) }, 250L)
    }

    private fun analyze() {
        val start = filled % size
        for (i in 0 until size) {
            re[i] = samples[(start + i) % size] * window[i]
            im[i] = 0f
        }
        fft(re, im)
        val nyquist = sampleRate / 2f
        val binHz = sampleRate.toFloat() / size
        val low = 40f
        val high = min(16_000f, nyquist * 0.95f)
        val bands = FloatArray(RadioSpectrum.BANDS)
        var bassEnergy = 0f
        var total = 0f
        for (b in 0 until RadioSpectrum.BANDS) {
            val f0 = low * (high / low).pow(b / RadioSpectrum.BANDS.toFloat())
            val f1 = low * (high / low).pow((b + 1) / RadioSpectrum.BANDS.toFloat())
            val i0 = (f0 / binHz).toInt().coerceIn(1, size / 2 - 1)
            val i1 = max(i0 + 1, (f1 / binHz).toInt().coerceIn(1, size / 2))
            var energy = 0f
            for (i in i0 until i1) energy += re[i] * re[i] + im[i] * im[i]
            energy /= (i1 - i0)
            total += energy
            if (f1 <= 160f) bassEnergy += energy
            // Each band against its own recent peak, on a log scale: quiet stations still move.
            val db = 10f * (ln(energy + 1e-9f) / ln(10f))
            peak[b] = max(peak[b] * 0.995f, db)
            val v = ((db - (peak[b] - 38f)) / 38f).coerceIn(0f, 1f)
            smooth[b] = if (v > smooth[b]) smooth[b] + (v - smooth[b]) * 0.65f else smooth[b] + (v - smooth[b]) * 0.18f
            bands[b] = smooth[b]
        }
        val loud = sqrt(total)
        loudPeak = max(loudPeak * 0.997f, loud)
        val level = (loud / loudPeak).coerceIn(0f, 1f)

        // A beat: bass well above its average over the last second.
        val now = SystemClock.uptimeMillis()
        val average = if (bassHistory.isEmpty()) bassEnergy else bassHistory.average().toFloat()
        bassHistory.addLast(bassEnergy)
        while (bassHistory.size > 43) bassHistory.removeFirst()
        beat *= 0.8f
        if (bassHistory.size > 10 && bassEnergy > average * 1.45f && bassEnergy > 1e-4f && now - lastBeatAt > 280L) {
            lastBeatAt = now
            beats++
            beat = 1f
        }
        val spectrum = RadioSpectrum(
            bands = bands.toList(),
            bass = bands.copyOfRange(0, 6).average().toFloat(),
            mid = bands.copyOfRange(6, 19).average().toFloat(),
            treble = bands.copyOfRange(19, RadioSpectrum.BANDS).average().toFloat(),
            level = level,
            beat = beat,
            beats = beats,
        )
        val stamp = generation
        // The sound reaches the speakers a little after it's decoded.
        publisher.postAtTime({ if (stamp == generation) Radio.reportSpectrum(spectrum) }, now + 180L)
    }

    /** In-place radix-2 FFT. */
    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2 * PI / len
            val wr = cos(angle).toFloat()
            val wi = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f
                var ci = 0f
                for (k in 0 until len / 2) {
                    val ar = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val ai = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k + len / 2] = re[i + k] - ar
                    im[i + k + len / 2] = im[i + k] - ai
                    re[i + k] += ar
                    im[i + k] += ai
                    val nr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }
}
