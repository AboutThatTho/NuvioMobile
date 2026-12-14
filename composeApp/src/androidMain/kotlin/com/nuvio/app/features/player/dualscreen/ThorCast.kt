package com.nuvio.app.features.player.dualscreen

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.mediarouter.app.MediaRouteChooserDialog
import androidx.mediarouter.app.MediaRouteControllerDialog
import androidx.mediarouter.media.MediaRouteSelector
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.images.WebImage
import com.nuvio.app.features.player.dualscreen.DualScreenSettings.Feature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs

private const val TAG = "NuvioThorCast"

/** Google Cast setup: Google's Default Media Receiver, so any Chromecast / Google TV can play. */
class ThorCastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions.Builder()
            .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .setStopReceiverApplicationWhenEndingSession(true)
            .setCastMediaOptions(
                // Nuvio has its own media session; the Thor's bottom screen is the cast remote.
                CastMediaOptions.Builder()
                    .setNotificationOptions(null)
                    .setMediaSessionEnabled(false)
                    .build(),
            )
            .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

internal data class CastUi(
    val supported: Boolean = false,
    val connecting: Boolean = false,
    /** Name of the TV, while connected. */
    val deviceName: String? = null,
    /** The video is on the TV. */
    val casting: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val message: String? = null,
)

/**
 * Casting from the Thor. The TV plays the stream itself; the bottom screen (touch and the Thor's
 * buttons) controls it. Optionally the Thor keeps playing the same video silently, in sync with the
 * TV, so Ambilight, ring effects and 4D Rumble keep working ("Ambilight while casting").
 */
internal object ThorCast {
    private val main = Handler(Looper.getMainLooper())
    private var castContext: CastContext? = null
    private var activity: AppCompatActivity? = null
    private var session: CastSession? = null
    private var client: RemoteMediaClient? = null
    private var loadedUrl: String? = null
    private var routeSelector: MediaRouteSelector? = null

    private val mutableUi = MutableStateFlow(CastUi())
    val ui: StateFlow<CastUi> = mutableUi.asStateFlow()

    fun casting(): Boolean = mutableUi.value.casting && client != null

    private var initializing = false
    private var attempts = 0
    private var openPickerWhenReady = false

    fun attach(host: AppCompatActivity) {
        activity = host
        initialize(host)
    }

    /**
     * Starts Google Cast. The first start can fail while Google Play services fetches its cast
     * module, so it retries, and says exactly what went wrong if it keeps failing.
     */
    private fun initialize(host: AppCompatActivity) {
        if (castContext != null || initializing) return
        initializing = true
        attempts++
        val onReady = { context: CastContext ->
            initializing = false
            castContext = context
            routeSelector = MediaRouteSelector.Builder()
                .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
                .build()
            context.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
            mutableUi.update { it.copy(supported = true, message = null) }
            context.sessionManager.currentCastSession?.let { onConnected(it) }
            if (openPickerWhenReady) {
                openPickerWhenReady = false
                showPicker()
            }
        }
        try {
            CastContext.getSharedInstance(host.applicationContext, ContextCompat.getMainExecutor(host))
                .addOnSuccessListener { onReady(it) }
                .addOnFailureListener { error ->
                    // Older route: the synchronous start, which some Play services versions prefer.
                    val sync = runCatching {
                        @Suppress("DEPRECATION")
                        CastContext.getSharedInstance(host.applicationContext)
                    }.getOrNull()
                    if (sync != null) onReady(sync) else failed(host, error)
                }
        } catch (error: Throwable) {
            failed(host, error)
        }
    }

    private fun failed(host: AppCompatActivity, error: Throwable) {
        initializing = false
        Log.w(TAG, "Cast start failed (attempt $attempts)", error)
        val play = GoogleApiAvailability.getInstance()
        val code = play.isGooglePlayServicesAvailable(host)
        val reason = when {
            code != ConnectionResult.SUCCESS -> "Google Play services: ${play.getErrorString(code)}"
            error is ApiException -> "Cast error ${error.statusCode}: ${CommonStatusCodes.getStatusCodeString(error.statusCode)}"
            else -> "${error.javaClass.simpleName}${error.message?.let { ": " + it.take(140) } ?: ""}"
        }
        mutableUi.update { it.copy(supported = true, message = "Casting couldn't start ($reason). Retrying…") }
        if (code != ConnectionResult.SUCCESS && play.isUserResolvableError(code)) {
            // Let Android update / enable Play services (it shows its own prompt on the top screen).
            runCatching { play.makeGooglePlayServicesAvailable(host) }
        }
        // Try again shortly; the cast module may still be downloading.
        if (attempts < 6) main.postDelayed({ activity?.let { initialize(it) } }, 5_000L * attempts)
        else mutableUi.update { it.copy(message = "Casting couldn't start ($reason). Restart the app to try again.") }
    }

