package com.nuvio.app.features.dub

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiser
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserGtcrnModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserModelConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.nuvio.app.features.player.dualscreen.DualScreenBridge
import com.nuvio.app.features.player.dualscreen.DualScreenPlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val TAG = "NuvioDub"

/**
 * AI English dub, entirely on the Thor and free: as a video plays, it reads the sound ahead,
 * finds each line, translates it to English, tells the speakers apart, and speaks every line in
 * English with that character's own voice (copied from their lines, emotion included), timed to
 * the original and mixed in place of the original voice, keeping music and effects.
 *
 * Works with ExoPlayer, on videos (not live channels).
 */
internal object DubEngine {
    const val RATE = 16_000

    enum class Phase { Off, NeedsModels, Downloading, Loading, Preparing, Dubbing, CatchingUp, NeedsExoPlayer, NotForLive, Error }

    enum class Quality(val label: String, val steps: Int) {
        Fast("Fast", 2),
        Natural("Natural", 4),
    }

    data class Status(
        val phase: Phase = Phase.Off,
        val message: String = "",
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = DubModels.totalBytes,
        /** How far ahead of you the English is ready, in seconds. */
        val aheadSeconds: Int = 0,
        val lines: Int = 0,
        val voices: Int = 0,
        /** The latest line, in English (shown on the bottom screen). */
        val lastLine: String? = null,
        /** Lines heard, dubbed, and skipped because they came up before they were ready. */
        val heard: Int = 0,
        val late: Int = 0,
        /** "English subtitles" or "AI translation". */
        val script: String? = null,
        /** Average time to make one line, in ms. */
        val msPerLine: Int = 0,
        /** The player the dub is mixed into. */
        val output: String? = null,
    )

    private const val PREFS = "nuvio_dub"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val downloader = Executors.newSingleThreadExecutor { Thread(it, "NuvioDubDownload").apply { isDaemon = true } }
    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences

    private val mutableEnabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = mutableEnabled.asStateFlow()
    private val mutableQuality = MutableStateFlow(Quality.Fast)
    val quality: StateFlow<Quality> = mutableQuality.asStateFlow()
    private val mutableStatus = MutableStateFlow(Status())
    val status: StateFlow<Status> = mutableStatus.asStateFlow()
    /** Shown once: what it downloads and what it costs. */
    private val mutableIntro = MutableStateFlow(false)
    val intro: StateFlow<Boolean> = mutableIntro.asStateFlow()

    @Volatile private var downloading = false
    @Volatile private var cancelDownload = false
    private var session: DubSession? = null

    fun initialize(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mutableEnabled.value = prefs.getBoolean("enabled", false)
        mutableQuality.value = Quality.entries.firstOrNull { it.name == prefs.getString("quality", null) } ?: Quality.Fast
        scope.launch { DualScreenBridge.state.collect { follow(it) } }
    }

    fun setEnabled(on: Boolean) {
        if (on && !prefs.getBoolean("intro_seen", false)) {
            mutableIntro.value = true
            return
        }
        mutableEnabled.value = on
        prefs.edit().putBoolean("enabled", on).apply()
        if (on && !modelsReady()) startDownload()
        follow(DualScreenBridge.state.value)
    }

    fun toggle() = setEnabled(!enabled.value)

    fun acceptIntro() {
        prefs.edit().putBoolean("intro_seen", true).apply()
        mutableIntro.value = false
        setEnabled(true)
    }

    fun dismissIntro() {
        mutableIntro.value = false
    }

    fun setQuality(next: Quality) {
        mutableQuality.value = next
        prefs.edit().putString("quality", next.name).apply()
    }

    fun cycleQuality() = setQuality(Quality.entries[(quality.value.ordinal + 1) % Quality.entries.size])

    fun startDownload() {
        if (downloading || modelsReady()) return
        downloading = true
        cancelDownload = false
        update { it.copy(phase = Phase.Downloading, message = "Downloading the voice models…", downloadedBytes = DubModels.downloadedBytes(appContext)) }
        downloader.execute {
            try {
                DubModels.download(appContext, { cancelDownload }) { done, total ->
                    update { it.copy(phase = Phase.Downloading, downloadedBytes = done, totalBytes = total) }
                }
                readyChecked = null
                update { it.copy(phase = Phase.Off, message = "Ready") }
            } catch (error: Throwable) {
                Log.w(TAG, "Download failed", error)
                update { it.copy(phase = Phase.Error, message = if (cancelDownload) "Download paused" else "Download failed · check the Wi-Fi and try again") }
            } finally {
                downloading = false
                scope.launch { follow(DualScreenBridge.state.value) }
            }
        }
    }

