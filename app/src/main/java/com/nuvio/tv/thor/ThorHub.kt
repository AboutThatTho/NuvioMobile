package com.nuvio.tv.thor

import android.app.Application
import android.os.Handler
import android.os.Looper
import com.nuvio.tv.ui.screens.player.PlayerViewModel

/**
 * Nuvio Launcher Thor's sections, started and fed from one place (Nuvio TV Thor's link, without the link): starts
 * Daily Dose, Anime, the Nuvitar store and the party chat, and follows the player so watching earns Nuvitar XP.
 *
 * Nuvio Launcher files call in here only: [start] (NuvioApplication), [attachPlayer] / [detachPlayer] (PlayerViewModel).
 */
object ThorHub {
    private val main = Handler(Looper.getMainLooper())
    private var app: Application? = null
    private var player: PlayerViewModel? = null

    fun start(application: Application) {
        if (app != null) return
        app = application
        com.nuvio.tv.thor.media.AnimeData.init(application)
        com.nuvio.tv.thor.dose.DoseData.init(application)
        com.nuvio.tv.thor.avatar.AvatarStore.init(application)
        com.nuvio.tv.thor.chat.PartyChat.init(application)
        main.postDelayed(tick, 1_000L)
    }

    fun attachPlayer(viewModel: PlayerViewModel) { player = viewModel }

    fun detachPlayer(viewModel: PlayerViewModel) { if (player === viewModel) player = null }

    /** Every half second while a video is open: watching time and finished episodes, for XP and badges. */
    private val tick = object : Runnable {
        override fun run() {
            val vm = player
            val state = vm?.controller?.uiState?.value
            val time = vm?.controller?.playbackTimeline?.value
            if (state != null && time != null) {
                runCatching {
                    com.nuvio.tv.thor.avatar.AvatarStore.onPlayback(
                        playing = state.isPlaying && !state.isBuffering,
                        key = state.currentVideoId ?: state.title.takeIf { it.isNotBlank() },
                        positionMs = time.currentPosition,
                        durationMs = time.duration,
                        ended = state.playbackEnded,
                        isEpisode = state.currentSeason != null && state.currentEpisode != null,
                        showKey = if (state.currentSeason != null) (state.contentName ?: state.title) else null,
                    )
                }
            }
            main.postDelayed(this, 500L)
        }
    }

    // Nuvio TV Thor sent these to the AYN Thor; there's no link here.
    fun onAvatarChanged() = Unit
    @Suppress("UNUSED_PARAMETER") fun onUnlock(title: String, subtitle: String, cred: Int, level: Int?) = Unit
    fun onChatChanged() = Unit
    @Suppress("UNUSED_PARAMETER") fun onChatMessage(message: com.nuvio.tv.thor.chat.PartyChat.Message) = Unit
}