    fun detach(host: AppCompatActivity) {
        if (activity === host) activity = null
    }

    /** Pick a TV, or (when connected) see it and disconnect. Opens on the top screen. */
    fun showPicker() {
        val host = activity ?: return
        val selector = routeSelector
        if (castContext == null || selector == null) {
            // Not started yet: start now and open the TV list as soon as it's ready.
            openPickerWhenReady = true
            attempts = 0
            mutableUi.update { it.copy(message = "Starting casting…") }
            initialize(host)
            return
        }
        if (session?.isConnected == true) {
            MediaRouteControllerDialog(host).show()
        } else {
            MediaRouteChooserDialog(host).apply { setRouteSelector(selector) }.show()
        }
    }

    /** Called when the cast button is pressed: connect, or send this video if already connected. */
    fun castOrPick() {
        if (session?.isConnected == true && !casting()) loadCurrent() else showPicker()
    }

    fun stopCasting() {
        castContext?.sessionManager?.endCurrentSession(true)
    }

    // ---------------------------------------------------------------- session

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            mutableUi.update { it.copy(connecting = true, message = null) }
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) = onConnected(session)
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = onConnected(session)
        override fun onSessionResuming(session: CastSession, sessionId: String) {
            mutableUi.update { it.copy(connecting = true) }
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            mutableUi.update { it.copy(connecting = false, message = "Couldn't connect to the TV") }
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            mutableUi.update { it.copy(connecting = false) }
        }

        override fun onSessionEnding(session: CastSession) = Unit
        override fun onSessionEnded(session: CastSession, error: Int) = onDisconnected()
        override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
    }

    private fun onConnected(newSession: CastSession) {
        session = newSession
        val remote = newSession.remoteMediaClient
        client?.unregisterCallback(clientCallback)
        client?.removeProgressListener(progressListener)
        client = remote
        remote?.registerCallback(clientCallback)
        remote?.addProgressListener(progressListener, 500)
        mutableUi.update {
            it.copy(connecting = false, deviceName = newSession.castDevice?.friendlyName ?: "TV", message = null)
        }
        // Something playing on the Thor: send it to the TV right away.
        if (DualScreenBridge.state.value != null && !casting()) loadCurrent()
    }

    private fun onDisconnected() {
        val ui = mutableUi.value
        val wasCasting = ui.casting
        client?.unregisterCallback(clientCallback)
        client?.removeProgressListener(progressListener)
        client = null
        session = null
        loadedUrl = null
        mutableUi.value = CastUi(supported = castContext != null)
        if (wasCasting) CastMirror.onCastEnded(ui.positionMs, ui.playing)
    }

    private val clientCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() = refreshStatus()
    }

    private val progressListener = RemoteMediaClient.ProgressListener { progressMs, durationMs ->
        mutableUi.update { it.copy(positionMs = progressMs, durationMs = durationMs.takeIf { d -> d > 0 } ?: it.durationMs) }
    }

    private fun refreshStatus() {
        val remote = client ?: return
        val status = remote.mediaStatus
        val state = remote.playerState
        val idleError = state == MediaStatus.PLAYER_STATE_IDLE && remote.idleReason == MediaStatus.IDLE_REASON_ERROR
        mutableUi.update {
            it.copy(
                positionMs = remote.approximateStreamPosition,
                durationMs = remote.streamDuration.takeIf { d -> d > 0 } ?: it.durationMs,
                playing = state == MediaStatus.PLAYER_STATE_PLAYING,
                buffering = state == MediaStatus.PLAYER_STATE_BUFFERING || state == MediaStatus.PLAYER_STATE_LOADING,
                message = if (idleError) "The TV couldn't play this source. Try another source (MP4 / H.264 works best)." else it.message,
                casting = it.casting && status != null && !idleError,
            )
        }
        if (idleError) {
            loadedUrl = null
            CastMirror.onCastEnded(mutableUi.value.positionMs, false)
        }
    }

    // ---------------------------------------------------------------- loading

    fun loadCurrent() {
        val remote = client ?: return
        val state = DualScreenBridge.state.value ?: return
        val url = state.castUrl
        if (url.isNullOrBlank()) {
            mutableUi.update { it.copy(message = "This video can't be cast") }
            return
        }
        val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
        if (host == "localhost" || host.startsWith("127.") || host == "::1" || url.startsWith("file:") || url.startsWith("content:")) {
            mutableUi.update {
                it.copy(message = "This source streams from the Thor itself (torrent or download), so the TV can't reach it. Pick a direct / debrid source to cast.")
            }
            return
        }
        val metadata = MediaMetadata(if (state.episodeLabel != null) MediaMetadata.MEDIA_TYPE_TV_SHOW else MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, state.title)
            state.episodeLabel?.let { putString(MediaMetadata.KEY_SUBTITLE, it) }
            state.artworkUrl?.let { runCatching { addImage(WebImage(Uri.parse(it))) } }
        }
        val live = state.liveChannelKey != null
        val info = MediaInfo.Builder(url)
            .setStreamType(if (live) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(contentTypeFor(url))
            .setMetadata(metadata)
            .apply { if (!live && state.durationMs > 0) setStreamDuration(state.durationMs) }
            .build()
        val startAt = if (live) 0L else state.positionMs.coerceAtLeast(0L)
        val request = MediaLoadRequestData.Builder()
            .setMediaInfo(info)
            .setAutoplay(true)
            .setCurrentTime(startAt)
            .build()
        val warning = when {
            state.castSeparateAudio -> "This source has separate audio, so the TV may play it silent."
            state.castNeedsHeaders -> "This source needs extra sign-in details the TV can't send; if it doesn't start, try another source."
            else -> null
        }
        loadedUrl = url
        mutableUi.update { it.copy(casting = true, positionMs = startAt, durationMs = state.durationMs, buffering = true, message = warning) }
        CastMirror.onCastStarted(state)
        remote.load(request).setResultCallback { result ->
            if (!result.status.isSuccess) {
                Log.w(TAG, "Load failed: ${result.status}")
                loadedUrl = null
                mutableUi.update {
                    it.copy(casting = false, message = "The TV couldn't open this source. Try another source (MP4 / H.264 works best).")
                }
                CastMirror.onCastEnded(startAt, true)
            }
        }
    }

    private fun contentTypeFor(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".m3u8") || path.contains("/hls") -> "application/x-mpegURL"
            path.endsWith(".mpd") -> "application/dash+xml"
            path.endsWith(".mkv") -> "video/x-matroska"
            path.endsWith(".webm") -> "video/webm"
            path.endsWith(".ts") -> "video/mp2t"
            else -> "video/mp4"
        }
    }

    /** The video on the Thor changed (next episode, other source) while casting: follow on the TV. */
    fun currentUrlChanged(url: String?) {
        if (casting() && url != null && url != loadedUrl) loadCurrent()
    }

    // ---------------------------------------------------------------- control

    fun togglePlayback() {
        client?.togglePlayback()
    }

    fun seekTo(positionMs: Long) {
        val remote = client ?: return
        val target = positionMs.coerceAtLeast(0L)
        remote.seek(MediaSeekOptions.Builder().setPosition(target).build())
        mutableUi.update { it.copy(positionMs = target) }
        CastMirror.onTvSeek(target)
    }

    fun seekBy(offsetMs: Long) = seekTo(currentTvPositionMs() + offsetMs)

    fun currentTvPositionMs(): Long = client?.approximateStreamPosition ?: mutableUi.value.positionMs

    fun tvPlaying(): Boolean = client?.playerState == MediaStatus.PLAYER_STATE_PLAYING

    /** The remote's actions while casting: playback goes to the TV, the rest stays on the Thor. */
    fun actionsFor(local: DualScreenPlayerActions?): DualScreenPlayerActions? {
        if (local == null || !casting()) return local
        return object : DualScreenPlayerActions by local {
            override fun togglePlayback() = ThorCast.togglePlayback()
            override fun seekBy(offsetMs: Long) = ThorCast.seekBy(offsetMs)
            override fun seekTo(positionMs: Long) = ThorCast.seekTo(positionMs)
            override fun exitPlayer() {
                stopCasting()
                local.exitPlayer()
            }
        }
    }

    /** The player state as the remote should show it: the TV's position and play state. */
    fun overlay(state: DualScreenPlayerState): DualScreenPlayerState {
        val ui = mutableUi.value
        if (!ui.casting) return state
        return state.copy(
            positionMs = ui.positionMs,
            durationMs = ui.durationMs.takeIf { it > 0 } ?: state.durationMs,
            isPlaying = ui.playing,
            isLoading = ui.buffering,
        )
    }

    fun clearMessage() = mutableUi.update { it.copy(message = null) }
}