    fun cancelDownload() {
        cancelDownload = true
    }

    fun deleteModels() {
        setEnabled(false)
        downloader.execute {
            DubModels.delete(appContext)
            readyChecked = null
            update { Status() }
        }
    }

    @Volatile private var readyChecked: Boolean? = null

    /** Whether the models are all here (checked on disk once, then remembered). */
    fun modelsReady(): Boolean {
        if (!::appContext.isInitialized) return false
        readyChecked?.let { return it }
        return DubModels.ready(appContext).also { readyChecked = it }
    }

    internal fun update(change: (Status) -> Status) {
        val before = mutableStatus.value
        val after = change(before)
        mutableStatus.value = after
        if (after.phase != before.phase || after.message != before.message) Log.i(TAG, "${after.phase}: ${after.message}")
    }

    /** Follows what's playing: starts, moves or stops the dub. Main thread. */
    private fun follow(state: DualScreenPlayerState?) {
        if (!::appContext.isInitialized) return
        val on = enabled.value
        DubTimeline.suppressed = state?.skipLabel?.let { label ->
            listOf("intro", "opening", "outro", "ending", "credits").any { label.contains(it, ignoreCase = true) }
        } ?: false
        val stop = when {
            !on -> Phase.Off
            state == null -> Phase.Off
            state.liveChannelKey != null -> Phase.NotForLive
            downloading -> Phase.Downloading
            !modelsReady() -> Phase.NeedsModels
            state.castUrl.isNullOrBlank() -> Phase.Off
            else -> null
        }
        if (stop != null) {
            stopSession()
            if (stop != Phase.Downloading) update {
                it.copy(
                    phase = stop,
                    message = when (stop) {
                        Phase.NotForLive -> "AI dub works on shows and movies, not live channels"
                        Phase.NeedsModels -> "Download the voice models to start"
                        else -> ""
                    },
                    aheadSeconds = 0,
                )
            }
            return
        }
        val current = state!!
        val url = current.castUrl!!
        val existing = session
        if (existing == null || existing.url != url) {
            stopSession()
            session = DubSession(
                context = appContext,
                url = url,
                headers = current.streamHeaders,
                audioLanguage = current.audioLanguage,
                title = current.title,
                quality = { quality.value },
            ).also { it.start(current.positionMs) }
        }
        // ExoPlayer: mixed into its own audio. libmpv: played alongside, in step with its clock.
        DubClock.update(current.positionMs, current.isPlaying, current.playbackSpeed)
        DubTimeline.active = !current.onLibmpv
        DubVoicePlayer.engage(current.onLibmpv)
        update { if (it.output == null || (it.output == "libmpv") != current.onLibmpv) it.copy(output = if (current.onLibmpv) "libmpv" else "ExoPlayer") else it }
        session?.follow(current.positionMs * 1_000L, current.isPlaying)
    }

    private fun stopSession() {
        session?.stop()
        session = null
        DubVoicePlayer.engage(false)
        DubClock.reset()
        DubTimeline.active = false
        DubTimeline.clear()
    }

    // ------------------------------------------------------------------ the models, loaded once

