package com.nuvio.tv.youtube

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long the microphone waits for you to start talking. The recognizer gives up after a few seconds by itself. */
private const val LISTEN_MS = 15_000L
/** A pause this long ends what you're saying. */
private const val PAUSE_MS = 2_500L
/** The recognizer needs a moment between giving up and starting again. */
private const val RESTART_MS = 200L

/** nuTube's voice search: [press] is the microphone button's OK. */
@Stable
internal class YouTubeVoiceSearch(
    private val context: Context,
    private val recognizer: SpeechRecognizer,
    private val scope: CoroutineScope,
    private val onResult: (String) -> Unit
) : RecognitionListener {
    /** Asks for the microphone permission, then calls [listen]. */
    var askPermission: () -> Unit = {}

    /** The microphone is open and waiting for words. */
    var listening by mutableStateOf(false)
        private set

    /** How loud you are, 0 to 1. */
    var level by mutableFloatStateOf(0f)
        private set

    private var giveUpAt = 0L
    /** What it has understood so far, for when it gives up without a final answer. */
    private var heard = ""

    /** Starts listening; while it is, ends it with what has been said so far. */
    fun press() {
        when {
            listening -> {
                giveUpAt = 0L
                recognizer.stopListening()
            }
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> listen()
            else -> askPermission()
        }
    }

    fun listen() {
        giveUpAt = SystemClock.elapsedRealtime() + LISTEN_MS
        heard = ""
        start()
    }

    fun say(message: Int) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    fun close() {
        recognizer.setRecognitionListener(null)
        recognizer.destroy()
    }

    private fun start() {
        runCatching {
            recognizer.cancel()
            recognizer.startListening(listenIntent(context))
        }.onFailure {
            finish()
            say(R.string.search_voice_unavailable)
        }
    }

    private fun finish() {
        listening = false
        level = 0f
    }

    override fun onReadyForSpeech(params: Bundle?) { listening = true }
    override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) } // Android reports about -2 to 10
    override fun onPartialResults(partialResults: Bundle?) { partialResults.words()?.let { heard = it } }
    override fun onResults(results: Bundle?) {
        finish()
        (results.words() ?: heard.takeIf { it.isNotEmpty() })?.let(onResult)
    }

    override fun onError(error: Int) {
        when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { finish(); say(R.string.search_voice_mic_permission) }
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> when {
                heard.isNotEmpty() -> { finish(); onResult(heard) }
                // Nothing said yet: keep the microphone open.
                SystemClock.elapsedRealtime() < giveUpAt -> { level = 0f; scope.launch { delay(RESTART_MS); start() } }
                else -> { finish(); say(R.string.search_voice_no_speech) }
            }
            else -> { finish(); say(R.string.search_voice_failed) }
        }
    }

    override fun onBeginningOfSpeech() = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit

    private fun Bundle?.words(): String? =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * Voice search for the nuTube search box: hands the spoken words to [onResult]. Null when this device has no speech
 * recognizer (the microphone button is then left out).
 */
@Composable
internal fun rememberYouTubeVoiceSearch(onResult: (String) -> Unit): YouTubeVoiceSearch? {
    val context = LocalContext.current
    val latestOnResult = rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    val voice = remember(context) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return@remember null
        runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
            ?.let { recognizer -> YouTubeVoiceSearch(context, recognizer, scope) { latestOnResult.value(it) }.also(recognizer::setRecognitionListener) }
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) voice?.listen() else voice?.say(R.string.search_voice_mic_permission)
    }
    DisposableEffect(voice) {
        voice?.askPermission = { askPermission.launch(Manifest.permission.RECORD_AUDIO) }
        onDispose { voice?.close() }
    }
    return voice
}

private fun listenIntent(context: Context) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
    // Some recognizers ignore these; the restarts above cover the wait for the first word either way.
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_MS)
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_MS)
}

/** Round the microphone button while it listens: a light runs round its ring over a glow that swells with your voice. */
@Composable
internal fun Modifier.listeningGlow(search: YouTubeVoiceSearch): Modifier {
    if (!search.listening) return this
    val glow = NuvioTheme.colors.FocusRing
    val light = NuvioTheme.colors.TextPrimary
    val time = rememberInfiniteTransition(label = "listening") // theme-check: ok (animation label)
    val turn = time.animateFloat(0f, 360f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "turn") // theme-check: ok (animation label)
    val breath = time.animateFloat(0.35f, 0.7f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "breath") // theme-check: ok (animation label)
    val level = animateFloatAsState(search.level, tween(120), label = "level") // theme-check: ok (animation label)
    return drawWithContent {
        val radius = size.minDimension / 2f
        val reach = radius + (GLOW_REACH * (0.5f + 0.5f * level.value)).toPx()
        val strength = (breath.value + level.value * 0.3f).coerceAtMost(1f)
        drawCircle(
            Brush.radialGradient(
                0f to glow.copy(alpha = strength),
                radius / reach to glow.copy(alpha = strength),
                1f to Color.Transparent,
                center = center, radius = reach
            ),
            radius = reach
        )
        drawContent()
        val ring = RING_WIDTH.toPx()
        rotate(turn.value) {
            drawCircle(
                Brush.sweepGradient(0f to glow, 0.35f to glow, 0.5f to light, 0.65f to glow, 1f to glow),
                radius = radius - ring / 2f,
                style = Stroke(ring)
            )
        }
    }
}

private val GLOW_REACH = 14.dp
private val RING_WIDTH = 3.dp