/**
 * Keeps the Thor's own playback in step with the TV while casting. With "Ambilight while casting"
 * on, the Thor plays the same video muted and locked to the TV's position, so Ambilight, the ring
 * effects and 4D Rumble follow what's on the TV. Off, the Thor pauses and only keeps its position
 * (and so your watch progress) up to date.
 */
internal object CastMirror {
    private const val TICK_MS = 250L
    private val main = Handler(Looper.getMainLooper())
    private var active = false
    private var speedBefore = 1f
    private var appliedSpeed = 1f
    private var lastLocalMs = -1L
    private var lastOurSeekWallMs = 0L
    private var lastProgressSyncWallMs = 0L
    private var playerGoneSinceMs = 0L

    fun onCastStarted(state: DualScreenPlayerState) {
        if (!active) speedBefore = state.playbackSpeed
        active = true
        appliedSpeed = speedBefore
        lastLocalMs = -1L
        val local = DualScreenBridge.actions ?: return
        local.setLocalMuted(true)
        if (!mirrorOn()) local.setLocalPlaying(false)
        main.removeCallbacks(tick)
        main.postDelayed(tick, TICK_MS)
    }

    fun onCastEnded(tvPositionMs: Long, tvWasPlaying: Boolean) {
        if (!active) return
        active = false
        main.removeCallbacks(tick)
        val local = DualScreenBridge.actions ?: return
        // Carry on on the Thor from where the TV was.
        if (tvPositionMs > 0) local.seekLocal(tvPositionMs)
        if (appliedSpeed != speedBefore) local.setLocalSpeed(speedBefore)
        local.setLocalMuted(false)
        local.setLocalPlaying(tvWasPlaying)
    }