    internal class Brain(context: Context) {
        init {
            Log.i(TAG, "Loading models: VAD, Whisper, speaker, denoiser, Pocket TTS")
        }
        val vadConfig = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = DubModels.path(context, "silero_vad.onnx"),
                threshold = 0.5f,
                minSilenceDuration = 0.3f,
                minSpeechDuration = 0.3f,
                windowSize = 512,
                maxSpeechDuration = 10f,
            ),
            sampleRate = RATE,
            numThreads = 1,
        )
        private val context = context
        /** Whisper, told the spoken language when the audio track says it ("" = work it out). */
        var language: String = ""
            private set
        var recognizer: OfflineRecognizer = recognizerFor("")
            private set

        fun useLanguage(code: String) {
            if (code == language) return
            val next = recognizerFor(code)
            runCatching { recognizer.release() }
            recognizer = next
            language = code
        }

        private fun recognizerFor(code: String) = OfflineRecognizer(
            config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80),
                modelConfig = OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(
                        encoder = DubModels.path(context, "whisper-small-encoder.int8.onnx"),
                        decoder = DubModels.path(context, "whisper-small-decoder.int8.onnx"),
                        language = code,
                        task = "translate",
                    ),
                    tokens = DubModels.path(context, "whisper-small-tokens.txt"),
                    numThreads = 4,
                    modelType = "whisper",
                ),
            ),
        )
        val speakers = SpeakerEmbeddingExtractor(
            config = SpeakerEmbeddingExtractorConfig(model = DubModels.path(context, "speaker-eres2net.onnx"), numThreads = 2),
        )
        val denoiser = OfflineSpeechDenoiser(
            config = OfflineSpeechDenoiserConfig(
                model = OfflineSpeechDenoiserModelConfig(
                    gtcrn = OfflineSpeechDenoiserGtcrnModelConfig(model = DubModels.path(context, "gtcrn_simple.onnx")),
                    numThreads = 1,
                ),
            ),
        )
        val tts = OfflineTts(
            config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    pocket = OfflineTtsPocketModelConfig(
                        lmFlow = DubModels.path(context, "pocket-lm_flow.int8.onnx"),
                        lmMain = DubModels.path(context, "pocket-lm_main.int8.onnx"),
                        encoder = DubModels.path(context, "pocket-encoder.onnx"),
                        decoder = DubModels.path(context, "pocket-decoder.int8.onnx"),
                        textConditioner = DubModels.path(context, "pocket-text_conditioner.onnx"),
                        vocabJson = DubModels.path(context, "pocket-vocab.json"),
                        tokenScoresJson = DubModels.path(context, "pocket-token_scores.json"),
                    ),
                    numThreads = 3,
                ),
            ),
        )

        init {
            Log.i(TAG, "All models loaded")
        }

        fun release() {
            runCatching { recognizer.release() }
            runCatching { speakers.release() }
            runCatching { denoiser.release() }
            runCatching { tts.release() }
        }
    }

    private var brain: Brain? = null
    private var brainUsers = 0
    private val brainLock = Any()

    /** The models, loaded on first use (a few seconds) and kept while dubbing. */
    internal fun acquireBrain(): Brain = synchronized(brainLock) {
        brainUsers++
        brain ?: run {
            val started = SystemClock.elapsedRealtime()
            try {
                Brain(appContext).also {
                    brain = it
                    Log.i(TAG, "Models ready in ${SystemClock.elapsedRealtime() - started} ms")
                }
            } catch (error: Throwable) {
                brainUsers--
                throw error
            }
        }
    }

    internal fun releaseBrain() = synchronized(brainLock) {
        brainUsers = max(0, brainUsers - 1)
        if (brainUsers == 0) {
            val idle = brain
            // Keep them a minute, for the next episode; then give the memory back.
            scope.launch {
                kotlinx.coroutines.delay(60_000L)
                synchronized(brainLock) {
                    if (brainUsers == 0 && brain === idle) {
                        idle?.release()
                        brain = null
                    }
                }
            }
        }
    }
}

/** Whisper's code for a track language ("jpn", "ja", "ja-JP" → "ja"); "" when unknown. */
internal fun whisperLanguage(trackLanguage: String?): String {
    val code = trackLanguage?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_').orEmpty()
    return when (code) {
        "jpn", "ja" -> "ja"
        "kor", "ko" -> "ko"
        "chi", "zho", "zh", "cmn" -> "zh"
        "spa", "es" -> "es"
        "fre", "fra", "fr" -> "fr"
        "ger", "deu", "de" -> "de"
        "ita", "it" -> "it"
        "por", "pt" -> "pt"
        "rus", "ru" -> "ru"
        "hin", "hi" -> "hi"
        "tha", "th" -> "th"
        "vie", "vi" -> "vi"
        "ara", "ar" -> "ar"
        "tur", "tr" -> "tr"
        "ind", "id" -> "id"
        "pol", "pl" -> "pl"
        "dut", "nld", "nl" -> "nl"
        "tgl", "fil", "tl" -> "tl"
        "eng", "en" -> "en"
        else -> ""
    }
}

/**
 * One video's dub: reads ahead, finds lines, and fills [DubTimeline] with English lines in the
 * speakers' own voices, staying up to a couple of minutes ahead of where you are.
 */
