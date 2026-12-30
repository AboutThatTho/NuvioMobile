package com.nuvio.tv.thor

import android.app.Application
import com.nuvio.tv.ui.screens.player.PlayerViewModel

/**
 * Nuvio Thor's own sections, started from one place: Daily Dose and Anime. It also keeps the player that is open,
 * for the bottom screen.
 *
 * Nuvio Launcher files call in here only: [start] (NuvioApplication), [attachPlayer] / [detachPlayer] (PlayerViewModel).
 */
object ThorHub {
    private var app: Application? = null
    private val _player = kotlinx.coroutines.flow.MutableStateFlow<PlayerViewModel?>(null)
    /** The film or episode player that is open, if one is (the bottom screen's remote follows it). */
    val player: kotlinx.coroutines.flow.StateFlow<PlayerViewModel?> = _player

    fun start(application: Application) {
        if (app != null) return
        app = application
        com.nuvio.tv.thor.media.AnimeData.init(application)
        com.nuvio.tv.thor.dose.DoseData.init(application)
        com.nuvio.tv.thor.effects.Rumble.init(application)
    }

    private val _live = kotlinx.coroutines.flow.MutableStateFlow<com.nuvio.tv.livetv.ui.LiveTvViewModel?>(null)
    /** Live TV, while its guide or player is open (the bottom screen shows the guide when a channel is tuned). */
    val live: kotlinx.coroutines.flow.StateFlow<com.nuvio.tv.livetv.ui.LiveTvViewModel?> = _live

    fun attachLive(viewModel: com.nuvio.tv.livetv.ui.LiveTvViewModel) { _live.value = viewModel }

    fun detachLive(viewModel: com.nuvio.tv.livetv.ui.LiveTvViewModel) { if (_live.value === viewModel) _live.value = null }

    fun attachPlayer(viewModel: PlayerViewModel) {
        _player.value = viewModel
        com.nuvio.tv.thor.effects.Rumble.playerOpen(true)
    }

    fun detachPlayer(viewModel: PlayerViewModel) {
        if (_player.value !== viewModel) return
        _player.value = null
        com.nuvio.tv.thor.effects.Rumble.playerOpen(false)
    }
}