    fun onTvSeek(targetMs: Long) {
        if (!active) return
        DualScreenBridge.actions?.seekLocal(targetMs)
        lastOurSeekWallMs = SystemClock.elapsedRealtime()
        lastLocalMs = targetMs
    }

    /** The "Ambilight while casting" switch changed. */
    fun onSettingChanged() {
        if (!active) return
        val local = DualScreenBridge.actions ?: return
        if (mirrorOn()) {
            local.seekLocal(ThorCast.currentTvPositionMs())
            lastOurSeekWallMs = SystemClock.elapsedRealtime()
            local.setLocalPlaying(ThorCast.tvPlaying())
        } else {
            local.setLocalPlaying(false)
            if (appliedSpeed != speedBefore) {
                local.setLocalSpeed(speedBefore)
                appliedSpeed = speedBefore
            }
        }
    }

    private fun mirrorOn() = DualScreenSettings.isOn(Feature.CastMirror)

    private val tick = object : Runnable {
        override fun run() {
            if (!active) return
            try {
                step()
            } catch (_: Throwable) {
            }
            main.postDelayed(this, TICK_MS)
        }
    }

    private fun step() {
        val state = DualScreenBridge.state.value
        val local = DualScreenBridge.actions
        if (state == null || local == null) {
            // The player closed (not just switching episodes): stop the TV too.
            if (playerGoneSinceMs == 0L) playerGoneSinceMs = SystemClock.elapsedRealtime()
            if (SystemClock.elapsedRealtime() - playerGoneSinceMs > 4_000) {
                playerGoneSinceMs = 0L
                active = false
                ThorCast.stopCasting()
            }
            return
        }
        playerGoneSinceMs = 0L
        ThorCast.currentUrlChanged(state.castUrl)
        val now = SystemClock.elapsedRealtime()
        val tvMs = ThorCast.currentTvPositionMs()
        val tvPlaying = ThorCast.tvPlaying()
        // The precise position of what the Thor is playing (ExoPlayer's audio clock), else the player's.
        val localMs = FourDClock.nowUs()?.let { it / 1_000 } ?: state.positionMs
        val sinceOurSeek = now - lastOurSeekWallMs

        // Someone moved the Thor's own playback (top-screen controls, Skip intro): the TV follows.
        if (lastLocalMs >= 0 && sinceOurSeek > 4_000 && abs(localMs - lastLocalMs) > 5_000 && abs(localMs - tvMs) > 5_000) {
            ThorCast.seekTo(localMs)
            lastLocalMs = localMs
            return
        }
        lastLocalMs = localMs

        if (!mirrorOn()) {
            if (state.isPlaying) local.setLocalPlaying(false)
            // Keep the Thor's position (and watch progress) near the TV's.
            if (now - lastProgressSyncWallMs > 10_000 && abs(localMs - tvMs) > 5_000) {
                lastProgressSyncWallMs = now
                lastOurSeekWallMs = now
                local.seekLocal(tvMs)
                lastLocalMs = tvMs
            }
            return
        }

        if (state.isPlaying != tvPlaying && !state.isLoading) local.setLocalPlaying(tvPlaying)
        if (!tvPlaying || state.isLoading || sinceOurSeek < 1_500) return
        val drift = localMs - tvMs
        when {
            abs(drift) > 2_500 -> {
                // Far apart: jump, a little ahead to cover the time the seek takes.
                local.seekLocal(tvMs + 350)
                lastOurSeekWallMs = now
                lastLocalMs = tvMs + 350
            }
            abs(drift) > 80 -> {
                // Close: catch up smoothly by playing a touch faster or slower.
                val target = speedBefore * if (drift > 0) 0.95f else 1.05f
                if (target != appliedSpeed) {
                    local.setLocalSpeed(target)
                    appliedSpeed = target
                }
            }
            appliedSpeed != speedBefore -> {
                local.setLocalSpeed(speedBefore)
                appliedSpeed = speedBefore
            }
        }
    }
}