internal class DubSession(
    private val context: Context,
    val url: String,
    private val headers: Map<String, String>,
    private val audioLanguage: String?,
    private val title: String,
    private val quality: () -> DubEngine.Quality,
) {
    private class Chunk(val startUs: Long, val samples: FloatArray)
    private class Speaker(val id: Int, var centroid: FloatArray, var count: Int) {
        val clips = ArrayList<FloatArray>()
        var reference: FloatArray? = null
        fun bankSeconds() = clips.sumOf { it.size } / DubEngine.RATE.toFloat()
    }

    private val queue = LinkedBlockingQueue<Chunk>()
    @Volatile private var playheadUs = 0L
    @Volatile private var playing = false
    @Volatile private var capturedUntilUs = Long.MIN_VALUE
    @Volatile private var stopped = false
    @Volatile private var restartAtUs = -1L
    @Volatile private var firstUs = Long.MAX_VALUE
    @Volatile private var fatal: String? = null
    private var capture: DubCapture? = null
    private val worker = Thread({ run() }, "NuvioDub").apply { priority = Thread.NORM_PRIORITY - 1 }

    /** A line understood (text, speaker, voice sample), waiting to be spoken in English. */
    private class PendingLine(
        val startUs: Long,
        val lineEndUs: Long,
        val text: String,
        val speaker: Int,
        val reference: FloatArray,
        val clean: FloatArray,
        val subtitled: Boolean,
        val began: Long,
    )
    // Two stages at once: while one line is being spoken in English, the next is already being
    // understood, so the dub keeps up instead of falling behind and going quiet.
    private val voiceQueue = java.util.concurrent.ArrayBlockingQueue<PendingLine>(4)
    @Volatile private var voiceGeneration = 0
    private val voiceWorker = Thread({ runVoices() }, "NuvioDubVoice").apply { priority = Thread.NORM_PRIORITY - 1 }
    @Volatile private var voiceMs = 0L
    @Volatile private var voiced = 0

    // Recent sound, to take voice samples a little wider than a line.
    private val historyRate = DubEngine.RATE
    private val history = FloatArray(historyRate * 240)
    private var historyEndUs = Long.MIN_VALUE

    // English subtitles, when the file has them: when each one appears (µs) and its text.
    private val script = java.util.TreeMap<Long, String?>()
    private val usedCues = HashSet<Long>()

    private val speakers = ArrayList<Speaker>()
    @Volatile private var heard = 0
    @Volatile private var lines = 0
    @Volatile private var late = 0
    @Volatile private var fromSubtitles = 0
    @Volatile private var totalMs = 0L
    @Volatile private var lastLine: String? = null

    fun start(positionMs: Long) {
        playheadUs = positionMs * 1_000L
        DubTimeline.clear()
        DubEngine.update { it.copy(phase = DubEngine.Phase.Loading, message = "Loading the voice models…", aheadSeconds = 0, lines = 0, voices = 0, lastLine = null, heard = 0, late = 0, script = null, msPerLine = 0) }
        worker.start()
    }

    fun stop() {
        stopped = true
        capture?.release()
        capture = null
        worker.interrupt()
        voiceWorker.interrupt()
        voiceQueue.clear()
    }

    /** Where you are now. Seeking outside what's been read starts reading again there. */
    fun follow(positionUs: Long, isPlaying: Boolean) {
        playheadUs = positionUs
        playing = isPlaying
        val until = capturedUntilUs
        if (until != Long.MIN_VALUE && (positionUs > until + 3_000_000L || positionUs < firstUs - 2_000_000L)) {
            restartAtUs = positionUs
        }
        DubTimeline.dropBefore(positionUs - 30_000_000L)
    }

    private fun startCapture(fromUs: Long) {
        capture?.release()
        queue.clear()
        capturedUntilUs = Long.MIN_VALUE
        firstUs = fromUs
        fatal = null
        capture = DubCapture(
            context = context,
            url = url,
            headers = headers,
            audioLanguage = audioLanguage,
            // Stay about two minutes ahead, and don't pile up more than the worker can take.
            wantMore = { !stopped && queue.size < 45 && (capturedUntilUs == Long.MIN_VALUE || capturedUntilUs - playheadUs < LOOKAHEAD_US) },
            onAudio = { startUs, samples ->
                capturedUntilUs = startUs + samples.size * 1_000_000L / DubEngine.RATE
                queue.offer(Chunk(startUs, samples))
            },
            onEnded = {},
            onFailed = { reason -> fatal = "Couldn't read this video's sound a second time ($reason). Some servers allow only one connection." },
            onSubtitle = { timeUs, text -> synchronized(script) { script[timeUs] = text } },
        ).also { it.start(fromUs / 1_000L) }
    }

    private fun run() {
        val brain = try {
            DubEngine.acquireBrain().also { it.useLanguage(whisperLanguage(audioLanguage).takeIf { code -> code != "en" }.orEmpty()) }
        } catch (error: Throwable) {
            Log.w(TAG, "Models failed to load", error)
            DubEngine.update { it.copy(phase = DubEngine.Phase.Error, message = "The voice models couldn't load (${error.javaClass.simpleName}). Try deleting and downloading them again.") }
            return
        }
        var vad: Vad? = null
        try {
            voiceWorker.start()
            vad = Vad(config = brain.vadConfig)
            startCapture(playheadUs)
            DubEngine.update { it.copy(phase = DubEngine.Phase.Preparing, message = "Listening ahead…") }
            var vadOriginUs = Long.MIN_VALUE
            var fedSamples = 0L
            var lastStatus = 0L
            while (!stopped) {
                val restart = restartAtUs
                if (restart >= 0) {
                    restartAtUs = -1L
                    voiceGeneration++
                    voiceQueue.clear()
                    vad.reset()
                    vadOriginUs = Long.MIN_VALUE
                    startCapture(restart)
                    DubEngine.update { it.copy(phase = DubEngine.Phase.Preparing, message = "Catching up to where you jumped…") }
                }
                val chunk = queue.poll(250, TimeUnit.MILLISECONDS)
                if (chunk != null) {
                    remember(chunk)
                    val expected = if (vadOriginUs == Long.MIN_VALUE) Long.MIN_VALUE else vadOriginUs + fedSamples * 1_000_000L / DubEngine.RATE
                    if (expected == Long.MIN_VALUE || abs(chunk.startUs - expected) > 80_000L) {
                        vad.reset()
                        vadOriginUs = chunk.startUs
                        fedSamples = 0
                    }
                    vad.acceptWaveform(chunk.samples)
                    fedSamples += chunk.samples.size
                    while (!vad.empty() && !stopped && restartAtUs < 0) {
                        val segment = vad.front()
                        vad.pop()
                        val startUs = vadOriginUs + segment.start * 1_000_000L / DubEngine.RATE
                        try {
                            handleLine(brain, startUs, segment.samples)
                        } catch (error: InterruptedException) {
                            throw error
                        } catch (error: Throwable) {
                            // One bad line shouldn't stop the dub.
                            Log.w(TAG, "Line failed", error)
                        }
                        report()
                    }
                }
                val now = SystemClock.elapsedRealtime()
                if (now - lastStatus > 1_000L) {
                    lastStatus = now
                    report()
                }
            }
        } catch (_: InterruptedException) {
            // stopped
        } catch (error: Throwable) {
            Log.w(TAG, "Dubbing stopped", error)
            DubEngine.update { it.copy(phase = DubEngine.Phase.Error, message = "AI dub stopped: ${error.message ?: error.javaClass.simpleName}") }
        } finally {
            runCatching { vad?.release() }
            voiceWorker.interrupt()
            runCatching { voiceWorker.join(4_000L) }
            DubEngine.releaseBrain()
        }
    }

    /** Stage two: speaks each understood line in English, in its speaker's voice. */
    private fun runVoices() {
        val brain = try { DubEngine.acquireBrain() } catch (_: Throwable) { return }
        try {
            while (!stopped) {
                val line = voiceQueue.take()
                val generation = voiceGeneration
                try {
                    speak(brain, line, generation)
                } catch (error: InterruptedException) {
                    throw error
                } catch (error: Throwable) {
                    Log.w(TAG, "Voice failed", error)
                }
            }
        } catch (_: InterruptedException) {
            // stopped
        } finally {
            DubEngine.releaseBrain()
        }
    }

    private fun report() {
        val problem = fatal
        val lastReady = DubTimeline.lines.lastOrNull()?.dubEndUs
        val ahead = if (lastReady == null) 0 else ((lastReady - playheadUs) / 1_000_000L).toInt()
        val behind = capturedUntilUs != Long.MIN_VALUE && capturedUntilUs < playheadUs
        val script = when {
            fromSubtitles > 0 || capture?.hasEnglishSubtitles == true -> "English subtitles"
            lines > 0 -> "AI translation"
            else -> null
        }
        DubEngine.update {
            it.copy(
                phase = when {
                    problem != null -> DubEngine.Phase.Error
                    lines == 0 -> DubEngine.Phase.Preparing
                    behind || ahead < 0 -> DubEngine.Phase.CatchingUp
                    else -> DubEngine.Phase.Dubbing
                },
                message = when {
                    problem != null -> problem
                    lines == 0 && heard == 0 -> "Listening ahead… the first English lines are on their way"
                    lines == 0 -> "Heard $heard lines · making the first English ones"
                    behind || ahead < 0 -> "Catching up · original audio until the dub is ready"
                    else -> "English ready ${ahead}s ahead"
                },
                aheadSeconds = max(0, ahead),
                lines = lines,
                voices = speakers.size,
                lastLine = lastLine,
                heard = heard,
                late = late,
                script = script,
                msPerLine = if (lines > 0) (totalMs / lines).toInt() else 0,
            )
        }
        // Too far behind to catch up: jump the reading ahead of you.
        if (problem == null && behind && playing && playheadUs - capturedUntilUs > 8_000_000L) restartAtUs = playheadUs + 4_000_000L
    }

    private fun remember(chunk: Chunk) {
        val samples = chunk.samples
        val n = min(samples.size, history.size)
        System.arraycopy(history, n, history, 0, history.size - n)
        System.arraycopy(samples, samples.size - n, history, history.size - n, n)
        historyEndUs = chunk.startUs + samples.size * 1_000_000L / historyRate
    }

    /** The recent sound between two media times, or null if it's no longer (or not yet) kept. */
    private fun recent(fromUs: Long, toUs: Long): FloatArray? {
        if (historyEndUs == Long.MIN_VALUE) return null
        val endIndex = history.size - ((historyEndUs - toUs) * historyRate / 1_000_000L).toInt()
        val startIndex = history.size - ((historyEndUs - fromUs) * historyRate / 1_000_000L).toInt()
        if (startIndex < 0 || endIndex > history.size || endIndex <= startIndex) return null
        return history.copyOfRange(startIndex, endIndex)
    }

    /** The English subtitle showing over most of this stretch: its start, text and end. */
    private fun subtitleFor(startUs: Long, endUs: Long): Triple<Long, String, Long>? {
        synchronized(script) { return pickSubtitle(startUs, endUs) }
    }

    private fun pickSubtitle(startUs: Long, endUs: Long): Triple<Long, String, Long>? {
        if (script.isEmpty()) return null
        val from = script.floorKey(startUs) ?: script.ceilingKey(startUs) ?: return null
        var best: Triple<Long, String, Long>? = null
        var bestOverlap = 0L
        var key: Long? = from
        while (key != null && key <= endUs) {
            val next = script.higherKey(key)
            val text = script[key]
            val cueEnd = next ?: (key + 6_000_000L)
            val overlap = min(endUs, cueEnd) - max(startUs, key)
            if (text != null && overlap > bestOverlap) {
                bestOverlap = overlap
                best = Triple(key, text, cueEnd)
            }
            key = next
        }
        val lineUs = endUs - startUs
        return if (best == null || bestOverlap < min(400_000L, lineUs / 3)) null else best
    }

    private fun handleLine(brain: DubEngine.Brain, startUs: Long, samples: FloatArray) {
        val durationUs = samples.size * 1_000_000L / DubEngine.RATE
        val endUs = startUs + durationUs
        // Too short to be a real line.
        if (durationUs < 450_000L) return
        heard++
        // Already (or about to be) behind you: making it would only waste time.
        val typicalUs = if (lines > 0) min(totalMs * 1_000L / lines, 8_000_000L) else 2_500_000L
        if (endUs < playheadUs + typicalUs + 300_000L) {
            late++
            return
        }
        val began = SystemClock.elapsedRealtime()

        // 1. What was said, in English: the file's English subtitle when there is one (written
        //    for this exact line), otherwise Whisper translating what it hears.
        var lineEndUs = endUs
        val text: String
        val cue = subtitleFor(startUs, endUs)
        val subtitled = capture?.hasEnglishSubtitles == true
        if (cue != null) {
            if (!usedCues.add(cue.first)) return // the rest of a subtitle already spoken
            text = cleanText(cue.second) ?: return
            lineEndUs = max(endUs, min(cue.third, startUs + 12_000_000L))
            fromSubtitles++
        } else if (subtitled && synchronized(script) { script.isNotEmpty() }) {
            // The subtitles say nothing here: background chatter, a song, or not speech at all.
            return
        } else {
            val stream = brain.recognizer.createStream()
            val result = try {
                stream.acceptWaveform(samples, DubEngine.RATE)
                brain.recognizer.decode(stream)
                brain.recognizer.getResult(stream)
            } finally {
                stream.release()
            }
            if (result.lang.trim('<', '|', '>', ' ').lowercase() == "en") return // already English
            text = cleanText(result.text) ?: return
        }
        if (stopped) return

        // 2. Who said it.
        val speaker = speakerFor(brain, samples)

        // 3. Their voice, cleaned of music and noise. A settled sample of the voice is reused
        //    (much faster); with time to spare, a long line lends its own emotion instead.
        val clean = runCatching { brain.denoiser.run(samples, DubEngine.RATE).samples }.getOrDefault(samples)
        if (durationUs >= 1_500_000L) addClip(speaker, clean)
        val aheadUs = startUs - playheadUs
        val reference = when {
            durationUs >= 4_000_000L && aheadUs > 45_000_000L -> clean
            speaker.bankSeconds() >= 3f -> speaker.reference ?: buildReference(speaker)
            durationUs >= 2_500_000L -> clean
            else -> {
                // Not much of this voice yet: widen the window around the line.
                val wide = recent(startUs - 700_000L, endUs + 700_000L)
                wide?.let { runCatching { brain.denoiser.run(it, DubEngine.RATE).samples }.getOrNull() } ?: clean
            }
        }

        // 4–6 happen on the voice thread, while this one moves on to the next line.
        val queued = PendingLine(startUs, lineEndUs, text, speaker.id, reference, clean, cue != null, began)
        while (!stopped && restartAtUs < 0 && !voiceQueue.offer(queued, 200, TimeUnit.MILLISECONDS)) {
            // The voice thread is busy: wait, but drop the line if it can no longer be ready in time.
            if (lineEndUs < playheadUs + 1_500_000L) { late++; return }
        }
    }

    private fun speak(brain: DubEngine.Brain, line: PendingLine, generation: Int) {
        // Still worth saying? Not if it would only be ready after it's been said.
        val typicalVoiceUs = if (voiced > 0) min(voiceMs * 1_000L / voiced, 8_000_000L) else 1_500_000L
        if (line.lineEndUs < playheadUs + typicalVoiceUs + 200_000L) { late++; return }
        val began = SystemClock.elapsedRealtime()

        // 4. Say it in English in that voice.
        val generated = brain.tts.generateWithConfig(
            line.text,
            GenerationConfig(
                referenceAudio = line.reference,
                referenceSampleRate = DubEngine.RATE,
                numSteps = quality().steps,
                extra = mapOf("temperature" to "0.6"),
            ),
        )
        if (generated.samples.isEmpty() || stopped || generation != voiceGeneration) return
        var voice = DubDsp.trimSilence(generated.samples, generated.sampleRate)

        // 5. Fit it to the original line: a little faster if it runs long (up to 35%).
        val slotUs = (line.lineEndUs - line.startUs) + 350_000L
        val voiceUs = voice.size * 1_000_000L / generated.sampleRate
        if (voiceUs > slotUs) {
            val factor = min(voiceUs.toFloat() / slotUs, 1.35f)
            voice = DubDsp.timeStretch(voice, generated.sampleRate, factor)
        }

        // 6. As loud as the original voice was (a shout stays a shout), a touch above it so it leads.
        val original = DubDsp.speechLevel(line.clean, DubEngine.RATE).coerceAtLeast(0.01f)
        val spoken = DubDsp.speechLevel(voice, generated.sampleRate).coerceAtLeast(0.005f)
        val gain = (original / spoken * 1.3f).coerceIn(0.3f, 4f)

        val now = SystemClock.elapsedRealtime()
        voiceMs += now - began
        voiced++
        totalMs += now - line.began
        DubTimeline.add(DubLine(line.startUs, line.lineEndUs, voice, generated.sampleRate, gain, line.speaker, line.text))
        lines++
        lastLine = line.text
        Log.i(TAG, "line ${lines}: ${(line.startUs / 1000)}ms speaker ${line.speaker} ${now - line.began}ms (voice ${now - began}ms) ${if (line.subtitled) "subs" else "whisper"} ahead ${(line.startUs - playheadUs) / 1000}ms")
        if (lines == 1) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                com.nuvio.app.core.ui.NuvioToastController.show("AI English dub on · voices ready", 3_000L)
            }
        }
    }

    private fun speakerFor(brain: DubEngine.Brain, samples: FloatArray): Speaker {
        val embedding = runCatching {
            val stream = brain.speakers.createStream()
            try {
                stream.acceptWaveform(samples, DubEngine.RATE)
                stream.inputFinished()
                if (brain.speakers.isReady(stream)) brain.speakers.compute(stream) else null
            } finally {
                stream.release()
            }
        }.getOrNull()
        if (embedding == null) return speakers.lastOrNull() ?: newSpeaker(FloatArray(0))
        var best: Speaker? = null
        var bestScore = -1f
        for (s in speakers) {
            if (s.centroid.size != embedding.size) continue
            val score = DubDsp.cosine(s.centroid, embedding)
            if (score > bestScore) { bestScore = score; best = s }
        }
        val match = best
        return if (match != null && (bestScore >= SAME_SPEAKER || speakers.size >= MAX_SPEAKERS)) {
            // Follow the voice as it's heard more.
            val weight = 1f / (match.count + 1)
            for (i in embedding.indices) match.centroid[i] = match.centroid[i] * (1 - weight) + embedding[i] * weight
            match.count++
            match
        } else {
            newSpeaker(embedding)
        }
    }

    private fun newSpeaker(embedding: FloatArray) = Speaker(speakers.size, embedding.copyOf(), 1).also { speakers += it }

    /** Keeps the speaker's clearest lines, up to about 8 seconds of them (enough to copy a voice). */
    private fun addClip(speaker: Speaker, clip: FloatArray) {
        if (speaker.bankSeconds() >= 8f && speaker.clips.size >= 3) return // settled: keep the cache warm
        speaker.clips += clip
        speaker.clips.sortByDescending { DubDsp.speechLevel(it, DubEngine.RATE) * kotlin.math.sqrt(it.size.toFloat()) }
        while (speaker.bankSeconds() > 8f && speaker.clips.size > 1) speaker.clips.removeAt(speaker.clips.lastIndex)
        speaker.reference = null
    }

    private fun buildReference(speaker: Speaker): FloatArray {
        val gap = FloatArray(DubEngine.RATE / 5)
        val total = speaker.clips.sumOf { it.size } + gap.size * speaker.clips.size
        val out = FloatArray(total)
        var at = 0
        for (clip in speaker.clips) {
            System.arraycopy(clip, 0, out, at, clip.size)
            at += clip.size + gap.size
        }
        return out.also { speaker.reference = it }
    }

    /** The English, tidied; null for things not worth saying (music, sounds, Whisper's known slips). */
    private fun cleanText(raw: String): String? {
        var text = raw.replace('\n', ' ')
            .replace(Regex("\\{[^}]*\\}"), " ")
            .replace(Regex("[\\[(（【][^\\])）】]*[\\])）】]"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        text = text.trimStart('-', '–', ' ').trim()
        if (text.isEmpty() || text.contains('♪') || text.contains('♫')) return null
        if (text.count { it.isLetter() } < 2) return null
        val lower = text.lowercase()
        val slips = listOf(
            "thank you for watching", "thanks for watching", "please subscribe", "subtitles by", "subtitled by",
            "translated by", "amara.org", "like and subscribe", "see you next time", "next time on",
        )
        if (slips.any { lower.contains(it) }) return null
        // A loop of the same word is a known Whisper failure on music.
        val words = lower.split(' ').filter { it.isNotBlank() }
        if (words.size >= 6 && words.toSet().size <= 2) return null
        return text
    }

    private companion object {
        const val LOOKAHEAD_US = 150_000_000L
        const val SAME_SPEAKER = 0.5f
        const val MAX_SPEAKERS = 14
    }
}
